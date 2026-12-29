import test from 'node:test';
import assert from 'node:assert/strict';
import { fields, label, dateOf } from '../../lib/display.ts';
test('account forms preserve validation messages, limits and token trimming', () => {
  const email = 'test@example.invalid';
  const form = fields('Register');
  for (const [input, message] of [
    [{ email: 'a..b@example.invalid', password: 'x'.repeat(12) }, 'Enter a valid email address.'],
    [{ email, password: 'x'.repeat(11) }, 'String must contain at least 12 character(s)'],
    [{ email, password: 'x'.repeat(1025) }, 'String must contain at most 1024 character(s)'],
  ]) assert.equal(form.safeParse(input).error.issues[0].message, message);
  assert.equal(form.safeParse({ email, password: 'x'.repeat(1024) }).success, true);
  const token = 'a'.repeat(43);
  assert.equal(fields('Verify email').parse({ token: ' ' + token + ' ' }).token, token);
});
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
