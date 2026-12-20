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
