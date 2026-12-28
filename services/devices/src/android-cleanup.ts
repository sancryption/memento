import { randomUUID } from 'node:crypto';
import type { PoolClient } from 'pg';
import type { AndroidConfirmationRequest, AndroidStatusDto, AndroidFreezeDto, AndroidReceiptRequest }
  from '../../../packages/generated-clients/typescript/device-sync.mjs';
import { DeviceProtocolError, sha256 } from './protocol.js';
import { once } from './store.js';
import { refreshConfirmedBatch } from './cleanup-confirmation.js';

function reject(code: string): never { throw new DeviceProtocolError(code, 409); }

async function audit(db: PoolClient, user: string, device: string, operation: string, request: string, action: string,
  actor: 'USER' | 'DEVICE' = 'USER') {
  await db.query(`INSERT INTO "AuditEvent"
    ("userId","deviceId","actorId","actorType","resourceType","resourceId",action,outcome,"requestId")
    VALUES ($1,$2,$6,$7,'CLEANUP_OPERATION',$3,$4,'COMMITTED',$5)`,
  [user, device, operation, action, request, actor === 'USER' ? user : device, actor]);
}

// Keep the same property order as the original signed confirmation schema.
function confirmationBody(input: AndroidConfirmationRequest) {
  const { serverOrigin, itemId, operation, expectedVersion, reviewId, referenceId, expectedObservationVersion } = input;
  return { serverOrigin, itemId, operation, expectedVersion, reviewId, referenceId, expectedObservationVersion };
}

// A lookup never calls freezeAndroid. Even a lost or retired request receipt cannot renew authority.
export async function lookupAndroid(db: PoolClient, user: string, device: string,
  input: AndroidConfirmationRequest): Promise<AndroidStatusDto> {
  const { serverOrigin, itemId, operation, expectedVersion, reviewId } = input;
  const base = { serverOrigin, itemId, operation, expectedVersion, reviewId, deviceId: device };
  const { rows } = await db.query<{
    id: string; version: number; status: string; current: boolean; hash: string | null;
    result: AndroidFreezeDto | null; expired: boolean;
  }>(`SELECT o.id,o."expectedVersion" AS version,o.status,
      (m.version=o."expectedVersion" AND m."deletedAt" IS NULL AND m.state=$7) AS current,
      r."requestHash" AS hash,r.result,(r.result->>'expiresAt')::timestamptz<=clock_timestamp() AS expired
    FROM "CleanupOperation" o
    JOIN "Device" d ON d."userId"=o."userId" AND d.id=o."deviceId" AND d.platform='ANDROID' AND d.status='ACTIVE'
    JOIN "MediaItem" m ON m."userId"=o."userId" AND m.id=o."mediaItemId"
    JOIN "DeviceRequestReceipt" r ON r."userId"=o."userId" AND r.scope=$6
      AND r."idempotencyKey"=$3 AND r.result->>'operationId'=o.id::text
    WHERE o."userId"=$1 AND o."deviceId"=$2 AND o."mediaItemId"=$4 AND o.type=$5`,
  [user, device, reviewId, itemId, operation, `android-confirm:${device}`,
    operation === 'TRASH' ? 'USER_CONFIRMED' : 'TRASHED']);
  const row = rows[0];
  if (!row) {
    const decision = (await db.query<{ requestHash: string; rejected: string | null }>(
      `SELECT "requestHash",result->>'rejected' AS rejected FROM "DeviceRequestReceipt"
        WHERE "userId"=$1 AND scope=$2 AND "idempotencyKey"=$3`,
      [user, `android-confirm:${device}`, reviewId])).rows[0];
    if (decision && decision.requestHash !== sha256(JSON.stringify(confirmationBody(input))))
      reject('IDEMPOTENCY_CONFLICT');
    return { ...base, status: decision?.rejected ? 'REJECTED' : 'UNKNOWN' };
  }
  if (rows.length !== 1 || row.version !== expectedVersion + Number(operation === 'TRASH') ||
      (row.hash && row.hash !== sha256(JSON.stringify(confirmationBody(input))))) reject('IDEMPOTENCY_CONFLICT');
  const frozen = { ...base, operationId: row.id, expectedVersion: row.version };
  if (row.status === 'FAILED') return { ...frozen, status: 'CLOSED' };
  if (!row.current || row.status !== 'CREATED' || row.result?.operationId !== row.id)
    return { ...frozen, status: 'UNCERTAIN' };
  return { ...frozen, expiresAt: row.result.expiresAt, status: row.expired ? 'EXPIRED' : 'ACCEPTED' };
}

