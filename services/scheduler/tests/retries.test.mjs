import test from 'node:test';
import assert from 'node:assert/strict';
const url=process.env.TEST_DATABASE_URL;
test('unsupported jobs roll back effects and reach DEAD at attempt limit',{skip:!url},async()=>{
 const {Pool}=await import('pg');const {runOneJob}=await import('../dist/jobs.js');const {randomUUID}=await import('node:crypto');const pool=new Pool({connectionString:url});const user=randomUUID(),id=randomUUID();
 try {
  await pool.query('INSERT INTO "User" (id,email) VALUES ($1,$2)',[user,`${user}@example.invalid`]);
  await pool.query('INSERT INTO "DurableJob" (id,"userId",kind,"idempotencyKey","dueAt",payload,"maxAttempts") VALUES ($1,$2,\'UNSUPPORTED\',\'dead\',now(),\'{}\',1)',[id,user]);
  const db=await pool.connect();try{await runOneJob(db,new Map());}finally{db.release();}
  assert.equal((await pool.query('SELECT status FROM "DurableJob" WHERE id=$1',[id])).rows[0].status,'DEAD');
 }finally{await pool.end();}
});

test('failed effects roll back, retry waits, and the next attempt commits once',{skip:!url},async()=>{
 const {Pool}=await import('pg');const {runOneJob}=await import('../dist/jobs.js');const {randomUUID}=await import('node:crypto');
 const pool=new Pool({connectionString:url});const user=randomUUID(),id=randomUUID();const db=await pool.connect();
 try {
  await db.query('INSERT INTO "User" (id,email) VALUES ($1,$2)',[user,`${user}@example.invalid`]);
  await db.query('INSERT INTO "DurableJob" (id,"userId",kind,"idempotencyKey","dueAt",payload,"maxAttempts") VALUES ($1,$2,\'RETRY_PROBE\',\'retry\',now(),\'{}\',2)',[id,user]);
  let calls=0;
  const handlers=new Map([['RETRY_PROBE',async connection=>{
   calls++;await connection.query('UPDATE "User" SET locale=\'fr-FR\' WHERE id=$1',[user]);
   if(calls===1)throw new Error('synthetic handler failure');
  }]]);
  assert.equal(await runOneJob(db,handlers),true);
  const first=(await db.query('SELECT status,attempts,"dueAt">now() AS waiting,"leaseUntil","lastErrorCode" FROM "DurableJob" WHERE id=$1',[id])).rows[0];
  assert.equal(first.status,'RETRY_WAIT');assert.equal(first.attempts,1);assert.equal(first.waiting,true);assert.equal(first.leaseUntil,null);assert.equal(first.lastErrorCode,'HANDLER_FAILED');
  assert.equal((await db.query('SELECT locale FROM "User" WHERE id=$1',[user])).rows[0].locale,'en-US');
  await db.query('UPDATE "DurableJob" SET "dueAt"=now()-interval \'1 second\' WHERE id=$1',[id]);
  assert.equal(await runOneJob(db,handlers),true);
  const second=(await db.query('SELECT status,attempts FROM "DurableJob" WHERE id=$1',[id])).rows[0];
  assert.equal(second.status,'SUCCEEDED');assert.equal(second.attempts,2);assert.equal(calls,2);
  assert.equal((await db.query('SELECT locale FROM "User" WHERE id=$1',[user])).rows[0].locale,'fr-FR');
  await runOneJob(db,handlers);assert.equal(calls,2);
 }finally{db.release();await pool.end();}
});
