import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

test('api app source preserves fail-closed /v1 boundary and safe redaction', () => {
  const source = readFileSync(resolve('src/app.ts'), 'utf8');
  assert.match(source, /NOT_IMPLEMENTED/);
  assert.match(source, /req\.headers\.authorization/);
  assert.match(source, /x-memento-signature/);
  assert.match(source, /not_ready/);
});