// Only called under DeviceStore.signed's account lock. No command signer or command insert.
export async function freezeAndroid(db: PoolClient, user: string, device: string, request: string,
  input: AndroidConfirmationRequest): Promise<AndroidFreezeDto> {
  const result = await decideAndroid(db, user, device, request, input, true);
  if ('rejected' in result) reject(result.rejected);
  return result;
}

// Commit deterministic refusals under the same key. Throwing inside signed() rolls back the decision.
export function decideAndroid(db: PoolClient, user: string, device: string, request: string,
  input: AndroidConfirmationRequest, qualified: boolean): Promise<AndroidFreezeDto | { rejected: string }> {
  const { itemId, expectedVersion, expectedObservationVersion, referenceId, operation, reviewId, serverOrigin } = input;
  return once(db, user, `android-confirm:${device}`, reviewId, confirmationBody(input), async () => {
    if (!qualified) return { rejected: 'CLEANUP_UNSUPPORTED' };
    const trash = operation === 'TRASH';
    const args = [user, device, itemId, expectedVersion, expectedObservationVersion, referenceId];
    const { rows } = await db.query<{ batch: string; until: Date }>(`
      SELECT s."batchId" AS batch,clock_timestamp()+interval '2 minutes' AS until
      FROM "MediaItem" m JOIN "MediaLocation" l ON l."userId"=m."userId" AND l."mediaItemId"=m.id
      JOIN "Device" d ON d."userId"=l."userId" AND d.id=l."deviceId"
      ${trash ? `JOIN "CleanupItem" s ON s."userId"=m."userId" AND s."mediaItemId"=m.id
        JOIN "CleanupBatch" b ON b."userId"=s."userId" AND b.id=s."batchId" AND b."deviceId"=d.id
        AND b.status='OPEN' AND b.id=$6 AND s.decision IS NULL AND s."expectedVersion"=m.version
        AND m.state='AWAITING_USER_REVIEW' AND m."expiresAt"<=clock_timestamp()` :
        `JOIN "CleanupOperation" s ON s."userId"=m."userId" AND s."mediaItemId"=m.id AND s."deviceId"=d.id
        JOIN "TrashItem" t ON t."userId"=s."userId" AND t."operationId"=s.id AND t."deviceId"=d.id
        AND s.id=$6 AND s.type='TRASH' AND s.status='SUCCEEDED' AND t."restoreAvailable"
        AND m.state='TRASHED' AND m.version=s."expectedVersion"+2`}
      WHERE m."userId"=$1 AND d.id=$2 AND d.platform='ANDROID' AND d.status='ACTIVE'
        AND m.id=$3 AND m.version=$4 AND m.version<2147483645 AND m."deletedAt" IS NULL
        AND l.version=$5 AND l.availability='AVAILABLE' AND l."locatorType"='OBSERVATION_ID'
        AND NOT m.protected AND NOT m."keepForever"
        AND NOT EXISTS (SELECT FROM "ProtectedItem" p WHERE p."userId"=$1 AND p."mediaItemId"=$3)
        AND NOT EXISTS (SELECT FROM "CleanupOperation" o WHERE o."userId"=$1 AND o."mediaItemId"=$3
          AND o.status IN ('CREATED','QUEUED','RUNNING'))`, args);
    const source = rows[0];
    if (!source || rows.length !== 1) return { rejected: 'STALE_VERSION' };
    const operationId = randomUUID();
    const version = expectedVersion + Number(trash);
    if (trash) {
      const changed = await db.query(`UPDATE "MediaItem" SET state='USER_CONFIRMED',version=version+1
        WHERE "userId"=$1 AND id=$2 AND version=$3 AND state='AWAITING_USER_REVIEW'`, [user, itemId, expectedVersion]);
      if (changed.rowCount !== 1) reject('STALE_VERSION');
      await db.query(`UPDATE "CleanupItem" SET decision='CONFIRMED',"decidedAt"=clock_timestamp()
        WHERE "userId"=$1 AND "batchId"=$2 AND "mediaItemId"=$3`, [user, referenceId, itemId]);
      await refreshConfirmedBatch(db, user, referenceId);
      await db.query(`INSERT INTO "LifecycleEvent"
        ("userId","mediaItemId","deviceId","eventType","fromState","toState","itemVersion","actorType",sequence,"occurredAt")
        SELECT $1,$2,$3,'CLEANUP_CONFIRMED','AWAITING_USER_REVIEW','USER_CONFIRMED',$4,'USER',
          coalesce(max(sequence),0)+1,clock_timestamp() FROM "LifecycleEvent" WHERE "userId"=$1`,
      [user, itemId, device, version]);
    }
    await db.query(`INSERT INTO "CleanupOperation"
      (id,"userId","mediaItemId","deviceId","batchId",type,"idempotencyKey","expectedVersion")
      VALUES ($1,$2,$3,$4,$5,$6,$7,$8)`, [operationId, user, itemId, device, source.batch, operation, reviewId, version]);
    await audit(db, user, device, operationId, request, trash ? 'CLEANUP_CONFIRMED' : 'RESTORE_REQUESTED');
    return { operationId, reviewId, itemId, operation, serverOrigin, deviceId: device,
      expectedVersion: version, expiresAt: source.until.toISOString() };
  });
}

