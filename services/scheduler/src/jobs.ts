import { randomUUID, createHash } from 'node:crypto';
import type { PoolClient } from 'pg';
export const claimJobSql = `
WITH candidate AS (
 SELECT id FROM "DurableJob"
 WHERE ((status IN ('READY','RETRY_WAIT') AND "dueAt" <= now())
 OR (status = 'LEASED' AND "leaseUntil" <= now())) AND attempts < "maxAttempts"
 ORDER BY "dueAt", id FOR UPDATE SKIP LOCKED LIMIT 1
)
UPDATE "DurableJob" j SET status = 'LEASED', attempts = attempts + 1,
 "leaseUntil" = now() + interval '60 seconds', "updatedAt" = now()
FROM candidate WHERE j.id = candidate.id RETURNING j.*`;
export interface Job { id: string; userId: string; kind: string; attempts: number; maxAttempts: number; idempotencyKey: string }
export type JobConnection = Pick<PoolClient, 'query'>;
export async function enqueueJob(db:JobConnection,input:{userId:string;kind:string;idempotencyKey:string;dueAt:Date|string;payload:unknown}):Promise<Job> {
 // Database-originated UTC strings preserve precision beyond JavaScript Date.
 const dueAt=typeof input.dueAt==='string'?input.dueAt:input.dueAt.toISOString();
 const fingerprint=createHash('sha256').update(JSON.stringify({dueAt,payload:input.payload})).digest('hex');
 const values=[randomUUID(),input.userId,input.kind,input.idempotencyKey,input.dueAt,JSON.stringify(input.payload),fingerprint];
 const inserted=await db.query('INSERT INTO "DurableJob" (id,"userId",kind,"idempotencyKey","dueAt",payload,"requestFingerprint") VALUES ($1,$2,$3,$4,$5,$6::jsonb,$7) ON CONFLICT ("userId",kind,"idempotencyKey") DO NOTHING RETURNING *',values);
 if(inserted.rows[0])return inserted.rows[0];
 const existing=await db.query('SELECT * FROM "DurableJob" WHERE "userId"=$1 AND kind=$2 AND "idempotencyKey"=$3 AND "requestFingerprint"=$4',[input.userId,input.kind,input.idempotencyKey,fingerprint]);
 if(!existing.rows[0])throw new Error('JOB_IDEMPOTENCY_CONFLICT');
 return existing.rows[0];
}
// Handlers run in the same transaction as the receipt. Only transactional database
// effects are supported; external effects need a separate persisted outbox.
export async function runOneJob(db: JobConnection, handlers: ReadonlyMap<string, (db: JobConnection, job: Job) => Promise<void>>): Promise<boolean> {
 await db.query('BEGIN');
 try {
  await db.query(`UPDATE "DurableJob" SET status='DEAD', "leaseUntil"=NULL, "updatedAt"=now() WHERE status='LEASED' AND "leaseUntil" <= now() AND attempts >= "maxAttempts"`);
  const job = (await db.query(claimJobSql)).rows[0];
  if (!job) { await db.query('COMMIT'); return false; }
  await db.query('SAVEPOINT job_effect');
  try {
   const handler = handlers.get(job.kind);
   if (!handler) throw new Error('UNSUPPORTED_JOB_KIND');
   await handler(db,job);
   await db.query(`UPDATE "DurableJob" SET status='SUCCEEDED', "leaseUntil"=NULL, "updatedAt"=now() WHERE id=$1`,[job.id]);
  } catch {
   await db.query('ROLLBACK TO SAVEPOINT job_effect');
   await db.query(`UPDATE "DurableJob" SET status=CASE WHEN attempts >= "maxAttempts" THEN 'DEAD'::"JobStatus" ELSE 'RETRY_WAIT'::"JobStatus" END, "dueAt"=now()+make_interval(secs => LEAST(3600, power(2,LEAST(attempts,11))::int)), "leaseUntil"=NULL, "lastErrorCode"='HANDLER_FAILED', "updatedAt"=now() WHERE id=$1`,[job.id]);
  }
  await db.query('COMMIT'); return true;
 } catch(error) { await db.query('ROLLBACK'); throw error; }
}
