import { randomUUID } from 'node:crypto';
import type { Job, JobConnection } from '../jobs.js';
import { evaluateLifecycleDecision } from './policy.js';
import { utcTimestamp } from './expiration.js';
import { decisionLocalDate } from './time.js';
import {
  databaseClock, enqueueDue, itemExpiry, lockItem, recordDecision, refreshReviewTotals, tenantContext,
} from './store.js';

const jobKey = /^([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}):([1-9][0-9]{0,9})$/i;

export async function discoverDue(db: JobConnection): Promise<void> {
  const candidates = (await db.query<{ userId: string; itemId: string; version: number; expiry: string }>(`
    SELECT "userId", "itemId", version,
           to_char("expiresAt" AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS expiry
    FROM lifecycle_due_candidates()
  `)).rows;
  for (const { userId, itemId, version, expiry } of candidates) {
    await enqueueDue(db, userId, itemId, version, expiry);
  }
  await db.query(`
    DELETE FROM "LifecycleDecisionReceipt"
    WHERE "expiresAt" IN (SELECT "expiresAt" FROM "LifecycleDecisionReceipt"
      WHERE "expiresAt" <= statement_timestamp() ORDER BY "expiresAt" LIMIT 128)
  `);
}

/** The claim, lifecycle events, review membership, and worker result commit together. */
export async function processDueJob(db: JobConnection, job: Job): Promise<void> {
  const [, itemId, rawVersion] = jobKey.exec(job.idempotencyKey) ?? [];
  if (!itemId || !rawVersion) throw new Error('INVALID_LIFECYCLE_JOB');
  const { userId } = job;
  const version = Number(rawVersion);
  await tenantContext(db, userId);
  const item = await lockItem(db, userId, itemId);
  if (!item || version !== item.version || item.isProtected || item.keepForever) return;
  const now = await databaseClock(db);
  const expiresAt = itemExpiry(item);
  if (expiresAt === null || expiresAt > now) return;
  const schedule = (await db.query<{ id: string }>(`
    SELECT id FROM "ExpirationSchedule" WHERE "userId"=$1 AND "mediaItemId"=$2
      AND "supersededAt" IS NULL AND "expiresAt"=$3
  `, [userId, itemId, utcTimestamp(expiresAt)])).rows[0];
  if (!schedule) return;
  const scheduleId = schedule.id;
  const snapshot = { ...item, expiresAt };

  if (snapshot.state === 'ACTIVE') {
    const expired = evaluateLifecycleDecision({
      snapshot, decision: { kind: 'EVALUATE_DUE' }, actor: 'scheduler', expectedVersion: version, now,
    });
    if (!expired.accepted) return;
    await updateState(db, userId, itemId, expired.event);
    await recordDecision(db, { userId, itemId, accepted: expired, scheduleId, requestId: job.id });
    Object.assign(snapshot, { state: expired.event.to, version: expired.event.version });
  }
  if (snapshot.state !== 'EXPIRED') return;

  const deviceIds = (await db.query<{ deviceId: string }>(`
    SELECT DISTINCT l."deviceId" FROM "MediaLocation" l JOIN "Device" d
      ON d."userId"=l."userId" AND d.id=l."deviceId"
    WHERE l."userId"=$1 AND l."mediaItemId"=$2 AND d.status='ACTIVE'
    ORDER BY l."deviceId"
  `, [userId, itemId])).rows;
  if (!deviceIds.length) return;
  const reviewDate = decisionLocalDate({ expiresAt, decisionTimezone: item.decisionTimezone });
  if (!reviewDate) throw new Error('REVIEW_DATE_UNAVAILABLE');
  const hasOpenMembership = (await db.query(`
    SELECT 1 FROM "CleanupItem" i JOIN "CleanupBatch" b ON b."userId"=i."userId" AND b.id=i."batchId"
    WHERE i."userId"=$1 AND i."mediaItemId"=$2 AND i.decision IS DISTINCT FROM 'SUPERSEDED'
      AND b.status='OPEN' LIMIT 1
  `, [userId, itemId])).rowCount !== 0;
  const review = evaluateLifecycleDecision({
    snapshot, decision: { kind: 'OPEN_REVIEW', hasOpenMembership }, actor: 'review_service',
    expectedVersion: snapshot.version, now,
  });
  if (!review.accepted) return;
  await updateState(db, userId, itemId, review.event);
  for (const { deviceId } of deviceIds) {
    const batch = (await db.query<{ id: string }>(`
      INSERT INTO "CleanupBatch" ("userId","deviceId","reviewDate") VALUES ($1,$2,$3)
      ON CONFLICT ("userId","deviceId","reviewDate") WHERE status='OPEN' AND "deviceId" IS NOT NULL
      DO UPDATE SET "reviewDate"=EXCLUDED."reviewDate" RETURNING id
    `, [userId, deviceId, reviewDate])).rows[0];
    if (!batch) throw new Error('REVIEW_BATCH_UNAVAILABLE');
    await db.query(`
      INSERT INTO "CleanupItem" ("userId","batchId","mediaItemId","selected","expectedVersion")
      VALUES ($1,$2,$3,false,$4)
      ON CONFLICT ("userId","batchId","mediaItemId") DO UPDATE
      SET "expectedVersion"=EXCLUDED."expectedVersion","selected"=false,decision=NULL,"decidedAt"=NULL
      WHERE "CleanupItem".decision='SUPERSEDED'
    `, [userId, batch.id, itemId, review.event.version]);
    await refreshReviewTotals(db, userId, batch.id);
  }
  await recordDecision(db, { userId, itemId, accepted: review, scheduleId, requestId: randomUUID() });
}

async function updateState(db: JobConnection, userId: string, itemId: string,
  event: { to: string; version: number; expectedVersion: number }): Promise<void> {
  const result = await db.query(`
    UPDATE "MediaItem" SET state=$3,version=$4 WHERE "userId"=$1 AND id=$2 AND version=$5
  `, [userId, itemId, event.to, event.version, event.expectedVersion]);
  if (result.rowCount !== 1) throw new Error('STALE_LIFECYCLE_JOB');
}
