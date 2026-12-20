import test from 'node:test';
import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
const url=process.env.TEST_DATABASE_URL;
test('claim transaction rolls back on process connection loss and can be reclaimed',{skip:!url},async()=>{
 const {Pool}=await import('pg');const {claimJobSql}=await import('../dist/jobs.js');const pool=new Pool({connectionString:url});const id=randomUUID(),user=randomUUID();
 try {
  await pool.query('INSERT INTO "User" (id,email) VALUES ($1,$2)',[user,`${user}@example.invalid`]);
  await pool.query('INSERT INTO "DurableJob" (id,"userId",kind,"idempotencyKey","dueAt",payload) VALUES ($1,$2,\'RECOVERY\',\'recovery\',now(),\'{}\')',[id,user]);
  const db=await pool.connect();await db.query('BEGIN');await db.query('SELECT id FROM "DurableJob" WHERE id=$1 FOR UPDATE',[id]);await db.query(claimJobSql);db.release(true);
  const next=await pool.connect();try{await next.query('BEGIN');const row=(await next.query('SELECT status,attempts FROM "DurableJob" WHERE id=$1 FOR UPDATE',[id])).rows[0];assert.equal(row.status,'READY');assert.equal(row.attempts,0);await next.query('ROLLBACK');}finally{next.release();}
 }finally{await pool.query('DELETE FROM "DurableJob" WHERE id=$1',[id]);await pool.end();}
});
