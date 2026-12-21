import { randomBytes, randomUUID } from 'node:crypto';
import type { Pool, PoolClient } from 'pg';
import {
  decodeBase64Url, deviceProtocol, DeviceProtocolError, registrationProof, sha256,
  verifyDeviceProof, verifySignedDeviceRequest, type SignedDeviceRequest,
} from './protocol.js';

export interface DeviceSession {
  readonly userId: string;
  readonly id: string;
  readonly tokenFamilyId: string;
  readonly deviceId: string | null;
}

interface Challenge {
  readonly id: string;
  readonly deviceId: string;
  readonly userId: string;
  readonly keyId: string;
  readonly publicKey: string;
  readonly expiresAt: Date;
  readonly nonce: string;
}

function reject(code: string, status: number): never {
  throw new DeviceProtocolError(code, status);
}

async function audit(db: PoolClient, user: string, device: string, action: string, requestId: string, actor: 'USER' | 'DEVICE') {
  await db.query(`INSERT INTO "AuditEvent" ("userId","deviceId","actorId","actorType","resourceType","resourceId",action,outcome,"requestId")
    VALUES ($1,$2::uuid,$3,$4,'DEVICE',$2::uuid::text,$5,'COMMITTED',$6)`, [user, device, actor === 'USER' ? user : device, actor, action, requestId]);
}

export async function once<T>(db: PoolClient, userId: string, scope: string, idempotencyKey: string, input: unknown, work: () => Promise<T>): Promise<T> {
  const fingerprint = sha256(JSON.stringify(input));
  const keys = [userId, scope, idempotencyKey];
  await db.query(`DELETE FROM "DeviceRequestReceipt" WHERE "userId"=$1 AND scope=$2 AND "idempotencyKey"=$3 AND "expiresAt"<=clock_timestamp()`, keys);
  const existing = (await db.query<{ requestHash: string; result: T }>(`SELECT "requestHash",result FROM "DeviceRequestReceipt"
    WHERE "userId"=$1 AND scope=$2 AND "idempotencyKey"=$3`, keys)).rows[0];
  if (existing) {
    if (existing.requestHash !== fingerprint) reject('IDEMPOTENCY_CONFLICT', 409);
    return existing.result;
  }
  const result = await work();
  await db.query(`INSERT INTO "DeviceRequestReceipt" ("userId",scope,"idempotencyKey","requestHash",result,"expiresAt")
    VALUES ($1,$2,$3,$4,$5,clock_timestamp()+interval '30 days')`, [...keys, fingerprint, JSON.stringify(result)]);
  return result;
}

export class DeviceStore {
  constructor(readonly pool: Pool) {}

  async transaction<T>(userId: string, work: (db: PoolClient) => Promise<T>): Promise<T> {
    const db = await this.pool.connect();
    try {
      await db.query('BEGIN');
      await db.query("SELECT set_config('memento.user_id',$1,true),pg_advisory_xact_lock(hashtextextended('lifecycle:' || $1,0))", [userId]);
      const result = await work(db);
      await db.query('COMMIT');
      return result;
    } catch (error) {
      await db.query('ROLLBACK');
      throw error;
    } finally {
      db.release();
    }
  }

  private async bindFamily(db: PoolClient, session: DeviceSession, deviceId: string) {
    await db.query('SELECT memento_lock_device_account($1)', [session.userId]);
    await db.query('SELECT pg_advisory_xact_lock(hashtextextended($1,0))', [session.tokenFamilyId]);
    const current = (await db.query<{ deviceId: string | null }>(`SELECT "deviceId" FROM "AuthSession"
      WHERE "userId"=$1 AND "tokenFamilyId"=$2 AND id=$3 AND "revokedAt" IS NULL AND "rotatedAt" IS NULL AND "expiresAt">clock_timestamp()`,
    [session.userId, session.tokenFamilyId, session.id])).rows[0];
    if (!current) reject('SESSION_REVOKED', 401);
    if (current.deviceId && current.deviceId !== deviceId) reject('DEVICE_SESSION_MISMATCH', 403);
    if (!current.deviceId) {
      await db.query(`UPDATE "AuthSession" SET "deviceId"=$3 WHERE "userId"=$1 AND "tokenFamilyId"=$2 AND "deviceId" IS NULL`,
        [session.userId, session.tokenFamilyId, deviceId]);
    }
  }

  challenge(session: DeviceSession, key: string, input: { keyId: string; publicKey: string }) {
    if (session.deviceId) reject('DEVICE_SESSION_MISMATCH', 403);
    return this.transaction(session.userId, (db) => this.createChallenge(db, session, key, input, null));
  }