export function recordAndroidReceipt(db: PoolClient, user: string, device: string, request: string,
  input: AndroidReceiptRequest) {
  const { operationId, receiptId, itemId, expectedVersion, operation, outcome } = input;
  return once(db, user, `android-receipt:${device}`, receiptId, input, async () => {
    // Uncertain operations retain the exclusion lock even after transport acknowledgement.
    const changed = await db.query(`UPDATE "CleanupOperation" o SET "failureCode"=$7,
      status=CASE WHEN $7='UNCERTAIN' THEN 'RUNNING' ELSE 'FAILED' END::"OperationStatus",
      "completedAt"=CASE WHEN $7='UNCERTAIN' THEN NULL ELSE clock_timestamp() END
      FROM "Device" d,"MediaItem" m WHERE o."userId"=$1 AND o."deviceId"=$2 AND o.id=$3
      AND o."mediaItemId"=$4 AND o."expectedVersion"=$5 AND o.type=$6 AND o.status='CREATED'
      AND d."userId"=$1 AND d.id=$2 AND d.platform='ANDROID' AND d.status='ACTIVE'
      AND m."userId"=$1 AND m.id=$4 AND m.version=$5 AND m."deletedAt" IS NULL
      AND m.state=$8 RETURNING o."batchId"`, [user, device, operationId, itemId, expectedVersion, operation, outcome,
      operation === 'TRASH' ? 'USER_CONFIRMED' : 'TRASHED']);
    if (changed.rowCount !== 1) reject('STALE_VERSION');
    if (outcome !== 'UNCERTAIN') {
      const trash = operation === 'TRASH';
      if (trash) await db.query(`UPDATE "MediaItem" SET state='FAILED',version=version+1
        WHERE "userId"=$1 AND id=$2 AND version=$3`, [user, itemId, expectedVersion]);
      await db.query(`INSERT INTO "LifecycleEvent"
        ("userId","mediaItemId","deviceId","eventType","fromState","toState","itemVersion","actorType",sequence,"occurredAt")
        SELECT $1,$2,$3,$4,$5,$6,$7,'DEVICE',coalesce(max(sequence),0)+1,clock_timestamp()
        FROM "LifecycleEvent" WHERE "userId"=$1`, [user, itemId, device, trash ? 'TRASH_FAILED' : 'RESTORE_FAILED',
        trash ? 'USER_CONFIRMED' : 'TRASHED', trash ? 'FAILED' : 'TRASHED', expectedVersion + Number(trash)]);
      if (trash) await db.query(`UPDATE "CleanupBatch" b SET status='COMPLETED',"completedAt"=clock_timestamp()
        WHERE b."userId"=$1 AND b.id=$2 AND b."totalCount"=0 AND b.status='CONFIRMED'
        AND NOT EXISTS (SELECT FROM "CleanupOperation" o WHERE o."userId"=b."userId" AND o."batchId"=b.id
          AND o.status IN ('CREATED','QUEUED','RUNNING'))`, [user, changed.rows[0].batchId]);
    }
    await audit(db, user, device, operationId, request, 'ANDROID_RECEIPT_' + outcome, 'DEVICE');
    return { operationId, receiptId };
  });
}
