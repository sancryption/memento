import type { PoolClient } from 'pg';
import { DeviceProtocolError, once, sha256 } from '@memento/devices';
import { LifecycleError, LifecycleStore } from '@memento/scheduler';
import { SyncCursor } from './cursor.js';
import { pushObservations } from './observations.js';
import type {
  DeviceLifecycleEvent, DeviceObservationEvent, DeviceSyncPushResult, SyncLifecycleEvent, SyncObservationEvent,
} from '../../../packages/generated-clients/typescript/device-sync.mjs';

type LifecycleSubmission = Omit<DeviceLifecycleEvent, 'decision'> & {
  readonly decision?: { readonly expiresAt: string; readonly decisionTimezone: string } | undefined;
};
type ObservationRow = Omit<SyncObservationEvent, 'metadata' | 'itemId' | 'version' | 'occurredAt' | 'observation'> & {
  eventType: 'MEDIA_OBSERVATION';
  metadata: Pick<SyncObservationEvent, 'itemId' | 'version' | 'occurredAt' | 'observation'>;
};

export class SyncStore {
  constructor(private readonly lifecycle: LifecycleStore, private readonly cursors: SyncCursor) {}

  private async position(db: PoolClient, account: string, device: string, cursor?: string) {
    const clock = (await db.query<{ now: Date }>('SELECT clock_timestamp() AS now')).rows[0];
    if (!clock) throw new Error('SYNC_CLOCK_UNAVAILABLE');
    const now = clock.now.getTime();
    const sequence = cursor === undefined ? '0' : this.cursors.read(cursor, account, device, now);
    if (sequence !== '0') {
      const exists = await db.query(`SELECT 1 FROM "SyncEvent" WHERE "userId"=$1 AND sequence=$2 AND metadata IS NOT NULL`, [account, sequence]);
      if (!exists.rowCount) throw new DeviceProtocolError('SYNC_CURSOR_INVALID', 400);
    }
    await db.query(`UPDATE "Device" SET "lastSyncCursor"=GREATEST("lastSyncCursor",$3::bigint)
      WHERE "userId"=$1 AND id=$2`, [account, device, sequence]);
    return { now, sequence };
  }

  async pull(db: PoolClient, account: string, device: string, limit: number, cursor?: string, includeObservations = false) {
    const { now, sequence } = await this.position(db, account, device, cursor);
    const result = await db.query<SyncLifecycleEvent | ObservationRow>(`SELECT id AS "eventId","clientEventId","deviceId",
      sequence::text,"eventType",metadata FROM "SyncEvent"
      WHERE "userId"=$1 AND sequence>$2 AND metadata IS NOT NULL
      AND ("eventType"='LIFECYCLE_TRANSITION' OR ($4::boolean AND "eventType"='MEDIA_OBSERVATION'))
      ORDER BY "SyncEvent".sequence LIMIT $3`, [account, sequence, limit + 1, includeObservations]);
    const page = result.rows.slice(0, limit);
    const events: SyncLifecycleEvent[] = [];
    const observations: SyncObservationEvent[] = [];
    for (const row of page) {
      if (row.eventType === 'MEDIA_OBSERVATION') {
        const { metadata, ...event } = row;
        observations.push({ ...event, ...metadata });
      } else {
        events.push(row);
      }
    }
    return { events, ...(includeObservations ? { observations } : {}), hasMore: result.rows.length > limit,
      nextCursor: this.cursors.issue(account, device, page.at(-1)?.sequence ?? sequence, now) };
  }

  async push(db: PoolClient, account: string, device: string, key: string, requestId: string,
    input: { readonly cursor?: string | undefined } & (
      { readonly events: readonly LifecycleSubmission[] } | { readonly observations: readonly DeviceObservationEvent[] }
    )) {
    return once(db, account, `sync-push:${device}`, key, input, async () => {
      await this.position(db, account, device, input.cursor);
      if ('observations' in input)
        return { results: await pushObservations(db, account, device, input.observations) };
      const results: DeviceSyncPushResult[] = [];
      for (const event of input.events) {
        const rejected = (code: string): DeviceSyncPushResult => ({ clientEventId: event.clientEventId, status: 'REJECTED', sequence: null, errorCode: code });
        const accepted = (sequence: string): DeviceSyncPushResult => ({ clientEventId: event.clientEventId, status: 'ACCEPTED', sequence, errorCode: null });
        const identity = [event.clientEventId, event.itemId, event.baseVersion, event.action,
          event.clientOccurredAt, event.clientTimezone, event.idempotencyKey, event.decision?.expiresAt, event.decision?.decisionTimezone];
        const fingerprint = sha256(JSON.stringify(identity));
        const previous = (await db.query<{ requestHash: string; sequence: string }>(`SELECT "requestHash",sequence::text
          FROM "SyncEvent" WHERE "userId"=$1 AND "deviceId"=$2 AND direction='PUSH' AND "clientEventId"=$3`,
        [account, device, event.clientEventId])).rows[0];
        if (previous) {
          results.push(previous.requestHash === fingerprint ? accepted(previous.sequence) : rejected('DUPLICATE_EVENT_CONFLICT'));
          continue;
        }
        try {
          const receipt = await once(db, account, `sync-event:${device}`, event.idempotencyKey, identity, async () => {
            const located = await db.query(`SELECT 1 FROM "MediaLocation"
              WHERE "userId"=$1 AND "deviceId"=$2 AND "mediaItemId"=$3 LIMIT 1`, [account, device, event.itemId]);
            if (!located.rowCount) return rejected('NOT_FOUND');
            await db.query('SAVEPOINT sync_event');
            try {
              await db.query(`SELECT set_config('memento.sync_device_id',$1,true),set_config('memento.sync_event_id',$2,true),
                set_config('memento.sync_request_hash',$3,true),set_config('memento.sync_client_occurred_at',$4,true),
                set_config('memento.sync_client_timezone',$5,true)`,
              [device, event.clientEventId, fingerprint, event.clientOccurredAt, event.clientTimezone]);
              const action = event.action === 'KEEP_FOREVER' ? 'keep' : event.action === 'EXTEND' ? 'extend' : 'schedule';
              await this.lifecycle.decideInTransaction(db, account, {
                itemId: event.itemId, expectedVersion: event.baseVersion, requestId, action,
                idempotencyKey: `sync:${sha256(`${device}:${event.clientEventId}`)}`,
                ...(event.decision ? { choice: { expiresAt: event.decision.expiresAt,
                  decisionTimezone: event.decision.decisionTimezone, preset: 'CUSTOM' } } : {}),
              });
              const inserted = (await db.query<{ sequence: string }>(`SELECT sequence::text FROM "SyncEvent"
                WHERE "userId"=$1 AND "deviceId"=$2 AND "clientEventId"=$3 AND direction='PUSH'`,
              [account, device, event.clientEventId])).rows[0];
              if (!inserted) throw new Error('SYNC_EVENT_NOT_APPENDED');
              await db.query('RELEASE SAVEPOINT sync_event');
              return accepted(inserted.sequence);
            } catch (error) {
              if (!(error instanceof LifecycleError)) throw error;
              await db.query('ROLLBACK TO SAVEPOINT sync_event');
              await db.query('RELEASE SAVEPOINT sync_event');
              return rejected(error.code);
            }
          });
          results.push(receipt);
        } catch (error) {
          if (!(error instanceof DeviceProtocolError)) throw error;
          results.push(rejected(error.code));
        }
      }
      return { results };
    });
  }
}
