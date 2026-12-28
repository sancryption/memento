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

export interface WindowsRestoreIntent {
  readonly commandId: string;
  readonly confirmationId: string;
  readonly deviceId: string;
  readonly itemId: string;
  readonly sourceOperationId: string;
  readonly expectedVersion: number;
  readonly expiresAt: string;
  readonly type: 'RESTORE';
}

export interface WindowsPermanentDeleteIntent {
  readonly commandId: string;
  readonly confirmationId: string;
  readonly deviceId: string;
  readonly itemId: string;
  readonly sourceOperationId: string;
  readonly expectedVersion: number;
  readonly recentAuthAt: string;
  readonly expiresAt: string;
  readonly type: 'PERMANENT_DELETE';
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
    await refreshConfirmedBatch(db, userId, batchId);
    return { confirmationId, batchId, operations };
  });
}

export async function refreshConfirmedBatch(db: PoolClient, userId: string, batchId: string) {
  await db.query(`UPDATE "CleanupBatch" b SET "confirmedAt"=coalesce("confirmedAt",clock_timestamp()),
    ("totalCount","totalBytes","unknownSizeCount")=(
      SELECT count(*)::int,coalesce(sum(m."byteSize"),0)::bigint,
        count(*) FILTER (WHERE m."byteSize" IS NULL)::int
      FROM "CleanupItem" i JOIN "MediaItem" m ON m."userId"=i."userId" AND m.id=i."mediaItemId"
      WHERE i."userId"=b."userId" AND i."batchId"=b.id AND i.decision IS NULL AND i."expectedVersion"=m.version)
    WHERE b."userId"=$1 AND b.id=$2`, [userId, batchId]);
  await db.query(`UPDATE "CleanupBatch" SET status='CONFIRMED'
    WHERE "userId"=$1 AND id=$2 AND status='OPEN' AND "totalCount"=0`, [userId, batchId]);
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
      VALUES ($1,$2,$3,$4,$5)`, [userId, deviceId, commandId, clientOccurredAt, result.restoreAvailable === true]);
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

interface TrashSourceRow {
  readonly mediaItemId: string;
  readonly deviceId: string;
  readonly batchId: string | null;
  readonly trashStatus: string;
  readonly restoreAvailable: boolean;
  readonly state: string;
  readonly version: number;
  readonly deviceStatus: string;
  readonly platform: string;
  readonly capable: boolean;
  readonly expires: Date;
}

export function requestWindowsRestore(
  db: PoolClient, userId: string, sourceOperationId: string, key: string, requestId: string,
  input: { readonly deviceId: string; readonly expectedVersion: number },
  sign: (intent: WindowsRestoreIntent) => Promise<void>,
) {
  return once(db, userId, `cleanup-restore:${sourceOperationId}`, key, input, async () => {
    const source = (await db.query<TrashSourceRow>(`
      SELECT o."mediaItemId",o."deviceId",o."batchId",o.status AS "trashStatus",
        t."restoreAvailable",m.state,m.version,d.status AS "deviceStatus",d.platform,
        d.capabilities ? 'WINDOWS_CLEANUP_V1' AS capable,
        date_trunc('milliseconds',clock_timestamp())+interval '15 minutes' AS expires
      FROM "CleanupOperation" o
      JOIN "TrashItem" t ON t."userId"=o."userId" AND t."operationId"=o.id
      JOIN "MediaItem" m ON m."userId"=o."userId" AND m.id=o."mediaItemId"
      JOIN "Device" d ON d."userId"=o."userId" AND d.id=o."deviceId"
      WHERE o."userId"=$1 AND o.id=$2 AND o."deviceId"=$3 AND o.type='TRASH' AND m."deletedAt" IS NULL`,
    [userId, sourceOperationId, input.deviceId])).rows[0];
    if (!source || source.trashStatus !== 'SUCCEEDED') reject('NOT_FOUND', 404);
    if (source.deviceStatus !== 'ACTIVE') reject('DEVICE_REVOKED', 403);
    if (source.platform !== 'WINDOWS' || !source.capable) reject('CLEANUP_UNSUPPORTED');
    if (source.state !== 'TRASHED' || source.version !== input.expectedVersion || source.version >= 2147483646) {
      reject('STALE_VERSION');
    }
    if (!source.restoreAvailable) reject('RESTORE_UNAVAILABLE');
    const pending = await db.query(`SELECT 1 FROM "CleanupOperation"
      WHERE "userId"=$1 AND "mediaItemId"=$2 AND type IN ('RESTORE','PERMANENT_DELETE')
        AND status IN ('CREATED','QUEUED','RUNNING') LIMIT 1`, [userId, source.mediaItemId]);
    if (pending.rowCount) reject('OPERATION_IN_PROGRESS');

    const commandId = randomUUID();
    const confirmationId = randomUUID();
    const expiresAt = source.expires.toISOString();
    await db.query(`INSERT INTO "CleanupOperation"
      (id,"userId","mediaItemId","deviceId","batchId",type,"idempotencyKey","expectedVersion")
      VALUES ($1,$2,$3,$4,$5,'RESTORE',$1::uuid::text,$6)`,
    [commandId, userId, source.mediaItemId, source.deviceId, source.batchId, source.version]);
    await sign({
      commandId, confirmationId, deviceId: source.deviceId, itemId: source.mediaItemId,
      sourceOperationId, expectedVersion: source.version, type: 'RESTORE', expiresAt,
    });
    await db.query(`INSERT INTO "AuditEvent"
      ("userId","deviceId","actorId","actorType","resourceType","resourceId",action,outcome,"requestId")
      VALUES ($1,$2,$3,'USER','CLEANUP_OPERATION',$4,'RESTORE_REQUESTED','COMMITTED',$5)`,
    [userId, source.deviceId, userId, commandId, requestId]);
    return {
      operationId: commandId, commandId, confirmationId, itemId: source.mediaItemId,
      deviceId: source.deviceId, sourceOperationId, expectedVersion: source.version,
      status: 'CREATED' as const, expiresAt,
    };
  });
}

export function requestWindowsPermanentDelete(
  db: PoolClient, userId: string, sourceOperationId: string, recentAuthAt: Date, key: string, requestId: string,
  input: { readonly expectedVersion: number; readonly confirmationText: string },
  sign: (intent: WindowsPermanentDeleteIntent) => Promise<void>,
) {
  if (input.confirmationText !== 'PERMANENTLY_DELETE') reject('INVALID_CONFIRMATION', 400);
  const recentAuthIso = recentAuthAt.toISOString();
  return once(db, userId, `cleanup-permanent-delete:${sourceOperationId}`, key, input, async () => {
    const source = (await db.query<TrashSourceRow>(`
      SELECT o."mediaItemId",o."deviceId",o."batchId",o.status AS "trashStatus",
        t."restoreAvailable",m.state,m.version,d.status AS "deviceStatus",d.platform,
        d.capabilities ? 'WINDOWS_CLEANUP_V1' AS capable,
        date_trunc('milliseconds',clock_timestamp())+interval '15 minutes' AS expires
      FROM "CleanupOperation" o
      JOIN "TrashItem" t ON t."userId"=o."userId" AND t."operationId"=o.id
      JOIN "MediaItem" m ON m."userId"=o."userId" AND m.id=o."mediaItemId"
      JOIN "Device" d ON d."userId"=o."userId" AND d.id=o."deviceId"
      WHERE o."userId"=$1 AND o.id=$2 AND o.type='TRASH' AND m."deletedAt" IS NULL`,
    [userId, sourceOperationId])).rows[0];
    if (!source || source.trashStatus !== 'SUCCEEDED') reject('NOT_FOUND', 404);
    if (source.deviceStatus !== 'ACTIVE') reject('DEVICE_REVOKED', 403);
    if (source.platform !== 'WINDOWS' || !source.capable) reject('CLEANUP_UNSUPPORTED');
    if (source.state !== 'TRASHED' || source.version !== input.expectedVersion || source.version >= 2147483646) {
      reject('STALE_VERSION');
    }
    const pending = await db.query(`SELECT 1 FROM "CleanupOperation"
      WHERE "userId"=$1 AND "mediaItemId"=$2 AND type IN ('RESTORE','PERMANENT_DELETE')
        AND status IN ('CREATED','QUEUED','RUNNING') LIMIT 1`, [userId, source.mediaItemId]);
    if (pending.rowCount) reject('OPERATION_IN_PROGRESS');

    const commandId = randomUUID();
    const confirmationId = randomUUID();
    const expiresAt = source.expires.toISOString();
    await db.query(`INSERT INTO "CleanupOperation"
      (id,"userId","mediaItemId","deviceId","batchId",type,"idempotencyKey","expectedVersion")
      VALUES ($1,$2,$3,$4,$5,'PERMANENT_DELETE',$1::uuid::text,$6)`,
    [commandId, userId, source.mediaItemId, source.deviceId, source.batchId, source.version]);
    await sign({
      commandId, confirmationId, deviceId: source.deviceId, itemId: source.mediaItemId,
      sourceOperationId, expectedVersion: source.version, recentAuthAt: recentAuthIso,
      type: 'PERMANENT_DELETE', expiresAt,
    });
    await db.query(`INSERT INTO "AuditEvent"
      ("userId","deviceId","actorId","actorType","resourceType","resourceId",action,outcome,"requestId")
      VALUES ($1,$2,$3,'USER','CLEANUP_OPERATION',$4,'PERMANENT_DELETE_REQUESTED','COMMITTED',$5)`,
    [userId, source.deviceId, userId, commandId, requestId]);
    return {
      operationId: commandId, commandId, confirmationId, itemId: source.mediaItemId,
      deviceId: source.deviceId, sourceOperationId, expectedVersion: source.version,
      recentAuthAt: recentAuthIso, status: 'CREATED' as const, expiresAt,
    };
  });
}

export async function applyWindowsRestoreResult(
  db: PoolClient, userId: string, itemId: string, sourceOperationId: string,
  result: DeviceCommandAcknowledgement,
): Promise<void> {
  const { commandId, deviceId, expectedVersion, status, failureReason } = result;
  const updated = await db.query(`UPDATE "CleanupOperation" SET status=$6,"failureCode"=$7,"completedAt"=clock_timestamp()
    WHERE "userId"=$1 AND id=$2 AND "mediaItemId"=$3 AND "deviceId"=$4 AND "expectedVersion"=$5
      AND type='RESTORE' AND status='CREATED'`,
  [userId, commandId, itemId, deviceId, expectedVersion, status, failureReason ?? null]);
  if (!updated.rowCount) reject('STALE_COMMAND');

  if (status === 'SUCCEEDED') {
    await db.query(`UPDATE "TrashItem" SET "restoreAvailable"=false WHERE "userId"=$1 AND "operationId"=$2`,
      [userId, sourceOperationId]);
    const changed = await db.query(`UPDATE "MediaItem" SET state='RESTORED',version=version+1
      WHERE "userId"=$1 AND id=$2 AND version=$3 AND state='TRASHED'`, [userId, itemId, expectedVersion]);
    if (!changed.rowCount) reject('STALE_VERSION');
    await db.query(`INSERT INTO "LifecycleEvent"
      ("userId","mediaItemId","deviceId","eventType","fromState","toState","itemVersion","actorType",sequence,"occurredAt")
      SELECT $1,$2,$3,'TRASH_RESTORED','TRASHED','RESTORED',$4,'DEVICE',coalesce(max(sequence),0)+1,clock_timestamp()
      FROM "LifecycleEvent" WHERE "userId"=$1`, [userId, itemId, deviceId, expectedVersion + 1]);
  } else {
    await db.query(`INSERT INTO "LifecycleEvent"
      ("userId","mediaItemId","deviceId","eventType","fromState","toState","itemVersion","actorType",sequence,"occurredAt")
      SELECT $1,$2,$3,'RESTORE_FAILED','TRASHED','TRASHED',$4,'DEVICE',coalesce(max(sequence),0)+1,clock_timestamp()
      FROM "LifecycleEvent" WHERE "userId"=$1`, [userId, itemId, deviceId, expectedVersion]);
  }
}

export async function applyWindowsPermanentDeleteResult(
  db: PoolClient, userId: string, itemId: string, sourceOperationId: string,
  result: DeviceCommandAcknowledgement,
): Promise<void> {
  const { commandId, deviceId, expectedVersion, status, failureReason } = result;
  const updated = await db.query(`UPDATE "CleanupOperation" SET status=$6,"failureCode"=$7,"completedAt"=clock_timestamp()
    WHERE "userId"=$1 AND id=$2 AND "mediaItemId"=$3 AND "deviceId"=$4 AND "expectedVersion"=$5
      AND type='PERMANENT_DELETE' AND status='CREATED'`,
  [userId, commandId, itemId, deviceId, expectedVersion, status, failureReason ?? null]);
  if (!updated.rowCount) reject('STALE_COMMAND');

  if (status === 'SUCCEEDED') {
    await db.query(`UPDATE "TrashItem" SET "restoreAvailable"=false WHERE "userId"=$1 AND "operationId"=$2`,
      [userId, sourceOperationId]);
    const changed = await db.query(`UPDATE "MediaItem" SET state='PERMANENTLY_DELETED',version=version+1
      WHERE "userId"=$1 AND id=$2 AND version=$3 AND state='TRASHED'`, [userId, itemId, expectedVersion]);
    if (!changed.rowCount) reject('STALE_VERSION');
    await db.query(`INSERT INTO "LifecycleEvent"
      ("userId","mediaItemId","deviceId","eventType","fromState","toState","itemVersion","actorType",sequence,"occurredAt")
      SELECT $1,$2,$3,'PERMANENTLY_DELETED','TRASHED','PERMANENTLY_DELETED',$4,'DEVICE',coalesce(max(sequence),0)+1,clock_timestamp()
      FROM "LifecycleEvent" WHERE "userId"=$1`, [userId, itemId, deviceId, expectedVersion + 1]);
  } else {
    await db.query(`INSERT INTO "LifecycleEvent"
      ("userId","mediaItemId","deviceId","eventType","fromState","toState","itemVersion","actorType",sequence,"occurredAt")
      SELECT $1,$2,$3,'PERMANENT_DELETE_FAILED','TRASHED','TRASHED',$4,'DEVICE',coalesce(max(sequence),0)+1,clock_timestamp()
      FROM "LifecycleEvent" WHERE "userId"=$1`, [userId, itemId, deviceId, expectedVersion]);
  }
}
