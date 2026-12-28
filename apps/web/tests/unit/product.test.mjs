import test from 'node:test';
import assert from 'node:assert/strict';
import { fields, label, dateOf } from '../../lib/display.ts';
test('account forms validate only their own fields', () => {
  assert.equal(fields('Sign in').safeParse({ email: 'bad', password: 'valid' }).success, false);
  assert.equal(
    fields('Register').safeParse({ email: 'test@example.invalid', password: 'short' }).success,
    false,
  );
  assert.equal(fields('Verify email').safeParse({ token: 'a'.repeat(43) }).success, true);
  assert.equal(
    fields('Reset password').safeParse({ token: 'a'.repeat(43), password: 'short' }).success,
    false,
  );
});
test('display dates preserve timezone boundaries', () => {
  assert.equal(dateOf('2026-01-01T01:00:00Z', 'America/New_York'), '2025-12-31');
  assert.equal(dateOf('2026-01-01T01:00:00Z', 'UTC'), '2026-01-01');
});
test('local availability and decisions remain distinct', () => {
  for (const [code, text] of Object.entries({
    KEPT_FOREVER: 'Keep Forever',
    MISSING: 'Missing on device',
    PERMISSION_REQUIRED: 'Permission required',
    CONFLICT: 'Conflict',
    AWAITING_USER_REVIEW: 'Waiting for review',
    UNAVAILABLE: 'Unavailable',
  }))
    assert.equal(label(code), text);
});
