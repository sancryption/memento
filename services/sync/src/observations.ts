import type { PoolClient } from 'pg';
import { DeviceProtocolError, once, sha256 } from '@memento/devices';
import type {
  DeviceObservationEvent, DeviceSyncPushResult,
} from '../../../packages/generated-clients/typescript/device-sync.mjs';

function rejected(event: DeviceObservationEvent, errorCode: string): DeviceSyncPushResult {
  return { clientEventId: event.clientEventId, status: 'REJECTED', sequence: null, errorCode };
}

async function apply(db: PoolClient, account: string, device: string, event: DeviceObservationEvent,
  fingerprint: string): Promise<DeviceSyncPushResult> {
  const { itemId, baseVersion, observation } = event;
  const itemValues = [account, itemId, observation.mediaType, observation.byteSize, observation.createdAt, observation.modifiedAt];
  if (baseVersion === 0) {
    if (observation.availability !== 'AVAILABLE') return rejected(event, 'INVALID_OBSERVATION');
    const result = await db.query(`INSERT INTO "MediaItem"
      ("userId",id,"mediaType","byteSize","createdAt","modifiedAt","contentIdentity",state)
      VALUES ($1,$2::uuid,$3,$4,$5,$6,'observation:' || $2::uuid::text,'AWAITING_DECISION')
      ON CONFLICT DO NOTHING RETURNING id`, itemValues);
    if (!result.rowCount) return rejected(event, 'ITEM_ID_UNAVAILABLE');
    await db.query(`INSERT INTO "MediaLocation"
      ("userId","deviceId","mediaItemId","locatorType","identityToken",availability,version,"lastVerifiedAt","updatedAt")
      VALUES ($1,$2,$3::uuid,'OBSERVATION_ID',$3::uuid::text,'AVAILABLE',1,clock_timestamp(),clock_timestamp())`,
    [account, device, itemId]);
  } else {
    const location = (await db.query<{ id: string; version: number }>(`SELECT l.id,l.version FROM "MediaLocation" l
      JOIN "MediaItem" m ON m."userId"=l."userId" AND m.id=l."mediaItemId"
      WHERE l."userId"=$1 AND l."deviceId"=$2 AND l."mediaItemId"=$3 AND l."locatorType"='OBSERVATION_ID'
        AND m."deletedAt" IS NULL`, [account, device, itemId])).rows[0];
    if (!location) return rejected(event, 'NOT_FOUND');
    if (location.version !== baseVersion) return rejected(event, 'STALE_VERSION');
    // A signed observation updates the device location and descriptive metadata only.
    await db.query(`UPDATE "MediaItem" SET "mediaType"=$3,"byteSize"=$4,"createdAt"=$5,"modifiedAt"=$6
      WHERE "userId"=$1 AND id=$2`, itemValues);
    await db.query(`UPDATE "MediaLocation" SET availability=$4,version=$5,
      "lastVerifiedAt"=clock_timestamp(),"updatedAt"=clock_timestamp()
      WHERE "userId"=$1 AND "deviceId"=$2 AND id=$3`,
    [account, device, location.id, observation.availability, baseVersion + 1]);
  }

  // DeviceStore.signed holds the account lifecycle lock shared by the lifecycle trigger.
  const inserted = (await db.query<{ sequence: string }>(`INSERT INTO "SyncEvent"
    ("userId","deviceId","clientEventId",direction,sequence,"eventType","payloadCiphertext",metadata,"requestHash")
    SELECT $1,$2,$3,'PUSH',COALESCE(max(sequence),0)+1,'MEDIA_OBSERVATION','',$4,$5
    FROM "SyncEvent" WHERE "userId"=$1 RETURNING sequence::text`, [account, device, event.clientEventId,
    JSON.stringify({ itemId, version: baseVersion + 1, occurredAt: event.clientOccurredAt, observation }), fingerprint])).rows[0];
  if (!inserted) throw new Error('SYNC_EVENT_NOT_APPENDED');
  return { clientEventId: event.clientEventId, status: 'ACCEPTED', sequence: inserted.sequence, errorCode: null };
}

export async function pushObservations(db: PoolClient, account: string, device: string,
  events: readonly DeviceObservationEvent[]): Promise<DeviceSyncPushResult[]> {
  const platform = await db.query(`SELECT 1 FROM "Device" WHERE "userId"=$1 AND id=$2
    AND platform IN ('WINDOWS','ANDROID') AND status='ACTIVE'`, [account, device]);
  if (!platform.rowCount) throw new DeviceProtocolError('OBSERVATION_PLATFORM_UNSUPPORTED', 403);
  const results: DeviceSyncPushResult[] = [];
  for (const event of events) {
    const identity = ['MEDIA_OBSERVATION', event.clientEventId, event.itemId, event.baseVersion,
      event.clientOccurredAt, event.idempotencyKey, event.observation.mediaType, event.observation.byteSize,
      event.observation.createdAt, event.observation.modifiedAt, event.observation.availability];
    const fingerprint = sha256(JSON.stringify(identity));
    const previous = (await db.query<{ requestHash: string; sequence: string }>(`SELECT "requestHash",sequence::text
      FROM "SyncEvent" WHERE "userId"=$1 AND "deviceId"=$2 AND direction='PUSH' AND "clientEventId"=$3`,
    [account, device, event.clientEventId])).rows[0];
    if (previous) {
      results.push(previous.requestHash === fingerprint
        ? { clientEventId: event.clientEventId, status: 'ACCEPTED', sequence: previous.sequence, errorCode: null }
        : rejected(event, 'DUPLICATE_EVENT_CONFLICT'));
      continue;
    }
    try {
      results.push(await once(db, account, `sync-event:${device}`, event.idempotencyKey, identity,
        () => apply(db, account, device, event, fingerprint)));
    } catch (error) {
      if (!(error instanceof DeviceProtocolError)) throw error;
      results.push(rejected(event, error.code));
    }
  }
  return results;
}
