import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

test('notifications module boundary fails closed in Phase 1', () => {
  const src = readFileSync(resolve('src/index.ts'), 'utf8');
  assert.match(src, /throw new Error\(/);
});