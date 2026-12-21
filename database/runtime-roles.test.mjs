import test from 'node:test';
import assert from 'node:assert/strict';

const url = process.env.TEST_DATABASE_URL;

test('runtime roles preserve RLS and deny access across service boundaries', { skip: !url }, async () => {
  const { Pool } = await import('pg');
  const pool = new Pool({ connectionString: url });
  const db = await pool.connect();
  try {
    const roles = (await db.query(`SELECT rolname, rolsuper, rolbypassrls, rolcreaterole, rolcreatedb
      FROM pg_roles WHERE rolname IN ('memento_tenant','memento_auth','memento_worker')`)).rows;
    assert.equal(roles.length, 3);
    for (const role of roles) {
      assert.equal(role.rolsuper || role.rolbypassrls || role.rolcreaterole || role.rolcreatedb, false, role.rolname);
    }
    const tables = (await db.query(`SELECT c.relname, c.relrowsecurity, c.relforcerowsecurity
      FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
      WHERE n.nspname='public' AND c.relkind='r' AND c.relname <> '_prisma_migrations'`)).rows;
    assert.ok(tables.length > 20);
    for (const table of tables) {
      assert.equal(table.relrowsecurity && table.relforcerowsecurity, true, table.relname);
    }
    await db.query('BEGIN');
    for (const [role, allowed, denied] of [
      ['memento_auth', 'AuthSession', 'DurableJob'],
      ['memento_worker', 'DurableJob', 'AuthSession'],
      ['memento_tenant', 'MediaItem', 'AuthCredential'],
    ]) {
      await db.query(`SET LOCAL ROLE ${role}`);
      await db.query(`SELECT 1 FROM "${allowed}" LIMIT 1`);
      await db.query('SAVEPOINT boundary_denial');
      await assert.rejects(db.query(`SELECT 1 FROM "${denied}" LIMIT 1`), { code: '42501' });
      await db.query('ROLLBACK TO SAVEPOINT boundary_denial');
      await db.query('RESET ROLE');
    }
    await db.query('ROLLBACK');
  } finally {
    await db.query('ROLLBACK');
    db.release();
    await pool.end();
  }
});
