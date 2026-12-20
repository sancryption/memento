import test from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
const url=process.env.TEST_DATABASE_URL;
test('concurrent refresh detects reuse and revokes the full family',{skip:!url},async()=>{
 const {Pool}=await import('pg');
 const {rotateRefresh}=await import('../dist/refresh.js');
 const {opaqueToken,tokenHash}=await import('../dist/tokens.js');
 const pool=new Pool({connectionString:url});
 const user=randomUUID(),family=randomUUID(),token=opaqueToken();
 try {
  await pool.query('INSERT INTO "User" (id,email) VALUES ($1,$2)',[user,`${user}@example.invalid`]);
  await pool.query('INSERT INTO "AuthSession" (id,"userId","refreshTokenHash","tokenFamilyId","expiresAt") VALUES ($1,$2,$3,$4,now()+interval \'1 day\')',[randomUUID(),user,tokenHash(token),family]);
  const rotate=async()=>{const db=await pool.connect();try{return await rotateRefresh(db,token);}finally{db.release();}};
  const results=await Promise.allSettled([rotate(),rotate()]);
  assert.equal(results.filter(r=>r.status==='fulfilled').length,1);
  assert.equal(results.filter(r=>r.status==='rejected').length,1);
  const active=await pool.query('SELECT id FROM "AuthSession" WHERE "tokenFamilyId"=$1 AND "revokedAt" IS NULL',[family]);
  assert.equal(active.rows.length,0);
 } finally {await pool.end();}
});
