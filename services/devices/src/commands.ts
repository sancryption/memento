import { type KeyObject, verify } from 'node:crypto';
import type { PoolClient } from 'pg';
import { decodeBase64Url, deviceProtocol, DeviceProtocolError, sha256 } from './protocol.js';
import { once } from './store.js';
import type {
  DeviceCommandAcknowledgement, SignedDeviceCommandDto,
} from '../../../packages/generated-clients/typescript/device-sync.mjs';

type CommandIntent = Omit<SignedDeviceCommandDto, 'signature' | 'status'>;

interface CommandRow {
  readonly id: string;
  readonly status: string;
  readonly expiresAt: Date;
  readonly envelope: CommandIntent;
  readonly signature: string;
  readonly acknowledgement: { fingerprint: string; result: Record<string, unknown> } | null;
}

export function canonicalCommand(intent: CommandIntent): Buffer {
  return Buffer.from([deviceProtocol.commandFields[0], intent.commandId, intent.deviceId,
    intent.confirmationId, intent.itemId, intent.expectedVersion, intent.type, intent.expiresAt, intent.keyId,
  ].join(deviceProtocol.separator), 'utf8');
}

export class CommandStore {
  constructor(private readonly keyId: string, private readonly key: KeyObject) {}

  private valid(row: CommandRow): boolean {
    const value = row.envelope;
    if (!value || value.keyId !== this.keyId || value.commandId !== row.id || value.type !== 'TRASH' ||
        value.expiresAt !== row.expiresAt.toISOString() || this.key.asymmetricKeyType !== 'ed25519') return false;
    try {
      return verify(null, canonicalCommand(value), this.key, decodeBase64Url(row.signature, deviceProtocol.signature.bytes));
    } catch {
      return false;
    }
  }

  private async audit(db: PoolClient, userId: string, deviceId: string, commandId: string,
    action: string, requestId: string, userAction = false) {
    await db.query(`INSERT INTO "AuditEvent" ("userId","deviceId","actorId","actorType","resourceType","resourceId",action,outcome,"requestId")
      VALUES ($1,$2,$3,$4,'DEVICE_COMMAND',$5,$6,'COMMITTED',$7)`,
    [userId, deviceId, userAction ? userId : deviceId, userAction ? 'USER' : 'DEVICE', commandId, action, requestId]);
  }

  async pull(db: PoolClient, userId: string, deviceId: string, requestId: string) {
    const rows = (await db.query<CommandRow>(`SELECT id,status,"expiresAt",envelope,signature
      FROM "DeviceCommand" WHERE "userId"=$1 AND "deviceId"=$2 AND status IN ('CREATED','DELIVERED')
        AND "expiresAt">clock_timestamp() AND envelope IS NOT NULL ORDER BY id LIMIT 100`, [userId, deviceId])).rows;
    const commands = [];
    for (const row of rows) {
      if (row.envelope.deviceId !== deviceId || !this.valid(row)) throw new DeviceProtocolError('INVALID_COMMAND_ENVELOPE', 503);
      const current = await db.query(`SELECT 1 FROM "MediaItem" m JOIN "MediaLocation" l
        ON l."userId"=m."userId" AND l."mediaItemId"=m.id
        WHERE m."userId"=$1 AND m.id=$2 AND m.version=$3 AND m."deletedAt" IS NULL AND l."deviceId"=$4 LIMIT 1`,
      [userId, row.envelope.itemId, row.envelope.expectedVersion, deviceId]);
      if (!current.rowCount) continue;
      if (row.status === 'CREATED') {
        await db.query(`UPDATE "DeviceCommand" SET status='DELIVERED',"deliveredAt"=clock_timestamp() WHERE "userId"=$1 AND id=$2`,
          [userId, row.id]);
        await this.audit(db, userId, deviceId, row.id, 'COMMAND_DELIVERED', requestId);
      }
      const { commandId, confirmationId, itemId, type, expectedVersion, expiresAt, keyId } = row.envelope;
      commands.push({ commandId, deviceId, confirmationId, itemId, type, expectedVersion, expiresAt, keyId,
        signature: row.signature, status: 'DELIVERED' });
    }
    return { commands };
  }

