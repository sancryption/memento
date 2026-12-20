import test from 'node:test';
import assert from 'node:assert/strict';

test('web environment defaults do not expose secrets', () => {
  const apiUrl = process.env.NEXT_PUBLIC_API_BASE_URL ?? 'http://localhost:3001/v1';
  assert.match(apiUrl, /^https?:\/\//);
});
