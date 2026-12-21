import test from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
const url=process.env.TEST_DATABASE_URL;
test('concurrent workers claim once and duplicate keys remain unique',{skip:!url},async()=>{
 const {Pool}=await import('pg');const {runOneJob,enqueueJob}=await import('../dist/jobs.js');
 const pool=new Pool({connectionString:url}); const user=randomUUID(),id=randomUUID();let calls=0;
 try {
  await pool.query('INSERT INTO "User" (id,email) VALUES ($1,$2)',[user,`${user}@example.invalid`]);
  await pool.query('INSERT INTO "DurableJob" (id,"userId",kind,"idempotencyKey","dueAt",payload) VALUES ($1,$2,\'TEST\',\'same\',now(),\'{}\')',[id,user]);
  const handlers=new Map([['TEST',async()=>{calls++;}]]);
  const run=async()=>{const db=await pool.connect();try{return await runOneJob(db,handlers);}finally{db.release();}};
  await Promise.all([run(),run()]); assert.equal(calls,1);
  const input={userId:user,kind:'DEDUP',idempotencyKey:'dedup-helper',dueAt:new Date('2099-01-01T00:00:00Z'),payload:{value:1}};
  const client=await pool.connect();try{const one=await enqueueJob(client,input);const two=await enqueueJob(client,input);assert.equal(one.id,two.id);await assert.rejects(enqueueJob(client,{...input,payload:{value:2}}),/JOB_IDEMPOTENCY_CONFLICT/);}finally{client.release();}
  assert.equal((await pool.query('SELECT status FROM "DurableJob" WHERE id=$1',[id])).rows[0].status,'SUCCEEDED');
  await assert.rejects(pool.query('INSERT INTO "DurableJob" (id,"userId",kind,"idempotencyKey","dueAt",payload) VALUES ($1,$2,\'TEST\',\'same\',now(),\'{}\')',[randomUUID(),user]));
 }finally{await pool.end();}
});