  createChallenge(db: PoolClient, session: DeviceSession, key: string, input: { keyId: string; publicKey: string }, deviceId: string | null) {
    return once(db, session.userId, `challenge:${deviceId ?? session.tokenFamilyId}`, key, input, async () => {
      decodeBase64Url(input.publicKey, deviceProtocol.publicKey.bytes);
      const generatedId = deviceId ?? randomUUID();
      await db.query('DELETE FROM "DeviceRegistrationChallenge" WHERE "userId"=$1 AND "expiresAt"<=clock_timestamp()', [session.userId]);
      const { rows: [challenge] } = await db.query<Challenge>(`INSERT INTO "DeviceRegistrationChallenge"
        ("userId","deviceId","tokenFamilyId","keyId","publicKey",nonce,"expiresAt")
        VALUES ($1,$2,$3,$4,$5,$6,date_trunc('milliseconds',clock_timestamp())+$7::int*interval '1 millisecond') RETURNING *`,
      [session.userId, generatedId, session.tokenFamilyId, input.keyId, input.publicKey,
        randomBytes(deviceProtocol.nonce.bytes).toString('base64url'), deviceProtocol.registrationLifetimeMs]);
      if (!challenge) throw new Error('CHALLENGE_UNAVAILABLE');
      return { challengeId: challenge.id, deviceId: challenge.deviceId, userId: challenge.userId,
        keyId: challenge.keyId, publicKey: challenge.publicKey, nonce: challenge.nonce,
        expiresAt: challenge.expiresAt.toISOString() };
    });
  }

  private async proveChallenge(db: PoolClient, session: DeviceSession, challengeId: string, deviceId: string, signature: string) {
    const found = (await db.query<Challenge>(`SELECT * FROM "DeviceRegistrationChallenge" WHERE
      "userId"=$1 AND "tokenFamilyId"=$2 AND id=$3 AND "deviceId"=$4 AND "consumedAt" IS NULL AND "expiresAt">clock_timestamp()`,
    [session.userId, session.tokenFamilyId, challengeId, deviceId])).rows[0];
    if (!found || !verifyDeviceProof(found.publicKey, registrationProof({ ...found, expiresAt: found.expiresAt.toISOString() }), signature)) {
      reject('INVALID_REGISTRATION_CHALLENGE', 401);
    }
    await db.query('UPDATE "DeviceRegistrationChallenge" SET "consumedAt"=clock_timestamp() WHERE "userId"=$1 AND id=$2', [session.userId, challengeId]);
    return found;
  }

  register(session: DeviceSession, key: string, input: {
    challengeId: string; deviceId: string; signature: string; name: string; platform: 'WINDOWS' | 'ANDROID';
    platformVersion: string; appVersion: string; capabilities: readonly string[];
  }, requestId: string) {
    return this.transaction(session.userId, (db) => once(db, session.userId, `register:${session.tokenFamilyId}`, key, input, async () => {
      if (session.deviceId) reject('DEVICE_SESSION_MISMATCH', 403);
      const found = await this.proveChallenge(db, session, input.challengeId, input.deviceId, input.signature);
      const fingerprint = sha256(decodeBase64Url(found.publicKey, deviceProtocol.publicKey.bytes));
      if ((await db.query(`SELECT 1 FROM "DevicePreviousKey" WHERE "userId"=$1 AND fingerprint=$2 LIMIT 1`,
        [session.userId, fingerprint])).rowCount) reject('KEY_IN_USE', 409);
      await db.query('SELECT memento_lock_device_account($1)', [session.userId]);
      const result = await db.query(`INSERT INTO "Device"
        (id,"userId",platform,status,"publicKey","keyId",fingerprint,name,"platformVersion","appVersion",capabilities)
        VALUES ($1,$2,$3,'ACTIVE',$4,$5,$6,$7,$8,$9,$10) ON CONFLICT DO NOTHING RETURNING id`,
      [input.deviceId, session.userId, input.platform, found.publicKey, found.keyId,
        fingerprint, input.name,
        input.platformVersion, input.appVersion, JSON.stringify(input.capabilities)]);
      if (!result.rowCount) reject('KEY_IN_USE', 409);
      await this.bindFamily(db, session, input.deviceId);
      await audit(db, session.userId, input.deviceId, 'DEVICE_REGISTERED', requestId, 'USER');
      return { deviceId: input.deviceId, keyId: found.keyId, status: 'ACTIVE' };
    }));
  }

