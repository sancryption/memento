import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { decisionLocalDate, evaluateLifecycleDecision } from '../dist/index.js';

const readJson = (path) => JSON.parse(readFileSync(new URL(path, import.meta.url), 'utf8'));
const contract = readJson('../../../packages/contracts/lifecycle.json');
const { enums } = readJson('../../../packages/contracts/schemas/enums.json');
const timeCases = readJson('../../../packages/test-fixtures/lifecycle/decision-local-dates.json');

const now = 1_800_000_000_000_000n;
const expiration = { expiresAt: now + 1n, decisionTimezone: 'America/New_York' };
const decisions = {
  SCHEDULE_ABSOLUTE: { kind: 'SCHEDULE_ABSOLUTE', expiration },
  EXTEND_ABSOLUTE: { kind: 'EXTEND_ABSOLUTE', expiration },
  KEEP_FOREVER: { kind: 'KEEP_FOREVER' },
  EVALUATE_DUE: { kind: 'EVALUATE_DUE' },
  OPEN_REVIEW: { kind: 'OPEN_REVIEW', hasOpenMembership: false },
};

function evaluate(state, kind, actor, snapshot = {}, version = 1) {
  return evaluateLifecycleDecision({
    snapshot: { state, version: 1, expiresAt: now, isProtected: false, ...snapshot },
    decision: decisions[kind],
    actor,
    expectedVersion: version,
    now,
  });
}

function rejection(code) {
  return { accepted: false, code };
}

test('every state, Phase 3 decision and contract actor combination respects the canonical graph', () => {
  const actors = [...new Set([...contract.transitions.map(({ actor }) => actor), 'unknown'])];
  assert.deepEqual(Object.keys(decisions).sort(), Object.keys(contract.phase3.decisions).sort());
  for (const state of enums.LifecycleState) {
    for (const kind of Object.keys(decisions)) {
      const allowed = contract.transitions.find(({ from, phase3Decision }) =>
        from === state && phase3Decision === kind);
      for (const actor of actors) {
        const actual = evaluate(state, kind, actor);
        const label = `${state} / ${kind} / ${actor}`;
        if (!allowed || allowed.actor !== actor) {
          assert.deepEqual(actual, rejection(allowed ? 'INVALID_ACTOR' : 'INVALID_TRANSITION'), label);
          continue;
        }
        assert.deepEqual(actual.event, {
          decision: kind, actor, from: state, to: allowed.to,
          expectedVersion: 1, version: 2, occurredAt: now,
        }, label);
      }
    }
  }
});

test('future schedules preserve the exact instant and chosen decision zone', () => {
  assert.deepEqual(evaluate('AWAITING_DECISION', 'SCHEDULE_ABSOLUTE', 'user_or_rule').schedule,
    { kind: 'replace', expiration });
  assert.deepEqual(evaluate('AWAITING_USER_REVIEW', 'EXTEND_ABSOLUTE', 'user_extend').schedule,
    { kind: 'replace', expiration });
  for (const invalid of [
    { ...expiration, expiresAt: now },
    { ...expiration, expiresAt: now - 1n },
    { ...expiration, decisionTimezone: 'Invalid/Zone' },
    { ...expiration, decisionTimezone: '+05:45' },
  ]) {
    const actual = evaluateLifecycleDecision({
      snapshot: { state: 'AWAITING_DECISION', version: 1, isProtected: false, expiresAt: null },
      decision: { kind: 'SCHEDULE_ABSOLUTE', expiration: invalid },
      actor: 'user_or_rule', expectedVersion: 1, now,
    });
    assert.deepEqual(actual, rejection('INVALID_DATE'));
  }
});

test('due time is inclusive at PostgreSQL microsecond precision, including overdue work', () => {
  const due = (expiresAt, isProtected = false) =>
    evaluate('ACTIVE', 'EVALUATE_DUE', 'scheduler', { expiresAt, isProtected });
  assert.deepEqual(due(now + 1n), rejection('NOT_DUE'));
  assert.deepEqual(due(null), rejection('NO_EXPIRATION'));
  assert.deepEqual(due(now, true), rejection('PROTECTED'));
  assert.equal(due(now).event.to, 'EXPIRED');
  assert.equal(due(now - 9_000_000n).event.to, 'EXPIRED');
});

test('stale decisions and work cannot override an extension or Keep Forever', () => {
  assert.deepEqual(evaluate('ACTIVE', 'EVALUATE_DUE', 'scheduler',
    { version: 2, expiresAt: expiration.expiresAt }), rejection('STALE_VERSION'));
  assert.deepEqual(evaluate('KEPT_FOREVER', 'EVALUATE_DUE', 'scheduler',
    { version: 2, expiresAt: null }), rejection('STALE_VERSION'));
  assert.deepEqual(evaluate('KEPT_FOREVER', 'EVALUATE_DUE', 'scheduler',
    { version: 2, expiresAt: null }, 2), rejection('INVALID_TRANSITION'));
  assert.deepEqual(evaluate('AWAITING_USER_REVIEW', 'EXTEND_ABSOLUTE', 'user_extend',
    { version: 2 }, 1), rejection('STALE_VERSION'));
  assert.deepEqual(evaluate('ACTIVE', 'KEEP_FOREVER', 'user').schedule, { kind: 'clear' });
  for (const version of [0, 1.5, Number.NaN, 2_147_483_648, 2_147_483_647]) {
    assert.deepEqual(evaluate('ACTIVE', 'KEEP_FOREVER', 'user', { version }, version),
      rejection('INVALID_VERSION'));
  }
});

test('review needs due, unprotected state and no open membership', () => {
  const review = (hasOpenMembership, expired = {}) => evaluateLifecycleDecision({
    snapshot: { state: 'EXPIRED', version: 2, expiresAt: now, isProtected: false, ...expired },
    decision: { kind: 'OPEN_REVIEW', hasOpenMembership },
    actor: 'review_service', expectedVersion: 2, now,
  });
  assert.equal(review(false).event.to, 'AWAITING_USER_REVIEW');
  assert.deepEqual(review(true), rejection('DUPLICATE_REVIEW'));
  assert.deepEqual(review(false, { isProtected: true }), rejection('PROTECTED'));
  assert.deepEqual(review(false, { expiresAt: now + 1n }), rejection('NOT_DUE'));
  assert.deepEqual(review(false, { state: 'AWAITING_USER_REVIEW' }), rejection('INVALID_TRANSITION'));
});

test('decision dates use the supplied IANA zone across DST, leap days and year rollover', () => {
  for (const { id, utc, zone, localDate } of timeCases) {
    const expiresAt = BigInt(Date.parse(utc)) * 1000n;
    assert.equal(decisionLocalDate({ expiresAt, decisionTimezone: zone }), localDate, id);
  }
  assert.equal(decisionLocalDate({ expiresAt: -1n, decisionTimezone: 'UTC' }), '1969-12-31');
  assert.equal(decisionLocalDate({ expiresAt: 10n ** 25n, decisionTimezone: 'UTC' }), undefined);
});
