import assert from 'node:assert/strict';
import { generateKeyPairSync, randomBytes, randomUUID, sign } from 'node:crypto';
import { tmpdir } from 'node:os';
import test from 'node:test';
import { Pool } from 'pg';
import { AuthService } from '@memento/auth';
import { LocalSecretDelivery } from '@memento/auth/delivery';
import { issueAccessToken, tokenHash } from '@memento/auth/tokens';
import { freezeAndroid, CommandStore, DeviceStore, canonicalCommand, canonicalDeviceRequest, registrationProof } from '@memento/devices';
import { LifecycleStore } from '@memento/scheduler';
import { SyncCursor, SyncStore } from '@memento/sync';
import { buildApp } from '../../dist/app.js';
import { loadApiEnv } from '../../dist/config/env.js';

const url = process.env.TEST_LIFECYCLE_DATABASE_URL;

test('device identity and reconnect are transactional and tenant scoped', { skip: !url }, async (t) => {
  const admin = new Pool({ connectionString: url });
  const authPool = new Pool({ connectionString: url, options: '-c role=memento_auth' });
  const domain = new Pool({ connectionString: url, options: '-c role=memento_lifecycle' });
  const server = generateKeyPairSync('ed25519');
  const auth = new AuthService(authPool, {
    privateKey: server.privateKey, publicKeys: new Map([['test', server.publicKey]]), kid: 'test',
    issuer: 'test', audience: 'test', mailbox: new LocalSecretDelivery(tmpdir()),
  });
  const lifecycle = new LifecycleStore(domain);
  const cursorCodec = new SyncCursor(randomBytes(32));
  const devices = new DeviceStore(domain);
  const sync = new SyncStore(lifecycle, cursorCodec);
  const commands = new CommandStore('test', server.privateKey);
  const makeApp = () => buildApp({ auth, devices, sync, lifecycle, commands, env: loadApiEnv({ NODE_ENV: 'test', LOG_LEVEL: 'fatal' }) });
  let app = makeApp();
  t.after(async () => { await app.close(); await Promise.all([admin.end(), authPool.end(), domain.end()]); });

  async function session(userId = randomUUID()) {
    await admin.query(`INSERT INTO "User" (id,email,"emailVerifiedAt") VALUES ($1,$2,now()) ON CONFLICT (id) DO NOTHING`,
      [userId, `${userId}@example.invalid`]);
    const id = randomUUID();
    const refreshToken = randomBytes(32).toString('base64url');
    await admin.query(`INSERT INTO "AuthSession" (id,"userId","refreshTokenHash","tokenFamilyId","expiresAt","recentAuthAt")
      VALUES ($1,$2,$3,$4,now()+interval '1 hour',now())`, [id, userId, tokenHash(refreshToken), randomUUID()]);
    return { userId, id, refreshToken, token: issueAccessToken(server.privateKey, 'test', userId, id, 'test', 'test') };
  }
  function call(principal, method, target, body, key = randomUUID(), headers = {}) {
    return app.inject({ method, url: target, ...(body === undefined ? {} : { payload: body }),
      headers: { authorization: `Bearer ${principal.token}`, 'idempotency-key': key,
        ...(body === undefined ? {} : { 'content-type': 'application/json' }), ...headers } });
  }
  const owner = await session();
  const deviceSession = await session(owner.userId);
  const foreign = await session();
  const pair = generateKeyPairSync('ed25519');
  const keyId = 'native-1';
  const challengeInput = { step: 'challenge', keyId, publicKey: pair.publicKey.export({ format: 'jwk' }).x };
  const devicePath = '/v1/devices';
  const start = await call(deviceSession, 'POST', devicePath, challengeInput);
  assert.equal(start.statusCode, 200, start.body);
  const challenge = start.json().data;
  const completion = { step: 'complete', deviceId: challenge.deviceId, challengeId: challenge.challengeId,
    signature: sign(null, registrationProof(challenge), pair.privateKey).toString('base64url'),
    name: 'Phase 4 fixture', platform: 'WINDOWS', platformVersion: '11', appVersion: '1.0.0', capabilities: [] };
  const registrationKey = randomUUID();
  await t.test('challenge proof is bound to both session family and key, and registration replays', async () => {
    const wrongProof = { ...completion, signature: randomBytes(64).toString('base64url') };
    assert.equal((await call(deviceSession, 'POST', devicePath, wrongProof)).json().error.code, 'INVALID_REGISTRATION_CHALLENGE');
    assert.equal((await call(foreign, 'POST', devicePath, completion)).statusCode, 401);
    const registered = await call(deviceSession, 'POST', devicePath, completion, registrationKey);
    assert.equal(registered.statusCode, 201, registered.body);
    const replay = await call(deviceSession, 'POST', devicePath, completion, registrationKey);
    assert.deepEqual(replay.json().data, registered.json().data);
    const another = await call(owner, 'POST', devicePath, challengeInput);
    const otherChallenge = another.json().data;
    const repeatedKey = { ...completion, deviceId: otherChallenge.deviceId, challengeId: otherChallenge.challengeId,
      signature: sign(null, registrationProof(otherChallenge), pair.privateKey).toString('base64url') };
    assert.equal((await call(owner, 'POST', devicePath, repeatedKey)).json().error.code, 'KEY_IN_USE');
    assert.deepEqual((await call(foreign, 'GET', devicePath)).json().data, []);
    const listed = (await call(owner, 'GET', devicePath)).json().data[0];
    assert.deepEqual([listed.deviceId, listed.status, listed.availability, listed.capabilities],
      [challenge.deviceId, 'ACTIVE', 'STALE', []]);
  });

  const deviceId = challenge.deviceId;
  const pull = '/v1/sync/pull';
  const push = '/v1/sync/push';
  function signed(method, target, body, options = {}) {
    const raw = body === undefined ? undefined : JSON.stringify(body);
    const request = { method, target, body: Buffer.from(raw ?? ''), deviceId, keyId: options.keyId ?? keyId,
      timestamp: String(options.timestamp ?? Date.now()), nonce: options.nonce ?? randomBytes(32).toString('base64url') };
    return call(options.principal ?? deviceSession, method, target, options.sentBody ?? raw, options.key, {
      'x-memento-device-id': deviceId, 'x-memento-key-id': request.keyId, 'x-memento-nonce': request.nonce,
      'x-memento-timestamp': request.timestamp, 'x-memento-signature': options.signature ??
        sign(null, canonicalDeviceRequest(request), options.privateKey ?? pair.privateKey).toString('base64url'),
    });
  }

  const item = randomUUID();
  await admin.query(`INSERT INTO "MediaItem"(id,"userId","mediaType","displayNameCiphertext","contentIdentity",state)
    VALUES ($1,$2,'IMAGE','fixture-ciphertext',$3,'AWAITING_DECISION')`, [item, owner.userId, randomUUID()]);
  await admin.query(`INSERT INTO "MediaLocation"("userId","mediaItemId","deviceId","locatorCiphertext","locatorType","identityToken",availability)
    VALUES ($1,$2,$3,'fixture-ciphertext','WINDOWS_PATH','fixture-identity','AVAILABLE')`, [owner.userId, item, deviceId]);
  const event = { clientEventId: randomUUID(), idempotencyKey: randomUUID(), action: 'SCHEDULE', itemId: item,
    baseVersion: 1, clientTimezone: 'UTC', clientOccurredAt: new Date().toISOString(),
    decision: { expectedVersion: 1, preset: 'CUSTOM', expiresAt: new Date(Date.now() + 3_600_000).toISOString(), decisionTimezone: 'UTC' } };

  await t.test('signed requests reject wrong keys, signature and body changes, skew, nonce replay and foreign account', async () => {
    assert.equal((await signed('GET', pull, undefined, { keyId: 'wrong' })).json().error.code, 'DEVICE_KEY_MISMATCH');
    assert.equal((await signed('GET', pull, undefined, { signature: randomBytes(64).toString('base64url') })).json().error.code, 'INVALID_SIGNATURE');
    assert.equal((await signed('POST', push, { events: [event] }, { sentBody: ` ${JSON.stringify({ events: [event] })}` })).json().error.code, 'INVALID_SIGNATURE');
    for (const offset of [-301000, 301000]) {
      assert.equal((await signed('GET', pull, undefined, { timestamp: Date.now() + offset })).json().error.code, 'INVALID_DEVICE_TIMESTAMP');
    }
    assert.equal((await signed('GET', pull, undefined, { principal: foreign })).statusCode, 404);
    const nonce = randomBytes(32).toString('base64url');
    assert.equal((await signed('GET', pull, undefined, { nonce })).statusCode, 200);
    assert.equal((await signed('GET', pull, undefined, { nonce })).json().error.code, 'DEVICE_NONCE_REPLAY');
    assert.equal((await call(owner, 'GET', devicePath)).json().data[0].availability, 'ONLINE');
  });

  await t.test('offline retries and concurrent version conflicts converge after API restart', async () => {
    const original = (await signed('GET', pull)).json().data.nextCursor;
    const pushKey = randomUUID();
    const stale = { ...event, clientEventId: randomUUID(), idempotencyKey: randomUUID() };
    const committed = await signed('POST', push, { events: [event, stale] }, { key: pushKey });
    assert.equal(committed.statusCode, 200, committed.body);
    const expected = committed.json().data;
    assert.equal(expected.results[0].status, 'ACCEPTED');
    assert.equal(expected.results[1].errorCode, 'STALE_VERSION');
    await app.close();
    app = makeApp();
    const retry = await signed('POST', push, { events: [event, stale] }, { key: pushKey });
    assert.deepEqual(retry.json().data, expected);
    const duplicates = await Promise.all(Array.from({ length: 3 }, () => signed('POST', push, { events: [event] })));
    for (const duplicate of duplicates) assert.deepEqual(duplicate.json().data.results[0], expected.results[0]);
    const conflict = await signed('POST', push, { events: [{ ...event, clientTimezone: 'America/New_York' }] });
    assert.equal(conflict.json().data.results[0].errorCode, 'DUPLICATE_EVENT_CONFLICT');
    const page = await signed('GET', `${pull}?cursor=${original}&limit=1`);
    assert.equal(page.statusCode, 200, page.body);
    assert.equal(page.json().data.events[0].clientEventId, event.clientEventId);
    assert.equal(page.json().data.events[0].metadata.version, 2);
    assert.equal((await signed('GET', `${pull}?cursor=${page.json().data.nextCursor}`)).json().data.events.length, 0);
    for (const cursor of ['invalid', cursorCodec.issue(owner.userId, deviceId, '0', 0),
      cursorCodec.issue(foreign.userId, deviceId, '0', Date.now())]) {
      const invalid = (await signed('GET', `${pull}?cursor=${cursor}`)).json();
      assert.equal(invalid.error.code, 'SYNC_CURSOR_INVALID');
      assert.equal(invalid.error.recovery, 'RESTART_FROM_ORIGIN');
    }
  });

  await t.test('competing offline decisions at one version commit once and tenant RLS blocks foreign events', async () => {
    const competingItem = randomUUID();
    await admin.query(`INSERT INTO "MediaItem"(id,"userId","mediaType","displayNameCiphertext","contentIdentity",state)
      VALUES ($1,$2,'IMAGE','fixture-ciphertext',$3,'AWAITING_DECISION')`, [competingItem, owner.userId, randomUUID()]);
    await admin.query(`INSERT INTO "MediaLocation"("userId","mediaItemId","deviceId","locatorCiphertext","locatorType","identityToken")
      VALUES ($1,$2,$3,'fixture-ciphertext','WINDOWS_PATH',$4)`, [owner.userId, competingItem, deviceId, randomUUID()]);
    const outcomes = await Promise.all(Array.from({ length: 2 }, () =>
      signed('POST', push, { events: [{ ...event, itemId: competingItem, clientEventId: randomUUID(), idempotencyKey: randomUUID() }] })));
    assert.deepEqual(outcomes.map((response) => response.json().data.results[0].status).sort(), ['ACCEPTED', 'REJECTED']);
    assert.equal(outcomes.find((response) => response.json().data.results[0].status === 'REJECTED').json().data.results[0].errorCode,
      'STALE_VERSION');
    await devices.transaction(foreign.userId, async (db) => {
      for (const table of ['Device', 'SyncEvent', 'DeviceNonce', 'DeviceRegistrationChallenge', 'DeviceRequestReceipt']) {
        assert.equal((await db.query(`SELECT "userId" FROM "${table}" WHERE "userId"=$1`, [owner.userId])).rowCount, 0, table);
      }
      await db.query('SAVEPOINT denied');
      await assert.rejects(db.query(`INSERT INTO "DeviceRequestReceipt" ("userId",scope,"idempotencyKey","requestHash",result,"expiresAt")
        VALUES ($1,'foreign','foreign','foreign','{}',clock_timestamp())`, [owner.userId]), { code: '42501' });
      await db.query('ROLLBACK TO SAVEPOINT denied');
    });
  });

  await t.test('Windows observations create local-only metadata and retry with independent location versions', async () => {
    const itemId = randomUUID();
    const observedAt = new Date().toISOString();
    const initial = { clientEventId: randomUUID(), idempotencyKey: randomUUID(), itemId, baseVersion: 0,
      clientOccurredAt: observedAt,
      observation: { mediaType: 'IMAGE', byteSize: '1234', createdAt: observedAt, modifiedAt: observedAt, availability: 'AVAILABLE' } };
    const request = { observations: [initial] };
    const feed = `${pull}?includeObservations=true`;
    const origin = (await signed('GET', feed)).json().data.nextCursor;
    const key = randomUUID();
    const committed = await signed('POST', push, request, { key });
    assert.equal(committed.statusCode, 200, committed.body);
    const receipt = committed.json().data.results[0];
    assert.equal(receipt.status, 'ACCEPTED', committed.body);
    assert.deepEqual((await signed('POST', push, request, { key })).json().data.results[0], receipt);
    assert.deepEqual((await signed('POST', push, request)).json().data.results[0], receipt);

    const privateFields = { observations: [{ ...initial, observation: { ...initial.observation, filename: 'fixture.jpg' } }] };
    assert.equal((await signed('POST', push, privateFields)).statusCode, 400);
    assert.equal((await signed('POST', push, request, { principal: foreign })).statusCode, 404);
    await devices.transaction(foreign.userId, async (db) => {
      assert.equal((await db.query('SELECT id FROM "MediaItem" WHERE id=$1', [itemId])).rowCount, 0);
      assert.equal((await db.query('SELECT id FROM "MediaLocation" WHERE "mediaItemId"=$1', [itemId])).rowCount, 0);
    });

    const lifecycleEvent = { ...event, itemId, idempotencyKey: randomUUID(), clientEventId: randomUUID() };
    assert.equal((await signed('POST', push, { events: [lifecycleEvent] })).json().data.results[0].status, 'ACCEPTED');
    const missing = { ...initial, baseVersion: 1, clientEventId: randomUUID(), idempotencyKey: randomUUID(),
      observation: { ...initial.observation, availability: 'MISSING' } };
    assert.equal((await signed('POST', push, { observations: [missing] })).json().data.results[0].status, 'ACCEPTED');
    const stale = { ...missing, clientEventId: randomUUID(), idempotencyKey: randomUUID() };
    assert.equal((await signed('POST', push, { observations: [stale] })).json().data.results[0].errorCode, 'STALE_VERSION');

    const projection = (await admin.query(`SELECT m.state,m.version,m."localOnly",m."displayNameCiphertext",
      l."locatorCiphertext",l.availability,l.version AS "locationVersion"
      FROM "MediaItem" m JOIN "MediaLocation" l ON l."userId"=m."userId" AND l."mediaItemId"=m.id WHERE m.id=$1`, [itemId])).rows[0];
    assert.deepEqual(projection, { state: 'ACTIVE', version: 2, localOnly: true, displayNameCiphertext: null,
      locatorCiphertext: null, availability: 'MISSING', locationVersion: 2 });
    const first = (await signed('GET', `${feed}&cursor=${origin}&limit=1`)).json().data;
    assert.equal(first.hasMore, true);
    assert.equal(first.observations[0].itemId, itemId);
    assert.equal(first.observations[0].sequence, receipt.sequence);
    const next = (await signed('GET', `${feed}&cursor=${first.nextCursor}`)).json().data;
    assert.equal(next.events[0].clientEventId, lifecycleEvent.clientEventId);
    assert.equal(next.observations[0].observation.availability, 'MISSING');
    assert.equal((await signed('GET', `${pull}?cursor=${origin}`)).json().data.observations, undefined);
  });

  if (process.env.MEMENTO_INTEROP_EMULATOR === 'emulator-5580') {
    await t.test('Android Room signs, retries and acknowledges through the API', async () => {
      const { createServer } = await import('node:http');
      const { execFile } = await import('node:child_process');
      const { promisify } = await import('node:util');
      const adb = (...args) => promisify(execFile)('adb', ['-s', 'emulator-5580', ...args], { timeout: 90000 });
      const principal = await session();
      const run = randomUUID();
      const previous = process.env.AUTH_ISSUER;
      const serverOrigin = 'http://127.0.0.1:19583';
      const receipts = [];
      const seed = async (androidDeviceId) => {
        const owner = principal;
        const batchId = randomUUID();
        const expiredItemId = randomUUID();
        await admin.query(`INSERT INTO "CleanupBatch" (id,"userId","deviceId","reviewDate","totalCount")
          VALUES ($1,$2,$3,current_date,1)`, [batchId, owner.userId, androidDeviceId]);
        await admin.query(`INSERT INTO "MediaItem" (id,"userId","mediaType","contentIdentity",state,version,"expiresAt")
          VALUES ($1,$2,'IMAGE','observation:' || $1::uuid::text,'AWAITING_USER_REVIEW',3,clock_timestamp()-interval '1 minute')`,
        [expiredItemId, owner.userId]);
        await admin.query(`INSERT INTO "MediaLocation" ("userId","mediaItemId","deviceId","locatorType","identityToken",availability,version)
          VALUES ($1,$2,$3,'OBSERVATION_ID',$2::uuid::text,'AVAILABLE',1)`, [owner.userId, expiredItemId, androidDeviceId]);
        await admin.query(`INSERT INTO "CleanupItem" ("userId","batchId","mediaItemId","expectedVersion")
          VALUES ($1,$2,$3,3)`, [owner.userId, batchId, expiredItemId]);
        const review = { serverOrigin, reviewId: randomUUID(), referenceId: batchId, itemId: expiredItemId,
          operation: 'TRASH', expectedVersion: 3, expectedObservationVersion: 1 };
        await devices.transaction(owner.userId,
          (db) => freezeAndroid(db, owner.userId, androidDeviceId, randomUUID(), review));
        return review;
      };
      const bridge = createServer(async (req, res) => {
        try {
          if (req.url === `/${run}/session`) {
            const { exp } = JSON.parse(Buffer.from(principal.token.split('.')[1], 'base64url'));
            res.end(JSON.stringify({ token: principal.token, userId: principal.userId,
              refreshToken: principal.refreshToken, expiresAt: new Date(exp * 1000).toISOString() }));
            return;
          }
          if (req.url.startsWith(`/${run}/`)) {
            res.end(JSON.stringify(await seed(req.url.split('/').at(-1))));
            return;
          }
          const chunks = [];
          for await (const chunk of req) chunks.push(chunk);
          const payload = chunks.length ? Buffer.concat(chunks) : undefined;
          const response = await app.inject({ method: req.method, url: req.url, headers: req.headers, payload });
          if (req.url === '/v1/android/cleanup/receipt' && response.statusCode === 202) {
            receipts.push({ body: JSON.parse(payload), nonce: req.headers['x-memento-nonce'] });
            if (receipts.length === 1) return res.destroy();
          }
          res.writeHead(response.statusCode, { 'content-type': 'application/json' });
          res.end(response.body);
        } catch { res.writeHead(500).end(); }
      });
      await new Promise((resolve, reject) => bridge.once('error', reject).listen(19583, '127.0.0.1', resolve));
      try {
        process.env.AUTH_ISSUER = serverOrigin;
        await adb('reverse', '--no-rebind', 'tcp:19583', 'tcp:19583');
        try {
          const { stdout } = await adb('shell', 'am', 'instrument', '-w', '-e', 'interop', run, '-e', 'class',
            'com.memento.data.ReceiptInteropTest', 'com.memento.data.test/androidx.test.runner.AndroidJUnitRunner');
          assert.match(stdout, /OK \(1 test\)/, stdout);
        } finally {
          await adb('reverse', '--remove', 'tcp:19583');
        }
        assert.equal(receipts.length, 2);
        assert.deepEqual(receipts[0].body, receipts[1].body);
        assert.notEqual(receipts[0].nonce, receipts[1].nonce);
        assert.deepEqual(Object.keys(receipts[0].body).sort(),
          ['expectedVersion', 'itemId', 'operation', 'operationId', 'outcome', 'receiptId', 'serverOrigin']);
        const { operationId, receiptId } = receipts[0].body;
        const result = await admin.query(`SELECT o.status, o."failureCode", r.result
          FROM "CleanupOperation" o JOIN "DeviceRequestReceipt" r
            ON r."userId"=o."userId" AND r.scope='android-receipt:' || o."deviceId"::text
          WHERE o."userId"=$1 AND o.id=$2 AND r."idempotencyKey"=$3`,
        [principal.userId, operationId, receiptId]);
        assert.deepEqual(result.rows, [{ status: 'FAILED', failureCode: 'UNAVAILABLE',
          result: { operationId, receiptId } }]);
        assert.equal((await admin.query('SELECT 1 FROM "DeviceCommand" WHERE "userId"=$1',
          [principal.userId])).rowCount, 0);
      } finally {
        bridge.close();
        if (previous === undefined) delete process.env.AUTH_ISSUER;
        else process.env.AUTH_ISSUER = previous;
      }
    });
  }

  await t.test('Android observations enforce auth, signatures, tenant isolation, idempotency, lifecycle sync and cleanup safety gates', async () => {
    const androidPair = generateKeyPairSync('ed25519');
    const androidKeyId = 'android-1';
    const androidSession = await session(owner.userId);
    const androidStart = await call(androidSession, 'POST', devicePath, {
      step: 'challenge', keyId: androidKeyId, publicKey: androidPair.publicKey.export({ format: 'jwk' }).x,
    });
    assert.equal(androidStart.statusCode, 200, androidStart.body);
    const androidChallenge = androidStart.json().data;
    const androidDeviceId = androidChallenge.deviceId;
    const androidReg = await call(androidSession, 'POST', devicePath, {
      step: 'complete', deviceId: androidDeviceId, challengeId: androidChallenge.challengeId,
      signature: sign(null, registrationProof(androidChallenge), androidPair.privateKey).toString('base64url'),
      name: 'Android Phase 7 fixture', platform: 'ANDROID', platformVersion: 'API 35', appVersion: '0.7.0',
      capabilities: ['detection'],
    });
    assert.equal(androidReg.statusCode, 201, androidReg.body);

    function signedAndroid(method, target, body, options = {}) {
      const raw = body === undefined ? undefined : JSON.stringify(body);
      const request = {
        method, target, body: Buffer.from(raw ?? ''), deviceId: options.deviceId ?? androidDeviceId,
        keyId: options.keyId ?? androidKeyId, timestamp: String(options.timestamp ?? Date.now()),
        nonce: options.nonce ?? randomBytes(32).toString('base64url'),
      };
      return call(options.principal ?? androidSession, method, target, options.sentBody ?? raw, options.key, {
        'x-memento-device-id': request.deviceId, 'x-memento-key-id': request.keyId, 'x-memento-nonce': request.nonce,
        'x-memento-timestamp': request.timestamp,
        'x-memento-signature': options.signature ??
          sign(null, canonicalDeviceRequest(request), options.privateKey ?? androidPair.privateKey).toString('base64url'),
      });
    }

    const itemId = randomUUID();
    const observedAt = new Date().toISOString();
    const initial = {
      clientEventId: randomUUID(), idempotencyKey: randomUUID(), itemId, baseVersion: 0,
      clientOccurredAt: observedAt,
      observation: { mediaType: 'IMAGE', byteSize: '4096', createdAt: observedAt, modifiedAt: observedAt, availability: 'AVAILABLE' },
    };
    const pushReq = { observations: [initial] };
    const feed = `${pull}?includeObservations=true`;
    const origin = (await signedAndroid('GET', feed)).json().data.nextCursor;

    // Unauthorized/invalid signatures and cross-tenant requests must fail.
    assert.equal((await call(androidSession, 'POST', push, pushReq)).statusCode, 401);
    assert.equal((await signedAndroid('POST', push, pushReq, { signature: randomBytes(64).toString('base64url') })).json().error.code, 'INVALID_SIGNATURE');
    assert.equal((await signedAndroid('POST', push, pushReq, { keyId: 'wrong-key' })).json().error.code, 'DEVICE_KEY_MISMATCH');
    assert.equal((await signedAndroid('POST', push, pushReq, { principal: foreign })).statusCode, 404);
    assert.equal((await signedAndroid('POST', push, { observations: [{ ...initial, observation: { ...initial.observation, displayName: 'secret.jpg' } }] })).statusCode, 400);

    // Valid Android observation ingestion succeeds and is idempotent.
    const pushKey = randomUUID();
    const committed = await signedAndroid('POST', push, pushReq, { key: pushKey });
    assert.equal(committed.statusCode, 200, committed.body);
    const receipt = committed.json().data.results[0];
    assert.equal(receipt.status, 'ACCEPTED', committed.body);
    assert.deepEqual((await signedAndroid('POST', push, pushReq, { key: pushKey })).json().data.results[0], receipt);
    assert.deepEqual((await signedAndroid('POST', push, pushReq)).json().data.results[0], receipt);
    const dupConflict = await signedAndroid('POST', push, { observations: [{ ...initial, observation: { ...initial.observation, byteSize: '8192' } }] });
    assert.equal(dupConflict.json().data.results[0].errorCode, 'DUPLICATE_EVENT_CONFLICT');

    // Cross-tenant RLS prevents foreign account from seeing Android item/location.
    await devices.transaction(foreign.userId, async (db) => {
      assert.equal((await db.query('SELECT id FROM "MediaItem" WHERE id=$1', [itemId])).rowCount, 0);
      assert.equal((await db.query('SELECT id FROM "MediaLocation" WHERE "mediaItemId"=$1', [itemId])).rowCount, 0);
    });

    // Observation update + stale rejection + lifecycle SCHEDULE + KEEP_FOREVER.
    const scheduleEvent = {
      clientEventId: randomUUID(), idempotencyKey: randomUUID(), itemId, baseVersion: 1,
      action: 'SCHEDULE', clientOccurredAt: observedAt, clientTimezone: 'UTC',
      decision: { expectedVersion: 1, preset: 'CUSTOM', expiresAt: new Date(Date.now() + 7_200_000).toISOString(), decisionTimezone: 'UTC' },
    };
    assert.equal((await signedAndroid('POST', push, { events: [scheduleEvent] })).json().data.results[0].status, 'ACCEPTED');
    const keepEvent = {
      clientEventId: randomUUID(), idempotencyKey: randomUUID(), itemId, baseVersion: 2,
      action: 'KEEP_FOREVER', clientOccurredAt: observedAt, clientTimezone: 'UTC',
    };
    assert.equal((await signedAndroid('POST', push, { events: [keepEvent] })).json().data.results[0].status, 'ACCEPTED');
    const missingObs = {
      ...initial, baseVersion: 1, clientEventId: randomUUID(), idempotencyKey: randomUUID(),
      observation: { ...initial.observation, availability: 'MISSING' },
    };
    assert.equal((await signedAndroid('POST', push, { observations: [missingObs] })).json().data.results[0].status, 'ACCEPTED');
    const staleObs = { ...missingObs, clientEventId: randomUUID(), idempotencyKey: randomUUID() };
    assert.equal((await signedAndroid('POST', push, { observations: [staleObs] })).json().data.results[0].errorCode, 'STALE_VERSION');

    const stored = (await admin.query(`SELECT m.state,m.version,m."localOnly",m."keepForever",m."displayNameCiphertext",
      l."locatorCiphertext",l.availability,l.version AS "locationVersion"
      FROM "MediaItem" m JOIN "MediaLocation" l ON l."userId"=m."userId" AND l."mediaItemId"=m.id WHERE m.id=$1`, [itemId])).rows[0];
    assert.deepEqual(stored, {
      state: 'KEPT_FOREVER', version: 3, localOnly: true, keepForever: true,
      displayNameCiphertext: null, locatorCiphertext: null, availability: 'MISSING', locationVersion: 2,
    });

    const pulled = (await signedAndroid('GET', `${feed}&cursor=${origin}`)).json().data;
    assert.ok(pulled.observations.some((o) => o.itemId === itemId && o.version === 1));
    assert.ok(pulled.observations.some((o) => o.itemId === itemId && o.version === 2));
    assert.ok(pulled.events.some((e) => e.clientEventId === scheduleEvent.clientEventId));
    assert.ok(pulled.events.some((e) => e.clientEventId === keepEvent.clientEventId));

    // Cleanup safety gate: Android device cannot confirm cleanup even if capability is forged.
    const batchId = randomUUID();
    const expiredItemId = randomUUID();
    await admin.query(`INSERT INTO "CleanupBatch" (id,"userId","deviceId","reviewDate","totalCount")
      VALUES ($1,$2,$3,current_date,1)`, [batchId, owner.userId, androidDeviceId]);
    await admin.query(`INSERT INTO "MediaItem" (id,"userId","mediaType","contentIdentity",state,version,"expiresAt")
      VALUES ($1,$2,'IMAGE','observation:' || $1::uuid::text,'AWAITING_USER_REVIEW',3,clock_timestamp()-interval '1 minute')`,
    [expiredItemId, owner.userId]);
    await admin.query(`INSERT INTO "MediaLocation" ("userId","mediaItemId","deviceId","locatorType","identityToken",availability,version)
      VALUES ($1,$2,$3,'OBSERVATION_ID',$2::uuid::text,'AVAILABLE',1)`, [owner.userId, expiredItemId, androidDeviceId]);
    await admin.query(`INSERT INTO "CleanupItem" ("userId","batchId","mediaItemId","expectedVersion")
      VALUES ($1,$2,$3,3)`, [owner.userId, batchId, expiredItemId]);
    await admin.query(`UPDATE "Device" SET capabilities='["detection","WINDOWS_CLEANUP_V1"]' WHERE id=$1`, [androidDeviceId]);
    const confirmAttempt = await signedAndroid('POST', `/v1/cleanup-batches/${batchId}/confirm`, {
      selectedItems: [{ itemId: expiredItemId, expectedVersion: 3, expectedObservationVersion: 1 }],
      confirmationText: 'MOVE_TO_RECOVERABLE_TRASH',
    });
    assert.equal(confirmAttempt.json().error.code, 'CLEANUP_UNSUPPORTED');
    await admin.query(`UPDATE "Device" SET capabilities='["detection"]' WHERE id=$1`, [androidDeviceId]);

    const serverOrigin = 'https://android-test.invalid';
    const review = { serverOrigin, reviewId: randomUUID(), referenceId: batchId, itemId: expiredItemId,
      operation: 'TRASH', expectedVersion: 3, expectedObservationVersion: 1 };
    const confirmPath = '/v1/android/cleanup/confirm';
    const savedIssuer = process.env.AUTH_ISSUER;
    process.env.AUTH_ISSUER = serverOrigin;
    try {
      const unsupported = { ...review, reviewId: randomUUID() };
      assert.equal((await signedAndroid('POST', confirmPath, unsupported, { key: unsupported.reviewId })).json().error.code,
        'CLEANUP_UNSUPPORTED');
      assert.equal((await signedAndroid('POST', confirmPath, { ...review, serverOrigin: 'https://other.invalid' },
        { key: review.reviewId })).statusCode, 403);
      const freeze = (input, account = owner.userId, phone = androidDeviceId) => devices.transaction(account,
        (db) => freezeAndroid(db, account, phone, randomUUID(), input));
      await assert.rejects(freeze(review, foreign.userId));
      await assert.rejects(freeze(review, owner.userId, deviceId));
      await assert.rejects(freeze({ ...review, expectedVersion: 2 }));
      await assert.rejects(freeze({ ...review, expectedObservationVersion: 2 }));
      await assert.rejects(freeze({ ...review, operation: 'RESTORE' }));
      await admin.query('UPDATE "MediaItem" SET protected=true WHERE id=$1', [expiredItemId]);
      await assert.rejects(freeze(review), { code: 'STALE_VERSION' });
      await admin.query('UPDATE "MediaItem" SET protected=false WHERE id=$1', [expiredItemId]);
      const lookup = (body = review) => signedAndroid('POST', '/v1/android/cleanup/status', body, { key: body.reviewId });
      assert.equal((await lookup(unsupported)).json().data.status, 'REJECTED');
      assert.equal((await lookup()).json().data.status, 'UNKNOWN');
      const frozen = await freeze(review);
      const replay = await signedAndroid('POST', confirmPath, review, { key: review.reviewId });
      assert.deepEqual(replay.json().data, frozen);
      assert.equal((await signedAndroid('POST', '/v1/android/cleanup/status', review,
        { principal: foreign, key: review.reviewId })).statusCode, 404);
      assert.deepEqual((await lookup()).json().data, { ...frozen, status: 'ACCEPTED' });
      assert.equal((await lookup({ ...review, referenceId: randomUUID() })).statusCode, 409);
      assert.equal((await lookup()).json().data.operationId, frozen.operationId);
      assert.deepEqual(await freeze(review), frozen);
      await admin.query(`UPDATE "DeviceRequestReceipt" SET result=jsonb_set(result,'{expiresAt}',to_jsonb(now()-interval '1 minute'))
        WHERE "userId"=$1 AND "idempotencyKey"=$2`, [owner.userId, review.reviewId]);
      assert.equal((await lookup()).json().data.status, 'EXPIRED');
      assert.equal(frozen.expectedVersion, 4);
      await assert.rejects(freeze({ ...review, reviewId: randomUUID() }));
      assert.equal((await admin.query('SELECT state FROM "MediaItem" WHERE id=$1', [expiredItemId])).rows[0].state,
        'USER_CONFIRMED');
      assert.equal((await admin.query('SELECT 1 FROM "DeviceCommand" WHERE "deviceId"=$1', [androidDeviceId])).rowCount, 0);
      const receipt = { serverOrigin, operationId: frozen.operationId, receiptId: randomUUID(), itemId: expiredItemId,
        operation: 'TRASH', expectedVersion: 4, outcome: 'UNCERTAIN' };
      const send = (input) => signedAndroid('POST', '/v1/android/cleanup/receipt', input, { key: input.receiptId });
      assert.equal((await signedAndroid('POST', '/v1/android/cleanup/receipt', receipt,
        { key: receipt.receiptId, signature: randomBytes(64).toString('base64url') })).json().error.code, 'INVALID_SIGNATURE');
      assert.equal((await send({ ...receipt, outcome: 'SUCCEEDED' })).statusCode, 400);
      assert.equal((await send({ ...receipt, expectedVersion: 3 })).statusCode, 409);
      assert.equal((await send({ ...receipt, uri: 'content://synthetic' })).statusCode, 400);
      assert.equal((await send(receipt)).statusCode, 202);
      assert.equal((await lookup()).json().data.status, 'UNCERTAIN');
      assert.equal((await send(receipt)).json().data.receiptId, receipt.receiptId);
      assert.equal((await send({ ...receipt, outcome: 'CANCELLED' })).statusCode, 409);
      assert.equal((await admin.query('SELECT "failureCode" FROM "CleanupOperation" WHERE id=$1',
        [frozen.operationId])).rows[0].failureCode, 'UNCERTAIN');
      // Synthetic metadata only. An existing trash receipt is a prerequisite for a new restore freeze.
      const source = randomUUID();
      const trashed = randomUUID();
      await admin.query(`INSERT INTO "MediaItem" (id,"userId","mediaType","contentIdentity",state,version)
        VALUES ($1,$2,'IMAGE','observation:' || $1::uuid::text,'TRASHED',6)`, [trashed, owner.userId]);
      await admin.query(`INSERT INTO "MediaLocation"
        ("userId","mediaItemId","deviceId","locatorType","identityToken",availability,version)
        VALUES ($1,$2,$3,'OBSERVATION_ID',$2::uuid::text,'AVAILABLE',1)`, [owner.userId, trashed, androidDeviceId]);
      await admin.query(`INSERT INTO "CleanupOperation"
        (id,"userId","mediaItemId","deviceId",type,status,"idempotencyKey","expectedVersion")
        VALUES ($1,$2,$3,$4,'TRASH','SUCCEEDED',$1::uuid::text,4)`, [source, owner.userId, trashed, androidDeviceId]);
      const restore = { ...review, reviewId: randomUUID(), operation: 'RESTORE', itemId: trashed,
        expectedVersion: 6, referenceId: source };
      await assert.rejects(freeze(restore), { code: 'STALE_VERSION' });
      await admin.query(`INSERT INTO "TrashItem" ("userId","deviceId","operationId","trashedAt","restoreAvailable")
        VALUES ($1,$2,$3,clock_timestamp(),true)`, [owner.userId, androidDeviceId, source]);
      const restoring = await freeze(restore);
      assert.equal(restoring.expectedVersion, 6);
      assert.deepEqual(await freeze(restore), restoring);
      await assert.rejects(freeze({ ...restore, reviewId: randomUUID() }), { code: 'STALE_VERSION' });
      assert.equal((await send({ ...receipt, receiptId: randomUUID(), operationId: restoring.operationId,
        itemId: trashed, operation: 'RESTORE', expectedVersion: 6, outcome: 'UNAVAILABLE' })).statusCode, 202);
      assert.equal((await lookup(restore)).json().data.status, 'CLOSED');
      assert.equal((await admin.query('SELECT state FROM "MediaItem" WHERE id=$1', [trashed])).rows[0].state,
        'TRASHED');
      assert.equal((await admin.query('SELECT 1 FROM "DeviceCommand" WHERE "deviceId"=$1', [androidDeviceId])).rowCount, 0);
    } finally {
      if (savedIssuer === undefined) delete process.env.AUTH_ISSUER;
      else process.env.AUTH_ISSUER = savedIssuer;
    }

    // Revoked Android device must reject further observation pushes.
    assert.equal((await call(owner, 'POST', `/v1/devices/${androidDeviceId}/revoke`, { reason: 'REMOVED' })).statusCode, 200);
    assert.equal((await signedAndroid('POST', confirmPath, review, { principal: owner, key: review.reviewId }))
      .json().error.code, 'DEVICE_REVOKED');
    assert.equal((await signedAndroid('POST', '/v1/android/cleanup/status', review,
      { principal: owner, key: review.reviewId })).json().error.code, 'DEVICE_REVOKED');
    const revokedReceipt = { serverOrigin, operationId: randomUUID(), receiptId: randomUUID(),
      itemId: expiredItemId, operation: 'TRASH', expectedVersion: 4, outcome: 'UNCERTAIN' };
    assert.equal((await signedAndroid('POST', '/v1/android/cleanup/receipt', revokedReceipt,
      { principal: owner, key: revokedReceipt.receiptId })).json().error.code, 'DEVICE_REVOKED');
    const revokedPush = await signedAndroid('POST', push, {
      observations: [{ ...initial, itemId: randomUUID(), clientEventId: randomUUID(), idempotencyKey: randomUUID() }],
    }, { principal: owner });
    assert.equal(revokedPush.json().error.code, 'DEVICE_REVOKED');
  });

  await t.test('command delivery, expiry, cancellation and concurrent acknowledgement preserve pending and terminal results', async () => {
    const path = `/v1/devices/${deviceId}/commands`;
    assert.equal((await call(owner, 'POST', path, {})).json().error.code, 'COMMAND_CONFIRMATION_UNAVAILABLE');
    async function fixture(offset = 60_000, status = 'CREATED') {
      const intent = { commandId: randomUUID(), deviceId, confirmationId: randomUUID(), itemId: item,
        expectedVersion: 2, type: 'TRASH', expiresAt: new Date(Date.now() + offset).toISOString(), keyId: 'test' };
      await admin.query(`INSERT INTO "DeviceCommand" (id,"userId","deviceId",type,"payloadCiphertext",signature,status,
        "expiresAt","idempotencyKey",envelope) VALUES ($1,$2,$3,$4,'',$5,$6,$7,$1::uuid::text,$8)`,
      [intent.commandId, owner.userId, deviceId, intent.type, sign(null, canonicalCommand(intent), server.privateKey).toString('base64url'),
        status, intent.expiresAt, JSON.stringify(intent)]);
      return intent;
    }
    const cancellable = await fixture();
    const cancelPath = `${path}/${cancellable.commandId}/cancel`;
    assert.equal((await call(foreign, 'POST', cancelPath, {})).statusCode, 404);
    assert.equal((await call(owner, 'POST', cancelPath, {})).json().data.status, 'CANCELLED');
    const expired = await fixture(-1000, 'DELIVERED');
    const active = await fixture();
    const result = { commandId: active.commandId, deviceId, resultEventId: randomUUID(), clientOccurredAt: new Date().toISOString(),
      expectedVersion: 2, status: 'SUCCEEDED', receiptId: randomUUID() };
    const ack = `${path}/${active.commandId}/ack`;
    assert.equal((await signed('POST', ack, result)).json().error.code, 'STALE_COMMAND');
    assert.equal((await signed('POST', `${path}/${expired.commandId}/ack`, { ...result, commandId: expired.commandId })).json().error.code, 'STALE_COMMAND');
    const delivery = await signed('GET', path);
    assert.equal(delivery.statusCode, 200, delivery.body);
    assert.deepEqual(delivery.json().data.commands.map((value) => [value.commandId, value.status]), [[active.commandId, 'DELIVERED']]);
    assert.deepEqual((await signed('GET', path)).json().data, delivery.json().data);
    const worker = await admin.connect();
    try {
      await worker.query('SET ROLE memento_worker');
      await worker.query('SELECT memento_maintain_devices()');
      await worker.query('RESET ROLE');
    } finally { worker.release(); }
    const expiredRow = await admin.query('SELECT status FROM "DeviceCommand" WHERE id=$1', [expired.commandId]);
    assert.equal(expiredRow.rows[0].status, 'EXPIRED');
    assert.equal((await call(owner, 'POST', `${path}/${active.commandId}/cancel`, {})).json().error.code, 'COMMAND_NOT_CANCELLABLE');
    assert.equal((await signed('POST', ack, result, { signature: randomBytes(64).toString('base64url') })).json().error.code, 'INVALID_SIGNATURE');
    assert.equal((await signed('POST', ack, { ...result, expectedVersion: 1 })).json().error.code, 'STALE_COMMAND');
    const responses = await Promise.all(Array.from({ length: 4 }, () => signed('POST', ack, result)));
    for (const response of responses) {
      assert.equal(response.statusCode, 200, response.body);
      assert.deepEqual(response.json().data, result);
    }
    assert.equal((await signed('POST', ack, { ...result, receiptId: randomUUID() })).json().error.code, 'RESULT_EVENT_CONFLICT');
    const audited = await admin.query(`SELECT count(*)::int AS count FROM "AuditEvent" WHERE "userId"=$1 AND "resourceId"=$2
      AND action='COMMAND_SUCCEEDED'`, [owner.userId, active.commandId]);
    assert.equal(audited.rows[0].count, 1);
    assert.deepEqual((await signed('GET', path)).json().data.commands, []);
  });

  await t.test('Windows confirmation freezes only selected revisions and accepts a durable result after reconnect', async () => {
    const batchId = randomUUID();
    const first = randomUUID();
    const second = randomUUID();
    await admin.query(`INSERT INTO "CleanupBatch" (id,"userId","deviceId","reviewDate","totalCount")
      VALUES ($1,$2,$3,current_date,2)`, [batchId, owner.userId, deviceId]);
    for (const id of [first, second]) {
      await admin.query(`INSERT INTO "MediaItem" (id,"userId","mediaType","contentIdentity",state,version,"expiresAt")
        VALUES ($1,$2,'IMAGE','observation:' || $1::uuid::text,'AWAITING_USER_REVIEW',3,clock_timestamp()-interval '1 minute')`, [id, owner.userId]);
      await admin.query(`INSERT INTO "MediaLocation" ("userId","mediaItemId","deviceId","locatorType","identityToken",availability,version)
        VALUES ($1,$2,$3,'OBSERVATION_ID',$2::uuid::text,'AVAILABLE',5)`, [owner.userId, id, deviceId]);
      await admin.query(`INSERT INTO "CleanupItem" ("userId","batchId","mediaItemId","expectedVersion")
        VALUES ($1,$2,$3,3)`, [owner.userId, batchId, id]);
    }
    const path = `/v1/cleanup-batches/${batchId}`;
    const confirm = `${path}/confirm`;
    const commandPath = `/v1/devices/${deviceId}/commands`;
    const selection = { itemId: first, expectedVersion: 3, expectedObservationVersion: 5 };
    const input = { selectedItems: [selection], confirmationText: 'MOVE_TO_RECOVERABLE_TRASH' };
    const requestKey = randomUUID();
    assert.equal((await call(owner, 'POST', confirm, input)).statusCode, 401);
    assert.equal((await signed('POST', confirm, input)).json().error.code, 'CLEANUP_UNSUPPORTED');
    await admin.query(`UPDATE "Device" SET capabilities='["WINDOWS_CLEANUP_V1"]' WHERE id=$1`, [deviceId]);
    assert.equal((await signed('POST', confirm, input, { principal: foreign })).statusCode, 404);
    assert.equal((await signed('POST', confirm, { ...input, selectedItems: [selection, selection] })).statusCode, 400);
    assert.equal((await signed('POST', confirm, { ...input, confirmationText: 'PERMANENTLY_DELETE' })).statusCode, 400);
    const stale = { ...selection, itemId: second, expectedObservationVersion: 4 };
    const mixed = await signed('POST', confirm, { ...input, selectedItems: [selection, stale] });
    assert.equal(mixed.json().error.code, 'STALE_VERSION');
    assert.deepEqual((await signed('GET', commandPath)).json().data.commands, []);

    const confirmations = await Promise.all([1, 2].map(() => signed('POST', confirm, input, { key: requestKey })));
    for (const response of confirmations) assert.equal(response.statusCode, 202, response.body);
    const committed = confirmations[0].json().data;
    assert.deepEqual(confirmations[1].json().data, committed);
    assert.equal((await signed('POST', confirm, { ...input, selectedItems: [{ ...selection, itemId: second }] },
      { key: requestKey })).json().error.code, 'IDEMPOTENCY_CONFLICT');
    assert.equal((await signed('POST', confirm, input)).json().error.code, 'STALE_VERSION');
    const review = await call(owner, 'GET', path);
    assert.deepEqual(review.json().data.items.map(({ itemId, expectedObservationVersion }) => [itemId, expectedObservationVersion]),
      [[second, 5]]);
    assert.equal(review.json().data.totalCount, 1);
    const [operation] = committed.operations;
    const delivery = await signed('GET', commandPath);
    assert.equal(delivery.statusCode, 200, delivery.body);
    assert.equal(delivery.json().data.commands[0].expectedObservationVersion, 5);
    assert.equal((await admin.query('SELECT state FROM "MediaItem" WHERE id=$1', [first])).rows[0].state, 'USER_CONFIRMED');
    assert.equal((await admin.query('SELECT id FROM "TrashItem" WHERE "operationId"=$1', [operation.operationId])).rowCount, 0);

    const started = new Date().toISOString();
    const receipt = { commandId: operation.commandId, deviceId, expectedVersion: operation.expectedVersion,
      resultEventId: randomUUID(), status: 'SUCCEEDED', receiptId: randomUUID(), clientOccurredAt: started };
    const ack = `${commandPath}/${operation.commandId}/ack`;
    assert.equal((await signed('POST', ack, receipt)).json().error.code, 'INVALID_EXECUTION_WINDOW');
    // Simulate the expiry maintenance transition while the signed result is still in the device outbox.
    await admin.query(`UPDATE "DeviceCommand" SET status='EXPIRED' WHERE id=$1`, [operation.commandId]);
    await app.close();
    app = makeApp();
    const report = { ...receipt, executionStartedAt: started };
    const reportKey = randomUUID();
    const accepted = await signed('POST', ack, report, { key: reportKey });
    assert.equal(accepted.statusCode, 200, accepted.body);
    assert.deepEqual((await signed('POST', ack, report, { key: reportKey })).json().data, report);
    assert.equal((await admin.query('SELECT state FROM "MediaItem" WHERE id=$1', [first])).rows[0].state, 'TRASHED');
    assert.equal((await admin.query('SELECT id FROM "TrashItem" WHERE "operationId"=$1', [operation.operationId])).rowCount, 1);
    assert.equal((await admin.query('SELECT status FROM "CleanupBatch" WHERE id=$1', [batchId])).rows[0].status, 'OPEN');

    const lastConfirmation = await signed('POST', confirm, { ...input, selectedItems: [{ ...selection, itemId: second }] });
    assert.equal(lastConfirmation.statusCode, 202, lastConfirmation.body);
    const [last] = lastConfirmation.json().data.operations;
    assert.equal((await admin.query('SELECT status FROM "CleanupBatch" WHERE id=$1', [batchId])).rows[0].status, 'CONFIRMED');
    const lastDelivery = await signed('GET', commandPath);
    assert.equal(lastDelivery.json().data.commands[0].commandId, last.commandId);
    const lastResult = { commandId: last.commandId, deviceId, expectedVersion: last.expectedVersion,
      resultEventId: randomUUID(), status: 'FAILED', failureReason: 'LOCKED', clientOccurredAt: new Date().toISOString() };
    const failure = await signed('POST', `${commandPath}/${last.commandId}/ack`, lastResult);
    assert.equal(failure.statusCode, 200, failure.body);
    assert.equal((await admin.query('SELECT state FROM "MediaItem" WHERE id=$1', [second])).rows[0].state, 'FAILED');
    assert.equal((await admin.query('SELECT status FROM "CleanupBatch" WHERE id=$1', [batchId])).rows[0].status, 'COMPLETED');
  });

  await t.test('restore and permanent delete require explicit authorization, recent auth, and verified native results', async () => {
    const batchId = randomUUID();
    const restoreItem = randomUUID();
    const permItem = randomUUID();
    await admin.query(`INSERT INTO "CleanupBatch" (id,"userId","deviceId","reviewDate","totalCount")
      VALUES ($1,$2,$3,current_date,2)`, [batchId, owner.userId, deviceId]);
    for (const id of [restoreItem, permItem]) {
      await admin.query(`INSERT INTO "MediaItem" (id,"userId","mediaType","contentIdentity",state,version,"expiresAt")
        VALUES ($1,$2,'IMAGE','observation:' || $1::uuid::text,'AWAITING_USER_REVIEW',3,clock_timestamp()-interval '1 minute')`, [id, owner.userId]);
      await admin.query(`INSERT INTO "MediaLocation" ("userId","mediaItemId","deviceId","locatorType","identityToken",availability,version)
        VALUES ($1,$2,$3,'OBSERVATION_ID',$2::uuid::text,'AVAILABLE',5)`, [owner.userId, id, deviceId]);
      await admin.query(`INSERT INTO "CleanupItem" ("userId","batchId","mediaItemId","expectedVersion")
        VALUES ($1,$2,$3,3)`, [owner.userId, batchId, id]);
    }
    const commandPath = `/v1/devices/${deviceId}/commands`;
    const confirmed = await signed('POST', `/v1/cleanup-batches/${batchId}/confirm`, {
      selectedItems: [
        { itemId: restoreItem, expectedVersion: 3, expectedObservationVersion: 5 },
        { itemId: permItem, expectedVersion: 3, expectedObservationVersion: 5 },
      ],
      confirmationText: 'MOVE_TO_RECOVERABLE_TRASH',
    });
    assert.equal(confirmed.statusCode, 202, confirmed.body);
    const trashOps = confirmed.json().data.operations;
    const restoreTrashOp = trashOps.find((op) => op.itemId === restoreItem);
    const permTrashOp = trashOps.find((op) => op.itemId === permItem);
    await signed('GET', commandPath);
    const nowIso = new Date().toISOString();
    for (const op of [restoreTrashOp, permTrashOp]) {
      const ack = await signed('POST', `${commandPath}/${op.commandId}/ack`, {
        commandId: op.commandId, deviceId, expectedVersion: op.expectedVersion,
        resultEventId: randomUUID(), status: 'SUCCEEDED', receiptId: randomUUID(),
        clientOccurredAt: nowIso, executionStartedAt: nowIso, restoreAvailable: true,
      });
      assert.equal(ack.statusCode, 200, ack.body);
    }
    assert.equal((await admin.query('SELECT "restoreAvailable" FROM "TrashItem" WHERE "operationId"=$1',
      [restoreTrashOp.operationId])).rows[0].restoreAvailable, true);

    // Feature gate disabled app must fail closed with 501 on confirm, restore, and permanent-delete.
    const disabledApp = buildApp({ auth, devices, sync, lifecycle, env: loadApiEnv({ NODE_ENV: 'test', LOG_LEVEL: 'fatal' }) });
    try {
      for (const [target, payload] of [
        [`/v1/cleanup-batches/${batchId}/confirm`, { selectedItems: [{ itemId: restoreItem, expectedVersion: 3, expectedObservationVersion: 5 }], confirmationText: 'MOVE_TO_RECOVERABLE_TRASH' }],
        [`/v1/operations/${restoreTrashOp.operationId}/restore`, { deviceId, expectedVersion: 6 }],
        [`/v1/operations/${permTrashOp.operationId}/permanent-delete`, { expectedVersion: 6, confirmationText: 'PERMANENTLY_DELETE' }],
      ]) {
        const resp = await disabledApp.inject({
          method: 'POST', url: target, payload,
          headers: { authorization: `Bearer ${owner.token}`, 'idempotency-key': randomUUID(), 'content-type': 'application/json',
            ...(target.endsWith('/confirm') ? (() => {
              const req = { method: 'POST', target, body: Buffer.from(JSON.stringify(payload)), deviceId, keyId,
                timestamp: String(Date.now()), nonce: randomBytes(32).toString('base64url') };
              return { 'x-memento-device-id': deviceId, 'x-memento-key-id': keyId, 'x-memento-nonce': req.nonce,
                'x-memento-timestamp': req.timestamp, 'x-memento-signature': sign(null, canonicalDeviceRequest(req), pair.privateKey).toString('base64url') };
            })() : {}) },
        });
        assert.equal(resp.statusCode, 501, `${target}: ${resp.body}`);
        assert.equal(resp.json().error.code, 'COMMAND_CONFIRMATION_UNAVAILABLE');
      }
    } finally {
      await disabledApp.close();
    }

    // Restore flow: negative cases + failed DESTINATION_OCCUPIED + succeeded restore.
    const restorePath = `/v1/operations/${restoreTrashOp.operationId}/restore`;
    assert.equal((await call(foreign, 'POST', restorePath, { deviceId, expectedVersion: 6 })).statusCode, 404);
    assert.equal((await call(owner, 'POST', restorePath, { deviceId, expectedVersion: 5 })).json().error.code, 'STALE_VERSION');
    const restoreKey = randomUUID();
    const restoreReq = await call(owner, 'POST', restorePath, { deviceId, expectedVersion: 6 }, restoreKey);
    assert.equal(restoreReq.statusCode, 202, restoreReq.body);
    assert.deepEqual((await call(owner, 'POST', restorePath, { deviceId, expectedVersion: 6 }, restoreKey)).json().data,
      restoreReq.json().data);
    // Conflicting permanent delete while restore is pending must be rejected.
    assert.equal((await call(owner, 'POST', `/v1/operations/${restoreTrashOp.operationId}/permanent-delete`,
      { expectedVersion: 6, confirmationText: 'PERMANENTLY_DELETE' })).json().error.code, 'OPERATION_IN_PROGRESS');
    const restoreDelivered = (await signed('GET', commandPath)).json().data.commands;
    assert.equal(restoreDelivered.length, 1);
    assert.equal(restoreDelivered[0].type, 'RESTORE');
    assert.equal(restoreDelivered[0].sourceOperationId, restoreTrashOp.operationId);
    const restoreFail = await signed('POST', `${commandPath}/${restoreDelivered[0].commandId}/ack`, {
      commandId: restoreDelivered[0].commandId, deviceId, expectedVersion: 6,
      resultEventId: randomUUID(), status: 'FAILED', failureReason: 'DESTINATION_OCCUPIED',
      clientOccurredAt: new Date().toISOString(),
    });
    assert.equal(restoreFail.statusCode, 200, restoreFail.body);
    assert.equal((await admin.query('SELECT state FROM "MediaItem" WHERE id=$1', [restoreItem])).rows[0].state, 'TRASHED');
    assert.equal((await admin.query('SELECT "restoreAvailable" FROM "TrashItem" WHERE "operationId"=$1',
      [restoreTrashOp.operationId])).rows[0].restoreAvailable, true);

    const restoreReq2 = await call(owner, 'POST', restorePath, { deviceId, expectedVersion: 6 });
    assert.equal(restoreReq2.statusCode, 202, restoreReq2.body);
    const [restoreCmd2] = (await signed('GET', commandPath)).json().data.commands;
    const restoreOkTime = new Date().toISOString();
    const restoreOk = await signed('POST', `${commandPath}/${restoreCmd2.commandId}/ack`, {
      commandId: restoreCmd2.commandId, deviceId, expectedVersion: 6,
      resultEventId: randomUUID(), status: 'SUCCEEDED', receiptId: randomUUID(),
      clientOccurredAt: restoreOkTime, executionStartedAt: restoreOkTime,
    });
    assert.equal(restoreOk.statusCode, 200, restoreOk.body);
    assert.equal((await admin.query('SELECT state,version FROM "MediaItem" WHERE id=$1', [restoreItem])).rows[0].state, 'RESTORED');
    assert.equal((await admin.query('SELECT "restoreAvailable" FROM "TrashItem" WHERE "operationId"=$1',
      [restoreTrashOp.operationId])).rows[0].restoreAvailable, false);
    assert.equal((await call(owner, 'POST', restorePath, { deviceId, expectedVersion: 7 })).json().error.code, 'STALE_VERSION');

    // Permanent delete flow: requires recent auth + explicit phrase + separate command.
    const permPath = `/v1/operations/${permTrashOp.operationId}/permanent-delete`;
    assert.equal((await call(owner, 'POST', permPath, { expectedVersion: 6, confirmationText: 'MOVE_TO_RECOVERABLE_TRASH' })).statusCode, 400);
    assert.equal((await call(foreign, 'POST', permPath, { expectedVersion: 6, confirmationText: 'PERMANENTLY_DELETE' })).statusCode, 404);
    assert.equal((await call(owner, 'POST', permPath, { expectedVersion: 5, confirmationText: 'PERMANENTLY_DELETE' })).json().error.code, 'STALE_VERSION');
    // Stale recentAuthAt must fail with 401 RECENT_AUTH_REQUIRED.
    await admin.query(`UPDATE "AuthSession" SET "recentAuthAt"=clock_timestamp()-interval '1 hour' WHERE id=$1`, [owner.id]);
    assert.equal((await call(owner, 'POST', permPath, { expectedVersion: 6, confirmationText: 'PERMANENTLY_DELETE' })).json().error.code, 'RECENT_AUTH_REQUIRED');
    await admin.query(`UPDATE "AuthSession" SET "recentAuthAt"=clock_timestamp() WHERE id=$1`, [owner.id]);

    const permReq = await call(owner, 'POST', permPath, { expectedVersion: 6, confirmationText: 'PERMANENTLY_DELETE' });
    assert.equal(permReq.statusCode, 202, permReq.body);
    const [permCmd] = (await signed('GET', commandPath)).json().data.commands;
    assert.equal(permCmd.type, 'PERMANENT_DELETE');
    assert.equal(permCmd.sourceOperationId, permTrashOp.operationId);
    assert.ok(permCmd.recentAuthAt);
    const permFail = await signed('POST', `${commandPath}/${permCmd.commandId}/ack`, {
      commandId: permCmd.commandId, deviceId, expectedVersion: 6,
      resultEventId: randomUUID(), status: 'FAILED', failureReason: 'LOCKED',
      clientOccurredAt: new Date().toISOString(),
    });
    assert.equal(permFail.statusCode, 200, permFail.body);
    assert.equal((await admin.query('SELECT state FROM "MediaItem" WHERE id=$1', [permItem])).rows[0].state, 'TRASHED');

    const permReq2 = await call(owner, 'POST', permPath, { expectedVersion: 6, confirmationText: 'PERMANENTLY_DELETE' });
    assert.equal(permReq2.statusCode, 202, permReq2.body);
    const [permCmd2] = (await signed('GET', commandPath)).json().data.commands;
    const permOkTime = new Date().toISOString();
    const permOk = await signed('POST', `${commandPath}/${permCmd2.commandId}/ack`, {
      commandId: permCmd2.commandId, deviceId, expectedVersion: 6,
      resultEventId: randomUUID(), status: 'SUCCEEDED', receiptId: randomUUID(),
      clientOccurredAt: permOkTime, executionStartedAt: permOkTime,
    });
    assert.equal(permOk.statusCode, 200, permOk.body);
    assert.equal((await admin.query('SELECT state,version FROM "MediaItem" WHERE id=$1', [permItem])).rows[0].state, 'PERMANENTLY_DELETED');
    assert.equal((await admin.query('SELECT "restoreAvailable" FROM "TrashItem" WHERE "operationId"=$1',
      [permTrashOp.operationId])).rows[0].restoreAvailable, false);
    const permAudit = await admin.query(`SELECT count(*)::int AS count FROM "AuditEvent"
      WHERE "userId"=$1 AND action='PERMANENT_DELETE_REQUESTED'`, [owner.userId]);
    assert.equal(permAudit.rows[0].count, 2);
  });

  let replacement;
  await t.test('rotation requires current and replacement proofs, accepts the overlap, then rejects the previous key', async () => {
    replacement = generateKeyPairSync('ed25519');
    const path = `/v1/devices/${deviceId}/keys/rotate`;
    const startRotation = await signed('POST', path, { step: 'challenge', keyId: 'native-2',
      publicKey: replacement.publicKey.export({ format: 'jwk' }).x });
    assert.equal(startRotation.statusCode, 200, startRotation.body);
    const rotationChallenge = startRotation.json().data;
    const payload = { step: 'complete', challengeId: rotationChallenge.challengeId,
      signature: sign(null, registrationProof(rotationChallenge), replacement.privateKey).toString('base64url') };
    const rotated = await signed('POST', path, payload);
    assert.equal(rotated.statusCode, 200, rotated.body);
    assert.equal((await signed('GET', pull)).statusCode, 200);
    assert.equal((await signed('GET', pull, undefined, { keyId: 'native-2', privateKey: replacement.privateKey })).statusCode, 200);
    await admin.query(`UPDATE "DevicePreviousKey" SET "expiresAt"=clock_timestamp()-interval '1 second'
      WHERE "userId"=$1 AND "deviceId"=$2`, [owner.userId, deviceId]);
    assert.equal((await signed('GET', pull)).json().error.code, 'DEVICE_KEY_MISMATCH');
  });

  await t.test('lost-device revocation invalidates session family and blocks further sync', async () => {
    const revokePath = `/v1/devices/${deviceId}/revoke`;
    assert.equal((await call(foreign, 'POST', revokePath, { reason: 'LOST' })).statusCode, 404);
    const [lost, rotationResult] = await Promise.all([
      call(owner, 'POST', revokePath, { reason: 'LOST' }),
      auth.refresh(deviceSession.refreshToken).then((tokens) => tokens.accessToken, (error) => {
        assert.equal(error.message, 'INVALID_REFRESH_TOKEN');
        return null;
      }),
    ]);
    assert.equal(lost.statusCode, 200, lost.body);
    assert.equal(lost.json().data.status, 'LOST');
    assert.equal((await call(owner, 'GET', devicePath)).json().data[0].availability, 'REVOKED');
    assert.equal((await signed('GET', pull)).json().error.code, 'SESSION_REVOKED');
    if (rotationResult) await assert.rejects(auth.authenticate(rotationResult), { message: 'SESSION_REVOKED' });
    const replacementSignature = { principal: owner, keyId: 'native-2', privateKey: replacement.privateKey };
    assert.equal((await signed('GET', pull, undefined, replacementSignature)).json().error.code, 'DEVICE_REVOKED');
    assert.equal((await signed('GET', `/v1/devices/${deviceId}/commands`, undefined, replacementSignature)).json().error.code, 'DEVICE_REVOKED');
  });
});
