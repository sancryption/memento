import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

test('schemas index includes MOVE_TO_RECOVERABLE_TRASH confirmation literal', () => {
  const src = readFileSync(resolve('src/index.ts'), 'utf8');
  assert.match(src, /MOVE_TO_RECOVERABLE_TRASH/);
});