  cancel(db: PoolClient, userId: string, deviceId: string, commandId: string, key: string, requestId: string) {
    return once(db, userId, `command-cancel:${commandId}`, key, deviceId, async () => {
      const changed = await db.query(`UPDATE "DeviceCommand" SET status='CANCELLED'
        WHERE "userId"=$1 AND "deviceId"=$2 AND id=$3 AND status='CREATED' AND "expiresAt">clock_timestamp()`,
      [userId, deviceId, commandId]);
      if (!changed.rowCount) {
        const exists = await db.query(`SELECT 1 FROM "DeviceCommand" WHERE "userId"=$1 AND "deviceId"=$2 AND id=$3`,
          [userId, deviceId, commandId]);
        throw exists.rowCount ? new DeviceProtocolError('COMMAND_NOT_CANCELLABLE', 409) : new DeviceProtocolError('COMMAND_NOT_FOUND', 404);
      }
      await this.audit(db, userId, deviceId, commandId, 'COMMAND_CANCELLED', requestId, true);
      return { commandId, deviceId, status: 'CANCELLED' };
    });
  }

  acknowledge(db: PoolClient, userId: string, key: string, input: DeviceCommandAcknowledgement, requestId: string) {
    const { commandId, deviceId } = input;
    return once(db, userId, `command-ack:${deviceId}`, key, input, async () => {
      const row = (await db.query<CommandRow & { unexpired: boolean }>(`SELECT id,status,"expiresAt",signature,envelope,acknowledgement,
        "expiresAt">clock_timestamp() AS unexpired FROM "DeviceCommand" WHERE "userId"=$1 AND "deviceId"=$2 AND id=$3`,
      [userId, deviceId, commandId])).rows[0];
      if (!row) throw new DeviceProtocolError('COMMAND_NOT_FOUND', 404);
      const fingerprint = sha256(JSON.stringify(input));
      if (row.acknowledgement) {
        if (row.acknowledgement.fingerprint !== fingerprint) throw new DeviceProtocolError('RESULT_EVENT_CONFLICT', 409);
        return row.acknowledgement.result;
      }
      if (!row.unexpired || row.status !== 'DELIVERED' || row.envelope?.deviceId !== deviceId ||
          !this.valid(row) || row.envelope.expectedVersion !== input.expectedVersion) {
        throw new DeviceProtocolError('STALE_COMMAND', 409);
      }
      const current = await db.query(`SELECT 1 FROM "MediaItem" WHERE "userId"=$1 AND id=$2 AND version=$3 AND "deletedAt" IS NULL`,
        [userId, row.envelope.itemId, input.expectedVersion]);
      if (!current.rowCount) throw new DeviceProtocolError('STALE_VERSION', 409);
      const duplicate = await db.query(`SELECT 1 FROM "DeviceCommand" WHERE "userId"=$1 AND "acknowledgementEventId"=$2`,
        [userId, input.resultEventId]);
      if (duplicate.rowCount) throw new DeviceProtocolError('RESULT_EVENT_CONFLICT', 409);
      const result = { ...input };
      const updated = await db.query(`UPDATE "DeviceCommand" SET status=$4,"acknowledgedAt"=clock_timestamp(),
        "acknowledgementEventId"=$5,acknowledgement=$6 WHERE "userId"=$1 AND "deviceId"=$2 AND id=$3
        AND status='DELIVERED' AND "expiresAt">clock_timestamp()`,
      [userId, deviceId, commandId, input.status, input.resultEventId, JSON.stringify({ fingerprint, result })]);
      if (!updated.rowCount) throw new DeviceProtocolError('STALE_COMMAND', 409);
      await this.audit(db, userId, deviceId, commandId, `COMMAND_${input.status}`, requestId);
      return result;
    });
  }
}