  rotate(db: PoolClient, session: DeviceSession, request: SignedDeviceRequest, key: string,
    input: { challengeId: string; signature: string }, requestId: string) {
    return once(db, session.userId, `rotate:${request.deviceId}`, key, input, async () => {
      const { deviceId, keyId } = request;
      const current = (await db.query<{ keyId: string; publicKey: string }>(`SELECT "keyId","publicKey" FROM "Device"
        WHERE "userId"=$1 AND id=$2`, [session.userId, deviceId])).rows[0];
      if (!current || current.keyId !== keyId) reject('CURRENT_DEVICE_KEY_REQUIRED', 403);
      const found = await this.proveChallenge(db, session, input.challengeId, deviceId, input.signature);
      const fingerprint = sha256(decodeBase64Url(found.publicKey, deviceProtocol.publicKey.bytes));
      if (found.keyId === keyId || found.publicKey === current.publicKey ||
          (await db.query(`SELECT 1 FROM "DevicePreviousKey" WHERE "userId"=$1 AND (("deviceId"=$2 AND "keyId"=$3) OR fingerprint=$4)`,
            [session.userId, deviceId, found.keyId, fingerprint])).rowCount) reject('KEY_IN_USE', 409);
      await db.query(`UPDATE "DevicePreviousKey" SET "revokedAt"=clock_timestamp(),"publicKey"=NULL
        WHERE "userId"=$1 AND "deviceId"=$2 AND "revokedAt" IS NULL`, [session.userId, deviceId]);
      await db.query(`INSERT INTO "DevicePreviousKey" ("userId","deviceId","keyId","publicKey","expiresAt",fingerprint)
        VALUES ($1,$2,$3,$4,clock_timestamp()+$5::int*interval '1 millisecond',$6)`,
      [session.userId, deviceId, keyId, current.publicKey, deviceProtocol.keyOverlapMs,
        sha256(decodeBase64Url(current.publicKey, deviceProtocol.publicKey.bytes))]);
      try {
        await db.query(`UPDATE "Device" SET "keyId"=$3,"publicKey"=$4,fingerprint=$5 WHERE "userId"=$1 AND id=$2`,
          [session.userId, deviceId, found.keyId, found.publicKey, fingerprint]);
      } catch (error) {
        if (typeof error === 'object' && error !== null && 'code' in error && error.code === '23505') reject('KEY_IN_USE', 409);
        throw error;
      }
      await audit(db, session.userId, deviceId, 'DEVICE_KEY_ROTATED', requestId, 'DEVICE');
      return { deviceId, keyId: found.keyId, status: 'ACTIVE' };
    });
  }

  async signed<T>(session: DeviceSession, request: SignedDeviceRequest, work: (db: PoolClient) => Promise<T>): Promise<T> {
    const result = await this.transaction(session.userId, async (db) => {
      const now = (await db.query<{ now: Date }>('SELECT clock_timestamp() AS now')).rows[0]?.now;
      if (!now) throw new Error('DEVICE_CLOCK_UNAVAILABLE');
      const { deviceId, keyId, nonce } = request;
      const active = (await db.query<{ status: string; publicKey: string; keyId: string }>(`SELECT status,"publicKey","keyId"
        FROM "Device" WHERE "userId"=$1 AND id=$2`, [session.userId, deviceId])).rows[0];
      if (!active) reject('DEVICE_NOT_FOUND', 404);
      if (active.status !== 'ACTIVE') reject('DEVICE_REVOKED', 403);
      const previous = keyId === active.keyId ? undefined : (await db.query<{ publicKey: string }>(`SELECT "publicKey" FROM "DevicePreviousKey"
        WHERE "userId"=$1 AND "deviceId"=$2 AND "keyId"=$3 AND "revokedAt" IS NULL AND "expiresAt">clock_timestamp()`,
      [session.userId, deviceId, keyId])).rows[0];
      const publicKey = keyId === active.keyId ? active.publicKey : previous?.publicKey;
      if (!publicKey) reject('DEVICE_KEY_MISMATCH', 401);
      verifySignedDeviceRequest(publicKey, request, now.getTime());
      await this.bindFamily(db, session, deviceId);
      await db.query('DELETE FROM "DeviceNonce" WHERE "userId"=$1 AND "expiresAt"<$2', [session.userId, now]);
      const persisted = await db.query(`INSERT INTO "DeviceNonce" ("userId","deviceId","keyId",nonce,"expiresAt")
        VALUES ($1,$2,$3,$4,$5) ON CONFLICT DO NOTHING`,
      [session.userId, deviceId, keyId, nonce, new Date(Number(request.timestamp) + deviceProtocol.clockSkewMs)]);
      if (!persisted.rowCount) reject('DEVICE_NONCE_REPLAY', 409);
      await db.query(`UPDATE "Device" SET "lastSeenAt"=$3 WHERE "userId"=$1 AND id=$2`, [session.userId, deviceId, now]);
      await db.query('SAVEPOINT device_action');
      try {
        return { value: await work(db) };
      } catch (error) {
        if (!(error instanceof DeviceProtocolError)) throw error;
        await db.query('ROLLBACK TO SAVEPOINT device_action');
        return { error };
      }
    });
    if ('error' in result) throw result.error;
    return result.value;
  }

