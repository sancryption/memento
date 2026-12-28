import assert from 'node:assert/strict';
import { generateKeyPairSync, randomUUID } from 'node:crypto';
import { tmpdir } from 'node:os';
import test from 'node:test';
import { Pool } from 'pg';
import { AuthService } from '@memento/auth';
import { LocalSecretDelivery } from '@memento/auth/delivery';
import { issueAccessToken } from '@memento/auth/tokens';
import { LifecycleStore } from '@memento/scheduler';
import { buildApp } from '../../dist/app.js';
import { loadApiEnv } from '../../dist/config/env.js';

const url = process.env.TEST_LIFECYCLE_DATABASE_URL;

test('authenticated lifecycle routes enforce origin, tenant ownership, versions, and fail-closed cleanup', { skip: !url }, async () => {
  const admin = new Pool({ connectionString: url });
  const authPool = new Pool({ connectionString: url, options: '-c role=memento_auth' });
  const lifecyclePool = new Pool({ connectionString: url, options: '-c role=memento_lifecycle' });
  const { privateKey, publicKey } = generateKeyPairSync('ed25519');
  const auth = new AuthService(authPool, {
    privateKey, publicKeys: new Map([['test-key', publicKey]]), kid: 'test-key',
    issuer: 'local', audience: 'test', mailbox: new LocalSecretDelivery(tmpdir()),
  });
  const app = buildApp({
    env: loadApiEnv({ NODE_ENV: 'test', LOG_LEVEL: 'fatal' }),
    auth, lifecycle: new LifecycleStore(lifecyclePool),
  });
  const itemId = randomUUID();
  const idempotencyKey = randomUUID();
  const request = { expectedVersion: 1, preset: '1_HOUR', decisionTimezone: 'America/New_York' };
  async function createPrincipal() {
    const userId = randomUUID();
    const sessionId = randomUUID();
    await admin.query('INSERT INTO "User" (id,email,"emailVerifiedAt") VALUES ($1,$2,now())',
      [userId, `${userId}@example.invalid`]);
    await admin.query(`
      INSERT INTO "AuthSession" (id,"userId","refreshTokenHash","tokenFamilyId","expiresAt")
      VALUES ($1,$2,$3,$4,now()+interval '1 hour')
    `, [sessionId, userId, randomUUID(), randomUUID()]);
    return { userId, sessionId, token: issueAccessToken(privateKey, 'test-key', userId, sessionId, 'local', 'test') };
  }
  try {
    const owner = await createPrincipal();
    const foreign = await createPrincipal();
    await admin.query(`
      INSERT INTO "MediaItem" (id,"userId","displayNameCiphertext","mediaType","contentIdentity",state)
      VALUES ($1,$2,'fixture-ciphertext','IMAGE',$3,'AWAITING_DECISION')
    `, [itemId, owner.userId, randomUUID()]);
    const patch = (token, headers = {}, payload = request) => app.inject({
      method: 'PATCH', url: `/v1/media/${itemId}/expiration`,
      headers: { ...(token ? { authorization: `Bearer ${token}` } : {}), ...headers },
      payload,
    });
    assert.equal((await patch(undefined)).statusCode, 401);
    assert.equal((await patch(owner.token, { origin: 'http://invalid.example' })).statusCode, 403);
    assert.equal((await patch(owner.token)).statusCode, 400);
    assert.equal((await patch(foreign.token, { 'idempotency-key': idempotencyKey })).statusCode, 404);
    const result = await patch(owner.token, { 'idempotency-key': idempotencyKey });
    assert.equal(result.statusCode, 200, result.body);
    for (const url of ['/v1/media', '/v1/history','/v1/history?source=audit','/v1/calendar?from=2000-01-01&to=2100-01-01']) {
      const list = token => app.inject({method:'GET', url, headers:{authorization:'Bearer '+token}});
      assert.equal((await app.inject({method:'GET',url})).statusCode,401);
      const response = await list(owner.token);
      assert.equal(response.statusCode,200,response.body);
      const audit = url.endsWith('source=audit');
      assert.equal(response.json().data.items.length,audit ? 2 : 1);
      if (audit) {
        for (const principal of [owner,foreign]) {
          const rows = (await list(principal.token)).json().data.items;
          const expected = await admin.query('SELECT id FROM "AuditEvent" WHERE "userId"=$1 ORDER BY "createdAt" DESC,id DESC',[principal.userId]);
          assert.deepEqual(rows.map(row=>row.id), expected.rows.map(row=>row.id));
          assert.equal(rows.at(-1).event,'SESSION_CREATED');
        }
      }
      assert.doesNotMatch(response.body,/ciphertext|locator|payload|contentIdentity/i);
      if (!audit) assert.deepEqual((await list(foreign.token)).json().data.items,[]);
    }
    for (const column of ['"redactedPayload"','"actorId"','"userId"','"resourceId"']) {
      await assert.rejects(lifecyclePool.query('SELECT '+column+' FROM "AuditEvent" LIMIT 0'), {code:'42501'});
    }
    assert.equal(result.json().data.version, 2);
    assert.equal(result.json().data.state, 'ACTIVE');
    assert.deepEqual((await patch(owner.token, { 'idempotency-key': idempotencyKey })).json().data, result.json().data);
    assert.equal((await patch(owner.token, { 'idempotency-key': randomUUID() })).json().error.code, 'STALE_VERSION');
    assert.equal((await patch(owner.token, { 'idempotency-key': idempotencyKey },
      { ...request, preset: '3_HOURS' })).json().error.code, 'IDEMPOTENCY_CONFLICT');
    const read = (token) => app.inject({
      method: 'GET', url: `/v1/media/${itemId}`, headers: { authorization: `Bearer ${token}` },
    });
    assert.equal((await read(foreign.token)).statusCode, 404);
    const warning = (await read(owner.token)).json().data;
    assert.equal(warning.state, 'ACTIVE');
    assert.equal(warning.expirationStatus, 'EXPIRING_SOON');
    assert.equal(warning.expiresAt, result.json().data.expiresAt);
    await admin.query('UPDATE "User" SET timezone=\'Pacific/Honolulu\' WHERE id=$1', [owner.userId]);
    assert.deepEqual((await read(owner.token)).json().data, warning);
    await admin.query('UPDATE "MediaItem" SET "expiresAt"=now() WHERE id=$1', [itemId]);
    const due = (await read(owner.token)).json().data;
    assert.equal(due.expirationStatus, 'ELIGIBLE_FOR_CLEANUP');
    assert.equal(due.state, 'ACTIVE');
    assert.equal(due.version, warning.version);
    // The decision enqueued one due job and appended one event. Reads add neither.
    for (const [table, count] of [
      ['DurableJob', 1], ['LifecycleEvent', 1], ['CleanupBatch', 0], ['CleanupOperation', 0],
      ['DeviceCommand', 0], ['NotificationRecord', 0],
    ]) {
      assert.equal((await admin.query(`SELECT 1 FROM "${table}" WHERE "userId"=$1`, [owner.userId])).rowCount, count);
    }
    const reviews = await app.inject({
      method: 'GET', url: '/v1/cleanup-batches', headers: { authorization: `Bearer ${owner.token}` },
    });
    assert.equal(reviews.statusCode, 200);
    assert.deepEqual(reviews.json().data, { items: [], nextCursor: null });
    assert.equal((await app.inject({
      method: 'POST', url: `/v1/cleanup-batches/${randomUUID()}/confirm`,
      headers: { authorization: `Bearer ${owner.token}` }, payload: {},
    })).statusCode, 501);
    await admin.query('UPDATE "AuthSession" SET "revokedAt"=now() WHERE id=$1', [owner.sessionId]);
    assert.equal((await patch(owner.token, { 'idempotency-key': idempotencyKey })).statusCode, 401);
    assert.equal((await read(owner.token)).statusCode, 401);
  } finally {
    await app.close();
    await Promise.all([admin.end(), authPool.end(), lifecyclePool.end()]);
  }
});
