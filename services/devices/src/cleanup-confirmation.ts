import { randomUUID } from 'node:crypto';
import type { PoolClient } from 'pg';
import type {
  CleanupConfirmationDto, CleanupSelectionDto, ConfirmCleanupRequest, DeviceCommandAcknowledgement,
} from '../../../packages/generated-clients/typescript/device-sync.mjs';
import { DeviceProtocolError } from './protocol.js';
import { once } from './store.js';

export interface WindowsTrashIntent {
  readonly commandId: string;
  readonly confirmationId: string;
  readonly deviceId: string;
  readonly itemId: string;
  readonly expectedVersion: number;
  readonly expectedObservationVersion: number;
  readonly expiresAt: string;
  readonly type: 'TRASH';
}

interface SelectionRow extends CleanupSelectionDto {
  readonly currentVersion: number;
  readonly state: string;
  readonly decision: string | null;
  readonly due: boolean;
  readonly protected: boolean;
  readonly availability: string;
}

function reject(code: string, status = 409): never {
  throw new DeviceProtocolError(code, status);
}

export function confirmWindowsCleanup(db: PoolClient, userId: string, batchId: string, key: string,
  requestId: string, input: ConfirmCleanupRequest, sign: (intent: WindowsTrashIntent) => Promise<void>,
  sessionDeviceId: string) {
  const selected = [...input.selectedItems].sort((a, b) => a.itemId.localeCompare(b.itemId));
  if (input.confirmationText !== 'MOVE_TO_RECOVERABLE_TRASH' || !selected.length || selected.length > 50 ||
      new Set(selected.map(({ itemId }) => itemId)).size !== selected.length) reject('INVALID_SELECTION', 400);

  // DeviceStore.signed holds the same account lock as the lifecycle decision writer.
  return once(db, userId, `cleanup-confirm:${sessionDeviceId}`, key, [batchId, input.confirmationText, selected], async () => {
    const batch = (await db.query<{ deviceId: string; status: string; platform: string; deviceStatus: string; capable: boolean; expires: Date }>(`
      SELECT b."deviceId",b.status,d.platform,d.status AS "deviceStatus",
        d.capabilities ? 'WINDOWS_CLEANUP_V1' AS capable,clock_timestamp()+interval '15 minutes' AS expires
      FROM "CleanupBatch" b JOIN "Device" d ON d."userId"=b."userId" AND d.id=b."deviceId"
      WHERE b."userId"=$1 AND b.id=$2 AND b."deviceId"=$3`, [userId, batchId, sessionDeviceId])).rows[0];
    if (!batch) reject('NOT_FOUND', 404);
    if (batch.deviceStatus !== 'ACTIVE') reject('DEVICE_REVOKED', 403);
    if (batch.platform !== 'WINDOWS' || !batch.capable) reject('CLEANUP_UNSUPPORTED');
    if (batch.status !== 'OPEN') reject('STALE_VERSION');

    const { rows } = await db.query<SelectionRow>(`
      SELECT m.id AS "itemId",i."expectedVersion",m.version AS "currentVersion",m.state,i.decision,
        m."expiresAt"<=clock_timestamp() AS due,
        (m.protected OR m."keepForever" OR EXISTS (SELECT FROM "ProtectedItem" p
          WHERE p."userId"=m."userId" AND p."mediaItemId"=m.id)) AS protected,
        l.version AS "expectedObservationVersion",l.availability
      FROM "CleanupItem" i JOIN "MediaItem" m ON m."userId"=i."userId" AND m.id=i."mediaItemId"
      JOIN "MediaLocation" l ON l."userId"=m."userId" AND l."mediaItemId"=m.id AND l."deviceId"=$3
        AND l."locatorType"='OBSERVATION_ID'
      WHERE i."userId"=$1 AND i."batchId"=$2 AND m.id=ANY($4::uuid[]) AND m."deletedAt" IS NULL`,
    [userId, batchId, sessionDeviceId, selected.map(({ itemId }) => itemId)]);
    for (const item of selected) {
      const row = rows.find(({ itemId }) => itemId === item.itemId);
      if (!row || row.decision !== null || row.currentVersion !== item.expectedVersion ||
          row.expectedVersion !== item.expectedVersion || row.expectedObservationVersion !== item.expectedObservationVersion ||
          row.state !== 'AWAITING_USER_REVIEW' || !row.due || row.currentVersion >= 2147483645) reject('STALE_VERSION');
      if (row.protected || row.availability !== 'AVAILABLE') reject('CLEANUP_UNAVAILABLE');
    }
    if (rows.length !== selected.length) reject('CLEANUP_UNAVAILABLE');

    const confirmationId = randomUUID();
    const operations: CleanupConfirmationDto['operations'][number][] = [];
    for (const item of selected) {
      const commandId = randomUUID();
      const version = item.expectedVersion + 1;
      const expiresAt = batch.expires.toISOString();
      await db.query(`UPDATE "MediaItem" SET state='USER_CONFIRMED',version=$3 WHERE "userId"=$1 AND id=$2`,
        [userId, item.itemId, version]);
      await db.query(`UPDATE "CleanupItem" SET decision='CONFIRMED',"decidedAt"=clock_timestamp()
        WHERE "userId"=$1 AND "batchId"=$2 AND "mediaItemId"=$3`, [userId, batchId, item.itemId]);
      await db.query(`INSERT INTO "CleanupOperation"
        (id,"userId","mediaItemId","deviceId","batchId",type,"idempotencyKey","expectedVersion")
        VALUES ($1,$2,$3,$4,$5,'TRASH',$1::uuid::text,$6)`,
      [commandId, userId, item.itemId, sessionDeviceId, batchId, version]);
      await sign({ commandId, confirmationId, deviceId: sessionDeviceId, itemId: item.itemId, expectedVersion: version,
        expectedObservationVersion: item.expectedObservationVersion, type: 'TRASH', expiresAt });
      await db.query(`INSERT INTO "LifecycleEvent"
        ("userId","mediaItemId","deviceId","eventType","fromState","toState","itemVersion","actorType",sequence,"occurredAt")
        SELECT $1,$2,$3,'CLEANUP_CONFIRMED','AWAITING_USER_REVIEW','USER_CONFIRMED',$4,'USER',
          coalesce(max(sequence),0)+1,clock_timestamp() FROM "LifecycleEvent" WHERE "userId"=$1`,
      [userId, item.itemId, sessionDeviceId, version]);
      await db.query(`INSERT INTO "AuditEvent"
        ("userId","deviceId","actorId","actorType","resourceType","resourceId",action,outcome,"requestId")
        VALUES ($1,$2,$3,'USER','CLEANUP_OPERATION',$4,'CLEANUP_CONFIRMED','COMMITTED',$5)`,
      [userId, sessionDeviceId, userId, commandId, requestId]);
      operations.push({ operationId: commandId, commandId, itemId: item.itemId, deviceId: sessionDeviceId,
        expectedVersion: version, expiresAt, status: 'CREATED' });
    }
    await db.query(`UPDATE "CleanupBatch" b SET "confirmedAt"=coalesce("confirmedAt",clock_timestamp()),
      ("totalCount","totalBytes","unknownSizeCount")=(
        SELECT count(*)::int,coalesce(sum(m."byteSize"),0)::bigint,
          count(*) FILTER (WHERE m."byteSize" IS NULL)::int
        FROM "CleanupItem" i JOIN "MediaItem" m ON m."userId"=i."userId" AND m.id=i."mediaItemId"
        WHERE i."userId"=b."userId" AND i."batchId"=b.id AND i.decision IS NULL AND i."expectedVersion"=m.version)
      WHERE b."userId"=$1 AND b.id=$2`, [userId, batchId]);
    await db.query(`UPDATE "CleanupBatch" SET status='CONFIRMED'
      WHERE "userId"=$1 AND id=$2 AND status='OPEN' AND "totalCount"=0`, [userId, batchId]);
    return { confirmationId, batchId, operations };
  });
}

