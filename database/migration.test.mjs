import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
// Dedicated disposable PostgreSQL database required; never point this at user data.
const url=process.env.TEST_DATABASE_URL;
test('migration and RLS deny missing and foreign tenant context',{skip:!url},async()=>{
 const {Pool}=await import('pg');const pool=new Pool({connectionString:url});const db=await pool.connect();
 try {
  await db.query(readFileSync('database/prisma/migrations/202612200001_local_foundation/migration.sql','utf8'));
  await db.query('BEGIN');
  await db.query(`INSERT INTO "User" (id,email) VALUES ('00000000-0000-4000-8000-000000000001','a@example.invalid'),('00000000-0000-4000-8000-000000000002','b@example.invalid')`);
  await db.query('SET LOCAL ROLE memento_tenant');
  assert.equal((await db.query('SELECT id FROM "User"')).rows.length,0);
  await db.query("SELECT set_config('memento.user_id','00000000-0000-4000-8000-000000000001',true)");
  assert.equal((await db.query('SELECT id FROM "User"')).rows.length,1);
  assert.equal((await db.query('UPDATE "User" SET email=\'stolen@example.invalid\' WHERE id=\'00000000-0000-4000-8000-000000000002\'')).rowCount,0);
  await db.query('SAVEPOINT tenant_denial');
  await assert.rejects(db.query(`INSERT INTO "MediaItem" ("userId","displayNameCiphertext","mediaType","contentIdentity") VALUES ('00000000-0000-4000-8000-000000000002','ciphertext','IMAGE','foreign')`),{code:'42501'});
  await db.query('ROLLBACK TO SAVEPOINT tenant_denial');
  assert.equal((await db.query('SELECT id FROM "AuthRequest"').catch(error=>({denied:error.code}))).denied,'42501');
  await db.query('ROLLBACK TO SAVEPOINT tenant_denial');
  await db.query('ROLLBACK');
  const migrations='database/prisma/migrations';
  for (const entry of readdirSync(migrations,{withFileTypes:true}).sort((a,b)=>a.name.localeCompare(b.name))) {
   if(entry.isDirectory()&&entry.name!=='202612200001_local_foundation') {
    await db.query(readFileSync(`${migrations}/${entry.name}/migration.sql`,'utf8'));
   }
  }
 }finally{db.release();await pool.end();}
});
