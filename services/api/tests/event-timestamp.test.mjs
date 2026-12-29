import assert from 'node:assert/strict';
import test from 'node:test';
import { eventTimestamp } from '../src/event-timestamp.ts';
import { loadApiEnv } from '../src/config/env.ts';

test('issuer validation preserves the supplied string and rejects invalid URLs', () => {
  const issuer = ' https://example.invalid/ ';
  assert.equal(loadApiEnv({ AUTH_ISSUER: issuer }).AUTH_ISSUER, issuer);
  assert.throws(() => loadApiEnv({ AUTH_ISSUER: 'invalid' }), { name: 'ZodError' });
});

test('event timestamps preserve signed offsets, seconds, calendar and length limits', () => {
  for (const suffix of ['Z', '.123-0430', '+05:30']) {
    const value = '2024-02-29T23:59:59' + suffix;
    assert.equal(eventTimestamp.parse(value), value);
  }
  for (const value of [
    '2023-02-29T23:59:59Z', '2024-02-29T23:59Z', '2024-02-29T23:59:59',
    '2024-02-29T24:00:00Z', '2024-02-29T23:59:59.' + '1'.repeat(20) + 'Z',
  ]) assert.equal(eventTimestamp.safeParse(value).success, false);
});
