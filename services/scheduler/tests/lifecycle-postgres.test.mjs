import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import test from 'node:test';
import { Pool } from 'pg';
import { LifecycleStore } from '../dist/index.js';
import { runOneJob } from '../dist/jobs.js';
import { discoverDue, processDueJob } from '../dist/lifecycle/review-worker.js';

// Requires a migrated disposable database separate from the worker foundation suite.
const url = process.env.TEST_LIFECYCLE_DATABASE_URL;

test('real lifecycle roles isolate tenants, commit one decision and recover device-scoped reviews', { skip: !url }, async () => {
  const admin = new Pool({ connectionString: url });
  const api = new Pool({ connectionString: url, options: '-c role=memento_lifecycle' });
  const worker = new Pool({ connectionString: url, options: '-c role=memento_worker' });
  const lifecycle = new LifecycleStore(api);
  const account = randomUUID();
  const foreignAccount = randomUUID();
  const itemId = randomUUID();
  const deviceIds = [randomUUID(), randomUUID()];
  const handlers = new Map([['LIFECYCLE_DUE', processDueJob]]);

  const runWorker = async () => {
    const db = await worker.connect();
    try {
      return await runOneJob(db, handlers);
    } finally {
      db.release();
    }
  };
  const state = async () => (await admin.query(
    'SELECT state,version,"keepForever","expiresAt" FROM "MediaItem" WHERE id=$1', [itemId],
  )).rows[0];
  const eventKinds = async () => (await admin.query(
    'SELECT "eventType" FROM "LifecycleEvent" WHERE "userId"=$1 ORDER BY sequence', [account],
  )).rows.map((row) => row.eventType);
  const request = (expectedVersion, action, choice) => ({
    itemId, expectedVersion, action, choice, idempotencyKey: randomUUID(), requestId: randomUUID(),
  });
  const oneHour = { preset: '1_HOUR', decisionTimezone: 'Asia/Kathmandu' };

  try {
    for (const userId of [account, foreignAccount]) {
      await admin.query('INSERT INTO "User" (id,email) VALUES ($1,$2)', [userId, `${userId}@example.invalid`]);
    }
    await admin.query(`
      INSERT INTO "MediaItem" (id,"userId","displayNameCiphertext","mediaType","contentIdentity",state)
      VALUES ($1::uuid,$2,'test-ciphertext','IMAGE',$1::uuid::text,'AWAITING_DECISION')
    `, [itemId, account]);
    await assert.rejects(lifecycle.decide(foreignAccount, request(1, 'schedule', oneHour)), { code: 'NOT_FOUND' });
    assert.equal((await api.query('SELECT id FROM "MediaItem"')).rowCount, 0);
    await assert.rejects(api.query('SELECT "displayNameCiphertext" FROM "MediaItem"'), { code: '42501' });
    await assert.rejects(worker.query('SELECT "locatorCiphertext" FROM "MediaLocation"'), { code: '42501' });
    await assert.rejects(api.query('SELECT * FROM lifecycle_due_candidates()'), { code: '42501' });

    const first = request(1, 'schedule', oneHour);
    const parallel = await Promise.allSettled([
      lifecycle.decide(account, first), lifecycle.decide(account, first),
      lifecycle.decide(account, request(1, 'schedule', { ...oneHour, preset: '3_HOURS' })),
    ]);
    // Either distinct request may acquire the lock first. Exactly one decision commits.
    const winner = parallel.find((attempt) => attempt.status === 'fulfilled');
    assert.equal(winner.value.version, 2);
    assert.deepEqual(await eventKinds(), ['SCHEDULE_ABSOLUTE']);
    for (const r of parallel) {
      if (r.status === 'fulfilled') assert.deepEqual(r.value, winner.value);
      else assert.equal(r.reason.code, 'STALE_VERSION');
    }
    const receipt = (await admin.query('SELECT "idempotencyKey" FROM "LifecycleDecisionReceipt" WHERE "userId"=$1', [account])).rows[0];
    const replay = { ...first, idempotencyKey: receipt.idempotencyKey };
    if (receipt.idempotencyKey !== first.idempotencyKey) replay.choice = { ...oneHour, preset: '3_HOURS' };
    assert.deepEqual(await lifecycle.decide(account, replay), winner.value);
    const remaining = (await admin.query(`
      SELECT extract(epoch FROM ("expiresAt"-clock_timestamp()))::integer AS seconds
      FROM "LifecycleDecisionReceipt" WHERE "userId"=$1 AND "idempotencyKey"=$2
    `, [account, receipt.idempotencyKey])).rows[0].seconds;
    assert.ok(remaining <= 30 * 86_400 && remaining > 30 * 86_400 - 10);
    await assert.rejects(lifecycle.decide(account, { ...replay, choice: { ...oneHour, preset: '7_DAYS' } }), {
      code: 'IDEMPOTENCY_CONFLICT',
    });

    const rescheduled = await lifecycle.decide(account, request(2, 'schedule', { ...oneHour, preset: '7_DAYS' }));
    assert.equal(rescheduled.version, 3);
    await admin.query(`UPDATE "DurableJob" SET "dueAt"=now() WHERE "userId"=$1 AND "idempotencyKey"=$2`,
      [account, `${itemId}:2`]);
    assert.equal(await runWorker(), true);
    assert.equal((await state()).state, 'ACTIVE');
    assert.deepEqual(await lifecycle.decide(account, replay), winner.value);

    for (const [index, deviceId] of deviceIds.entries()) {
      await admin.query(`
        INSERT INTO "Device" (id,"userId",platform,status,"publicKey","keyId",name,"platformVersion","appVersion",fingerprint,capabilities)
        VALUES ($1::uuid,$2,'WINDOWS','ACTIVE','fixture-key',$1::uuid::text,'Fixture device','11','test',$1::uuid::text,'{}')
      `, [deviceId, account]);
      await admin.query(`
        INSERT INTO "MediaLocation" ("userId","mediaItemId","deviceId","locatorCiphertext","locatorType","identityToken",availability)
        VALUES ($1,$2,$3::uuid,'fixture-location','TEST',$3::uuid::text,$4)
      `, [account, itemId, deviceId, index === 0 ? 'UNKNOWN' : 'DEVICE_OFFLINE']);
    }
    await admin.query('UPDATE "MediaItem" SET "expiresAt"=now()-interval \'10 seconds\' WHERE id=$1', [itemId]);
    await admin.query(`
      UPDATE "ExpirationSchedule" s SET "expiresAt"=m."expiresAt" FROM "MediaItem" m
      WHERE s."userId"=m."userId" AND s."mediaItemId"=m.id AND m.id=$1 AND s."supersededAt" IS NULL
    `, [itemId]);
    await assert.rejects(lifecycle.decide(account, request(3, 'schedule', oneHour)), { code: 'ALREADY_ELIGIBLE' });
    await admin.query('DELETE FROM "DurableJob" WHERE "userId"=$1 AND "idempotencyKey"=$2',
      [account, `${itemId}:3`]);
    const discoverer = await worker.connect();
    try {
      await discoverDue(discoverer);
      await discoverDue(discoverer);
    } finally {
      discoverer.release();
    }

    await admin.query('ALTER TABLE "CleanupItem" ADD CONSTRAINT phase3_fixture_failure CHECK (false) NOT VALID');
    try {
      assert.equal(await runWorker(), true);
      assert.equal((await state()).state, 'ACTIVE');
      assert.deepEqual(await eventKinds(), ['SCHEDULE_ABSOLUTE', 'RESCHEDULE']);
      assert.equal((await admin.query('SELECT id FROM "CleanupBatch" WHERE "userId"=$1', [account])).rowCount, 0);
    } finally {
      await admin.query('ALTER TABLE "CleanupItem" DROP CONSTRAINT phase3_fixture_failure');
    }
    await admin.query(`UPDATE "DurableJob" SET "dueAt"=now() WHERE "userId"=$1 AND "idempotencyKey"=$2`,
      [account, `${itemId}:3`]);
    const claims = await Promise.all([runWorker(), runWorker()]);
    assert.deepEqual(claims.sort(), [false, true]);
    assert.equal((await state()).state, 'AWAITING_USER_REVIEW');
    assert.deepEqual(await eventKinds(), ['SCHEDULE_ABSOLUTE', 'RESCHEDULE', 'EVALUATE_DUE', 'OPEN_REVIEW']);
    // Simulate delivery again after the transition and job outcome committed.
    await admin.query(`UPDATE "DurableJob" SET status='READY',"dueAt"=now()
      WHERE "userId"=$1 AND "idempotencyKey"=$2`, [account, `${itemId}:3`]);
    assert.equal(await runWorker(), true);
    assert.deepEqual(await eventKinds(), ['SCHEDULE_ABSOLUTE', 'RESCHEDULE', 'EVALUATE_DUE', 'OPEN_REVIEW']);
    const ordered = await admin.query(`
      SELECT sequence::int, "itemVersion", "createdAt">="occurredAt" AS recorded
      FROM "LifecycleEvent" WHERE "userId"=$1 ORDER BY sequence
    `, [account]);
    assert.deepEqual(ordered.rows, [2, 3, 4, 5].map((itemVersion, index) => ({
      itemVersion, sequence: index + 1, recorded: true,
    })));
    assert.deepEqual((await admin.query(`
      SELECT b."deviceId",b."totalCount",b."unknownSizeCount",b."totalBytes",i."expectedVersion",i.selected,i.decision
      FROM "CleanupBatch" b JOIN "CleanupItem" i ON i."userId"=b."userId" AND i."batchId"=b.id
      WHERE b."userId"=$1 ORDER BY b."deviceId"
    `, [account])).rows, deviceIds.sort().map((deviceId) => ({
      deviceId, totalCount: 1, unknownSizeCount: 1, totalBytes: '0', expectedVersion: 5, selected: false, decision: null,
    })));
    const offlineBatch = (await admin.query(`
      SELECT b.id FROM "CleanupBatch" b JOIN "MediaLocation" l
        ON l."userId"=b."userId" AND l."deviceId"=b."deviceId"
      WHERE b."userId"=$1 AND l.availability='DEVICE_OFFLINE'
    `, [account])).rows[0];
    const offline = await lifecycle.review(account, offlineBatch.id, null);
    assert.equal(offline.items[0].availability, 'DEVICE_OFFLINE');
    assert.equal((await lifecycle.listReviews(account, null)).items.length, 2);
    assert.deepEqual(await lifecycle.listReviews(foreignAccount, null), { items: [], nextCursor: null });
    await assert.rejects(lifecycle.review(foreignAccount, offlineBatch.id, null), { code: 'NOT_FOUND' });
    for (const table of ['CleanupOperation', 'DeviceCommand']) {
      assert.equal((await admin.query(`SELECT id FROM "${table}" WHERE "userId"=$1`, [account])).rowCount, 0);
    }
    await assert.rejects(api.query('UPDATE "LifecycleEvent" SET "eventType"=\'changed\''), { code: '42501' });
    const kept = await lifecycle.decide(account, request(5, 'keep'));
    assert.equal(kept.keepForever, true);
    assert.equal((await state()).expiresAt, null);
    assert.equal((await admin.query(`
      SELECT id FROM "CleanupBatch" WHERE "userId"=$1 AND "totalCount"=0 AND "unknownSizeCount"=0
    `, [account])).rowCount, 2);
    assert.deepEqual(await lifecycle.listReviews(account, null), { items: [], nextCursor: null });
    const resumed = await lifecycle.decide(account, request(6, 'schedule', oneHour));
    assert.equal(resumed.keepForever, false);
    assert.equal(resumed.version, 7);
    assert.ok(resumed.expiresAt > new Date().toISOString());
    await admin.query('UPDATE "LifecycleDecisionReceipt" SET "expiresAt"=now()-interval \'1 second\' WHERE "userId"=$1 AND "idempotencyKey"=$2',
      [account, receipt.idempotencyKey]);
    const cleanup = await worker.connect();
    try {
      await discoverDue(cleanup);
    } finally {
      cleanup.release();
    }
    assert.equal((await admin.query('SELECT 1 FROM "LifecycleDecisionReceipt" WHERE "userId"=$1 AND "idempotencyKey"=$2',
      [account, receipt.idempotencyKey])).rowCount, 0);
    await assert.rejects(lifecycle.decide(account, replay), { code: 'STALE_VERSION' });
  } finally {
    await Promise.all([api.end(), worker.end(), admin.end()]);
  }
});
