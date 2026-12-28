import { createHash, randomUUID } from 'node:crypto';
import type { Pool } from 'pg';
import { enqueueJob, type JobConnection } from '../jobs.js';
import { deriveExpirationStatus, evaluateLifecycleDecision, type LifecycleDecision } from './policy.js';
import { resolveExpiration, utcTimestamp, type ExpirationChoice } from './expiration.js';
import { type UtcInstant } from './time.js';

export interface DecisionRequest {
  readonly itemId: string;
  readonly expectedVersion: number;
  readonly idempotencyKey: string;
  readonly requestId: string;
  readonly action: 'schedule' | 'extend' | 'keep';
  readonly choice?: ExpirationChoice;
}

export interface ItemRow {
  readonly state: string;
  readonly version: number;
  readonly expiryMicros: string | null;
  readonly decisionTimezone: string;
  readonly isProtected: boolean;
  readonly keepForever: boolean;
}

type Accepted = Extract<ReturnType<typeof evaluateLifecycleDecision>, { accepted: true }>;

export class LifecycleError extends Error {
  constructor(readonly code: string) {
    super(code);
  }
}

export async function tenantContext(db: JobConnection, userId: string): Promise<void> {
  await db.query("SELECT set_config('memento.user_id', $1, true)", [userId]);
  // Serialize item writes and sequence allocation within one account.
  await db.query("SELECT pg_advisory_xact_lock(hashtextextended('lifecycle:' || $1, 0))", [userId]);
}

export async function databaseClock(db: JobConnection): Promise<UtcInstant> {
  const clock = (await db.query<{ micros: string }>(
    'SELECT (extract(epoch FROM clock_timestamp()) * 1000000)::bigint::text AS micros',
  )).rows[0];
  if (!clock) throw new Error('LIFECYCLE_CLOCK_UNAVAILABLE');
  return BigInt(clock.micros);
}

export async function lockItem(db: JobConnection, userId: string, itemId: string): Promise<ItemRow | undefined> {
  return loadItem(db, userId, itemId, true);
}

async function loadItem(db: JobConnection, userId: string, itemId: string, lock: boolean): Promise<ItemRow | undefined> {
  return (await db.query<ItemRow>(`
    SELECT m.state, m.version, m."keepForever", m."decisionTimezone",
           (extract(epoch FROM m."expiresAt") * 1000000)::bigint::text AS "expiryMicros",
           (m.protected OR EXISTS (
             SELECT FROM "ProtectedItem" p WHERE p."userId"=m."userId" AND p."mediaItemId"=m.id
           )) AS "isProtected"
    FROM "MediaItem" m WHERE m."userId"=$1 AND m.id=$2 AND m."deletedAt" IS NULL
    ${lock ? 'FOR UPDATE OF m' : ''}
  `, [userId, itemId])).rows[0];
}

export function itemExpiry(item: ItemRow): UtcInstant | null {
  return item.expiryMicros === null ? null : BigInt(item.expiryMicros);
}

export async function recordDecision(db: JobConnection, values: {
  userId: string; itemId: string; accepted: Accepted; scheduleId: string | null; requestId: string;
}): Promise<void> {
  const { userId, itemId, accepted, scheduleId, requestId } = values;
  const { event } = accepted;
  const actorType = event.actor === 'scheduler' || event.actor === 'review_service' ? 'SYSTEM' : 'USER';
  await db.query(`
    INSERT INTO "LifecycleEvent"
      ("userId", "mediaItemId", "eventType", "fromState", "toState", "itemVersion", "actorType", "expirationScheduleId", sequence, "occurredAt", "createdAt")
    SELECT $1,$2,$3,$4,$5,$6,$7,$8,COALESCE(MAX(sequence),0)+1,$9::timestamptz,clock_timestamp()
    FROM "LifecycleEvent" WHERE "userId"=$1
  `, [userId, itemId, event.decision, event.from, event.to, event.version, actorType, scheduleId, utcTimestamp(event.occurredAt)]);
  await db.query(`
    INSERT INTO "AuditEvent" ("userId","actorType","actorId","resourceType","resourceId",action,outcome,"requestId","createdAt")
    VALUES ($1,$2,$3,'MEDIA_ITEM',$4,$5,'COMMITTED',$6,clock_timestamp())
  `, [userId, actorType, actorType === 'USER' ? userId : null, itemId, event.decision, requestId]);
}

