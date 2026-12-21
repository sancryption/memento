import assert from 'node:assert/strict';
import test from 'node:test';
import { SyncCursor } from '../dist/index.js';

test('cursor replay preserves sequence and rejects foreign scope, expiry and tampering', () => {
  const cursor = new SyncCursor(Buffer.alloc(32, 12));
  const now = 1_800_000_000_000;
  const token = cursor.issue('account', 'device', '9007199254740993', now);
  assert.equal(cursor.read(token, 'account', 'device', now), '9007199254740993');
  assert.equal(cursor.read(token, 'account', 'device', now + 1), '9007199254740993');
  for (const [candidate, account, device, clock] of [
    [token, 'foreign', 'device', now], [token, 'account', 'foreign', now],
    [token, 'account', 'device', now + 2_592_000_000], [token.slice(0, -4) + 'aaaa', 'account', 'device', now],
  ]) assert.throws(() => cursor.read(candidate, account, device, clock), { code: 'SYNC_CURSOR_INVALID' });
});