export async function applyWindowsTrashResult(db: PoolClient, userId: string, itemId: string,
  result: DeviceCommandAcknowledgement): Promise<void> {
  const { commandId, deviceId, expectedVersion, status, failureReason, clientOccurredAt } = result;
  const operation = (await db.query<{ batchId: string }>(`UPDATE "CleanupOperation" SET status=$6,"failureCode"=$7,"completedAt"=clock_timestamp()
    WHERE "userId"=$1 AND id=$2 AND "mediaItemId"=$3 AND "deviceId"=$4 AND "expectedVersion"=$5
      AND type='TRASH' AND status='CREATED' RETURNING "batchId"`,
  [userId, commandId, itemId, deviceId, expectedVersion, status, failureReason ?? null])).rows[0];
  if (!operation) reject('STALE_COMMAND');

  let source = 'USER_CONFIRMED';
  let version = expectedVersion;
  const advance = async (state: string, event: string) => {
    const changed = await db.query(`UPDATE "MediaItem" SET state=$5,version=version+1
      WHERE "userId"=$1 AND id=$2 AND version=$3 AND state=$4`, [userId, itemId, version, source, state]);
    if (!changed.rowCount) reject('STALE_VERSION');
    version++;
    await db.query(`INSERT INTO "LifecycleEvent"
      ("userId","mediaItemId","deviceId","eventType","fromState","toState","itemVersion","actorType",sequence,"occurredAt")
      SELECT $1,$2,$3,$4,$5,$6,$7,'DEVICE',coalesce(max(sequence),0)+1,clock_timestamp()
      FROM "LifecycleEvent" WHERE "userId"=$1`, [userId, itemId, deviceId, event, source, state, version]);
    source = state;
  };
  if (status === 'SUCCEEDED') {
    await db.query(`INSERT INTO "TrashItem" ("userId","deviceId","operationId","trashedAt","restoreAvailable")
      VALUES ($1,$2,$3,$4,false)`, [userId, deviceId, commandId, clientOccurredAt]);
    await advance('TRASH_PENDING', 'TRASH_EXECUTED');
    await advance('TRASHED', 'TRASH_SUCCEEDED');
  } else {
    await advance(failureReason === 'MISSING' || failureReason === 'IDENTITY_CHANGED' ? 'MISSING' : 'FAILED', 'TRASH_FAILED');
  }
  await db.query(`UPDATE "CleanupBatch" b SET status='COMPLETED',"completedAt"=clock_timestamp()
    WHERE b."userId"=$1 AND b.id=$2 AND b."totalCount"=0 AND b.status IN ('OPEN','CONFIRMED')
      AND NOT EXISTS (SELECT FROM "CleanupOperation" o WHERE o."userId"=b."userId" AND o."batchId"=b.id
        AND o.status IN ('CREATED','QUEUED','RUNNING'))`, [userId, operation.batchId]);
}