export async function refreshReviewTotals(db: JobConnection, userId: string, batchId: string): Promise<void> {
  await db.query(`
    UPDATE "CleanupBatch" b
    SET ("totalCount","totalBytes","unknownSizeCount") = (
      SELECT count(*)::int, coalesce(sum(m."byteSize"),0)::bigint,
             count(*) FILTER (WHERE m."byteSize" IS NULL)::int
      FROM "CleanupItem" i JOIN "MediaItem" m ON m."userId"=i."userId" AND m.id=i."mediaItemId"
      WHERE i."userId"=b."userId" AND i."batchId"=b.id AND i."expectedVersion"=m.version
        AND i.decision IS DISTINCT FROM 'SUPERSEDED'
    )
    WHERE b."userId"=$1 AND b.id=$2 AND b.status='OPEN'
  `, [userId, batchId]);
}

export const dueJobKind = 'LIFECYCLE_DUE';

export async function enqueueDue(db: JobConnection, userId: string, itemId: string, version: number, dueAt: string): Promise<void> {
  await enqueueJob(db, { userId, kind: dueJobKind, idempotencyKey: `${itemId}:${version}`, dueAt, payload: { itemId, version } });
}

export class LifecycleStore {
  constructor(readonly pool: Pool) {}

  private async transaction<T>(readOnly: boolean, work: (db: JobConnection) => Promise<T>): Promise<T> {
    const db = await this.pool.connect();
    try {
      await db.query(readOnly ? 'BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY' : 'BEGIN');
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

  async auditHistory(userId: string, cursor: string | null) {
    return this.transaction(true, async (db) => {
      await db.query("SELECT set_config('memento.user_id', $1, true)", [userId]);
      // Forced RLS scopes both scans. The role cannot select userId or private payloads.
      const { rows } = await db.query(`
        SELECT id, "createdAt" AS "recordedAt",
          CASE WHEN action='AuthSession_INSERT' THEN 'SESSION_CREATED'
            WHEN action='AuthSession_UPDATE' THEN 'SESSION_UPDATED'
            WHEN action IN ('AuthCredential_INSERT','AuthCredential_UPDATE') THEN 'CREDENTIAL_CHANGE'
            WHEN action IN ('SCHEDULE_ABSOLUTE','EVALUATE_DUE','KEEP_EXPIRED','RESUME_SCHEDULE','SCHEDULE','RESCHEDULE','EXTEND_ABSOLUTE','EXTEND','KEEP_FOREVER',
            'EXPIRE','OPEN_REVIEW','WARN','CLEANUP_CONFIRMED','RESTORE_REQUESTED',
            'PERMANENT_DELETE_REQUESTED','COMMAND_DELIVERED','COMMAND_ACKNOWLEDGED',
            'COMMAND_CANCELLED','COMMAND_FAILED','COMMAND_SUCCEEDED','DEVICE_REGISTERED',
            'DEVICE_REVOKED','COMMAND_UNCERTAIN','ANDROID_RECEIPT_UNCERTAIN','ANDROID_RECEIPT_FAILED',
            'ANDROID_RECEIPT_SUCCEEDED','CLEANUP_UNAVAILABLE','CONFLICT') THEN action
            ELSE 'OTHER_ACTIVITY' END AS event,
          CASE WHEN outcome IN ('RECORDED','COMMITTED','DENIED','FAILED','UNCERTAIN','CONFLICT','PENDING')
            THEN outcome ELSE 'UNKNOWN' END AS outcome
        FROM "AuditEvent"
        WHERE $1::uuid IS NULL OR ("createdAt",id) <
          (SELECT "createdAt",id FROM "AuditEvent" WHERE id=$1)
        ORDER BY "createdAt" DESC,id DESC LIMIT 101
      `, [cursor]);
      return { items: rows.slice(0,100), nextCursor: rows.length > 100 ? rows[99]?.id : null };
    });
  }

  async projection(userId: string, cursor: string | null, history: boolean, calendar?: {from?:string|undefined;to?:string|undefined}) {
    return this.transaction(true, async (db) => {
      await db.query("SELECT set_config('memento.user_id', $1, true)", [userId]);
      const { rows } = await db.query(history ? `
        SELECT id, "createdAt" AS "recordedAt",
          CASE WHEN "eventType"='MEDIA_OBSERVATION' THEN 'MEDIA_OBSERVATION'
               WHEN metadata->>'decision' IN ('SCHEDULE_ABSOLUTE','EVALUATE_DUE','KEEP_EXPIRED','RESUME_SCHEDULE','SCHEDULE','RESCHEDULE','EXTEND_ABSOLUTE','KEEP_FOREVER',
                 'OPEN_REVIEW','MARK_EXPIRED','WARN','EXPIRE','EXTEND') THEN metadata->>'decision'
               ELSE 'LIFECYCLE_TRANSITION' END AS event
        FROM "SyncEvent" WHERE "userId"=$1 AND sequence IS NOT NULL
          AND "eventType" IN ('LIFECYCLE_TRANSITION','MEDIA_OBSERVATION')
          AND ($2::uuid IS NULL OR sequence < (SELECT sequence FROM "SyncEvent" WHERE "userId"=$1 AND id=$2))
        ORDER BY sequence DESC LIMIT 101
      ` : `
        SELECT m.id AS "itemId", m.state, m.version, m."byteSize"::text, m."expiresAt",
          m."decisionTimezone",m."keepForever",
          COALESCE((SELECT json_agg(json_build_object('deviceId',l."deviceId",'availability',
            CASE WHEN l.availability IN ('AVAILABLE','MISSING','DEVICE_OFFLINE','PERMISSION_REQUIRED',
            'PENDING','CONFLICT','UNAVAILABLE') THEN l.availability ELSE 'UNKNOWN' END) ORDER BY l.id)
            FROM "MediaLocation" l WHERE l."userId"=m."userId" AND l."mediaItemId"=m.id),'[]') AS locations
        FROM "MediaItem" m WHERE m."userId"=$1 AND m."deletedAt" IS NULL
          AND ($2::uuid IS NULL OR m.id>$2)
          AND (NOT $3::boolean OR m."expiresAt" IS NOT NULL)
          AND ($4::date IS NULL OR m."expiresAt" >= ($4::date::timestamp AT TIME ZONE 'UTC'))
          AND ($5::date IS NULL OR m."expiresAt" < (($5::date+1)::timestamp AT TIME ZONE 'UTC'))
        ORDER BY m.id LIMIT 101
      `, history ? [userId,cursor] : [userId,cursor,!!calendar,calendar?.from,calendar?.to]);
      const items = rows.slice(0,100);
      return {items, nextCursor: rows.length>100 ? items.at(-1)?.[history?'id':'itemId'] : null};
    });
  }

  async listReviews(userId: string, cursor: string | null) {
    return this.transaction(true, async (db) => {
      await db.query("SELECT set_config('memento.user_id', $1, true)", [userId]);
      const { rows } = await db.query(`
        SELECT id AS "batchId","deviceId",to_char("reviewDate",'YYYY-MM-DD') AS "reviewDate"
        FROM "CleanupBatch"
        WHERE "userId"=$1 AND ($2::uuid IS NULL OR id>$2) AND status='OPEN'
          AND "deviceId" IS NOT NULL AND "totalCount">0
        ORDER BY id LIMIT 101
      `, [userId, cursor]);
      const items = rows.slice(0, 100);
      return { items, nextCursor: rows.length > 100 ? items.at(-1)?.batchId : null };
    });
  }

  async readItem(userId: string, itemId: string) {
    return this.transaction(true, async (db) => {
      await db.query("SELECT set_config('memento.user_id', $1, true)", [userId]);
      const item = await loadItem(db, userId, itemId, false);
      if (!item) throw new LifecycleError('NOT_FOUND');
      const expiresAt = itemExpiry(item);
      const now = await databaseClock(db);
      return {
        itemId,
        version: item.version,
        state: item.state,
        isProtected: item.isProtected || item.keepForever,
        keepForever: item.keepForever,
        expiresAt: expiresAt === null ? null : utcTimestamp(expiresAt),
        decisionTimezone: item.decisionTimezone,
        expirationStatus: deriveExpirationStatus({ ...item, expiresAt }, now),
      };
    });
  }

  async review(userId: string, batchId: string, cursor: string | null) {
    return this.transaction(true, async (db) => {
      await db.query("SELECT set_config('memento.user_id', $1, true)", [userId]);
      const batch = (await db.query(`
        SELECT b.id AS "batchId",b."deviceId",to_char(b."reviewDate",'YYYY-MM-DD') AS "reviewDate",
               b."totalCount",b."totalBytes"::text AS "knownTotalBytes",b."unknownSizeCount"
        FROM "CleanupBatch" b WHERE b."userId"=$1 AND b.id=$2 AND b.status='OPEN' AND b."deviceId" IS NOT NULL
      `, [userId, batchId])).rows[0];
      if (!batch) throw new LifecycleError('NOT_FOUND');
      const { rows } = await db.query(`
        SELECT i.id AS cursor,m.id AS "itemId",i."expectedVersion",
          to_char(m."expiresAt" AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "expiresAt",
          m."decisionTimezone",m."byteSize"::text AS "byteSize",location."expectedObservationVersion",
          CASE
            WHEN m.protected OR m."keepForever" OR EXISTS(
              SELECT FROM "ProtectedItem" p WHERE p."userId"=m."userId" AND p."mediaItemId"=m.id
            ) THEN 'PROTECTED'
            WHEN d.status IN ('REVOKED','LOST','DELETED') THEN 'DEVICE_REVOKED'
            WHEN d.status IS DISTINCT FROM 'ACTIVE' THEN 'WAITING_FOR_DEVICE'
            WHEN location.states IS NULL THEN 'MISSING'
            WHEN 'AVAILABLE'=ANY(location.states) THEN 'PENDING'
            WHEN 'DEVICE_OFFLINE'=ANY(location.states) THEN 'DEVICE_OFFLINE'
            WHEN 'PERMISSION_REQUIRED'=ANY(location.states) THEN 'PERMISSION_REQUIRED'
            WHEN location.states <@ ARRAY['MISSING']::text[] THEN 'MISSING'
            ELSE 'WAITING_FOR_DEVICE'
          END AS availability
        FROM "CleanupItem" i JOIN "MediaItem" m ON m."userId"=i."userId" AND m.id=i."mediaItemId"
        LEFT JOIN "Device" d ON d."userId"=i."userId" AND d.id=$3
        LEFT JOIN LATERAL (
          SELECT array_agg(l.availability) AS states,
            max(l.version) FILTER (WHERE l."locatorType"='OBSERVATION_ID') AS "expectedObservationVersion"
          FROM "MediaLocation" l
          WHERE l."userId"=i."userId" AND l."mediaItemId"=m.id AND l."deviceId"=$3
        ) location ON true
        WHERE i."userId"=$1 AND i."batchId"=$2 AND ($4::uuid IS NULL OR i.id>$4)
          AND i."expectedVersion"=m.version AND m."expiresAt" IS NOT NULL
          AND i.decision IS DISTINCT FROM 'SUPERSEDED'
        ORDER BY i.id LIMIT 101
      `, [userId, batchId, batch.deviceId, cursor]);
      const items = rows.slice(0, 100);
      return {
        ...batch,
        items: items.map(({ cursor: _cursor, expectedObservationVersion, ...item }) =>
          ({ ...item, ...(expectedObservationVersion === null ? {} : { expectedObservationVersion }) })),
        nextCursor: rows.length > 100 ? items.at(-1)?.cursor : null,
      };
    });
  }

  async decide(userId: string, request: DecisionRequest) {
    return this.transaction(false, async (db) => {
      await tenantContext(db, userId);
      return this.decideInTransaction(db, userId, request);
    });
  }

  /** Caller owns the transaction and has set tenantContext before authorizing the item. */
  async decideInTransaction(db: JobConnection, userId: string, request: DecisionRequest) {
    const { itemId, expectedVersion, idempotencyKey, requestId, action, choice } = request;
    const fingerprint = createHash('sha256').update(JSON.stringify([
      action, itemId, expectedVersion, choice?.preset, choice?.decisionTimezone,
      choice?.durationMinutes, choice?.expiresAt, choice?.localDateTime,
    ])).digest('hex');
    const receipt = (await db.query(`
      SELECT "requestHash", result FROM "LifecycleDecisionReceipt"
      WHERE "userId"=$1 AND "idempotencyKey"=$2 AND "expiresAt">clock_timestamp()
    `, [userId, idempotencyKey])).rows[0];
    if (receipt) {
      if (receipt.requestHash !== fingerprint) throw new LifecycleError('IDEMPOTENCY_CONFLICT');
      return receipt.result;
    }

    const item = await lockItem(db, userId, itemId);
    if (!item) throw new LifecycleError('NOT_FOUND');
    if (item.version !== expectedVersion) throw new LifecycleError('STALE_VERSION');
    const now = await databaseClock(db);
    const hasExecutableOperation = (await db.query(`
      SELECT 1 FROM "CleanupOperation" WHERE "userId"=$1 AND "mediaItemId"=$2
        AND status IN ('CREATED','QUEUED','RUNNING') LIMIT 1
    `, [userId, itemId])).rowCount !== 0;

    const resolution = choice ? resolveExpiration(choice, now) : undefined;
    if (resolution && !resolution.ok) throw new LifecycleError(resolution.code);
    const expiration = resolution?.expiration;
    let decision: LifecycleDecision;
    let actor = 'user';
    if (action === 'keep') {
      decision = { kind: item.state === 'EXPIRED' ? 'KEEP_EXPIRED' : 'KEEP_FOREVER' };
    } else {
      if (!expiration) throw new LifecycleError('INVALID_DATE');
      if (action === 'extend') {
        actor = 'user_extend';
        decision = { kind: 'EXTEND_ABSOLUTE', expiration };
      } else if (item.state === 'AWAITING_DECISION') {
        actor = 'user_or_rule';
        decision = { kind: 'SCHEDULE_ABSOLUTE', expiration };
      } else {
        decision = { kind: item.state === 'KEPT_FOREVER' ? 'RESUME_SCHEDULE' : 'RESCHEDULE', expiration };
      }
    }
    const accepted = evaluateLifecycleDecision({
      snapshot: { ...item, expiresAt: itemExpiry(item), hasExecutableOperation },
      decision, actor, expectedVersion, now,
    });
    if (!accepted.accepted) throw new LifecycleError(accepted.code);

    const instant = utcTimestamp(now);
    const previous = (await db.query<{ id: string }>(`
      UPDATE "ExpirationSchedule" SET "supersededAt"=$3
      WHERE "userId"=$1 AND "mediaItemId"=$2 AND "supersededAt" IS NULL RETURNING id
    `, [userId, itemId, instant])).rows[0];
    const newSchedule = accepted.schedule.kind === 'replace' ? expiration : undefined;
    const expiresAt = newSchedule ? utcTimestamp(newSchedule.expiresAt) : null;
    const scheduleId = newSchedule ? randomUUID() : previous?.id ?? null;
    if (newSchedule) {
      await db.query(`
        INSERT INTO "ExpirationSchedule" (id,"userId","mediaItemId",preset,"expiresAt","decisionTimezone","decisionSource","createdBy","resolvedOffset")
        VALUES ($1,$2::uuid,$3,$4,$5,$6,'USER',$2::uuid::text,$7)
      `, [scheduleId, userId, itemId, newSchedule.preset, expiresAt, newSchedule.decisionTimezone, newSchedule.resolvedOffset]);
    }
    const updated = await db.query(`
      UPDATE "MediaItem" SET state=$3,version=$4,"keepForever"=$5,"expiresAt"=$6,"decisionTimezone"=$7
      WHERE "userId"=$1 AND id=$2 AND version=$8
    `, [userId, itemId, accepted.event.to, accepted.event.version, accepted.keepForever, expiresAt,
      newSchedule?.decisionTimezone ?? item.decisionTimezone, expectedVersion]);
    if (updated.rowCount !== 1) throw new LifecycleError('STALE_VERSION');

    const invalidated = await db.query<{ batchId: string }>(`
      UPDATE "CleanupItem" i SET "selected"=false, decision='SUPERSEDED', "decidedAt"=$3
      FROM "CleanupBatch" b
      WHERE i."userId"=$1 AND i."mediaItemId"=$2 AND b."userId"=i."userId" AND b.id=i."batchId"
        AND b.status='OPEN' AND i.decision IS DISTINCT FROM 'SUPERSEDED'
      RETURNING i."batchId"
    `, [userId, itemId, instant]);
    for (const { batchId } of invalidated.rows) await refreshReviewTotals(db, userId, batchId);
    await recordDecision(db, { userId, itemId, accepted, scheduleId, requestId });
    if (expiresAt) await enqueueDue(db, userId, itemId, accepted.event.version, expiresAt);

    const result = {
      itemId, version: accepted.event.version, state: accepted.event.to, keepForever: accepted.keepForever,
      expiresAt, decisionTimezone: newSchedule?.decisionTimezone ?? null, resolvedOffset: newSchedule?.resolvedOffset ?? null,
    };
    await db.query(`
      INSERT INTO "LifecycleDecisionReceipt" ("userId","idempotencyKey","requestHash",result,"expiresAt")
      VALUES ($1,$2,$3,$4::jsonb,clock_timestamp()+interval '720 hours')
      ON CONFLICT ("userId","idempotencyKey") DO UPDATE SET
        "requestHash"=EXCLUDED."requestHash",result=EXCLUDED.result,"expiresAt"=EXCLUDED."expiresAt"
    `, [userId, idempotencyKey, fingerprint, JSON.stringify(result)]);
    return result;
  }
}