  list(userId: string) {
    return this.transaction(userId, async (db) => (await db.query(`SELECT id AS "deviceId",name,platform,"platformVersion","appVersion",
      jsonb_path_query_array(capabilities,'strict $[*] ? (@.type() == "string")', '{}', true) AS capabilities,
      status,"lastSeenAt","lastSyncCursor"::text AS "lastSyncSequence","revokedAt",
      CASE WHEN status IN ('REVOKED','LOST','DELETED') THEN 'REVOKED'
           WHEN "lastSeenAt">clock_timestamp()-interval '5 minutes' AND status='ACTIVE' THEN 'ONLINE'
           WHEN "lastSeenAt">clock_timestamp()-interval '24 hours' THEN 'OFFLINE' ELSE 'STALE' END AS availability
      FROM "Device" WHERE "userId"=$1 ORDER BY id`, [userId])).rows);
  }

  rename(userId: string, deviceId: string, name: string, key: string, requestId: string) {
    return this.transaction(userId, (db) => once(db, userId, `rename:${deviceId}`, key, name, async () => {
      const result = await db.query(`UPDATE "Device" SET name=$3 WHERE "userId"=$1 AND id=$2 AND status='ACTIVE'`,
        [userId, deviceId, name]);
      if (!result.rowCount) reject('DEVICE_NOT_FOUND', 404);
      await audit(db, userId, deviceId, 'DEVICE_RENAMED', requestId, 'USER');
      return { deviceId, name };
    }));
  }

  revoke(userId: string, deviceId: string, reason: 'LOST' | 'REMOVED', key: string, requestId: string) {
    return this.transaction(userId, (db) => once(db, userId, `revoke:${deviceId}`, key, reason, async () => {
      await db.query('SELECT memento_lock_device_account($1)', [userId]);
      const status = reason === 'LOST' ? 'LOST' : 'REVOKED';
      const changed = await db.query(`UPDATE "Device" SET status=$3,"revokedAt"=clock_timestamp()
        WHERE "userId"=$1 AND id=$2 AND status IN ('ACTIVE','PENDING')`, [userId, deviceId, status]);
      if (!changed.rowCount) {
        const existing = (await db.query<{ status: string }>('SELECT status FROM "Device" WHERE "userId"=$1 AND id=$2', [userId, deviceId])).rows[0];
        if (!existing) reject('DEVICE_NOT_FOUND', 404);
        return { deviceId, status: existing.status };
      }
      const families = (await db.query<{ tokenFamilyId: string }>(`SELECT DISTINCT "tokenFamilyId" FROM "AuthSession"
        WHERE "userId"=$1 AND "deviceId"=$2 ORDER BY "tokenFamilyId"`, [userId, deviceId])).rows;
      for (const family of families) {
        await db.query('SELECT pg_advisory_xact_lock(hashtextextended($1,0))', [family.tokenFamilyId]);
      }
      await db.query(`UPDATE "AuthSession" SET "revokedAt"=clock_timestamp()
        WHERE "userId"=$1 AND "deviceId"=$2 AND "revokedAt" IS NULL`, [userId, deviceId]);
      await db.query(`UPDATE "DevicePreviousKey" SET "revokedAt"=clock_timestamp(),"publicKey"=NULL
        WHERE "userId"=$1 AND "deviceId"=$2 AND "revokedAt" IS NULL`, [userId, deviceId]);
      await db.query(`UPDATE "DeviceCommand" SET status='CANCELLED'
        WHERE "userId"=$1 AND "deviceId"=$2 AND status='CREATED'`, [userId, deviceId]);
      await audit(db, userId, deviceId, `DEVICE_${status}`, requestId, 'USER');
      return { deviceId, status };
    }));
  }
}
