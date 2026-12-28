import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import { cpSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import test from 'node:test';

test('client generation is identical for LF and CRLF checkouts and detects contract drift', () => {
  const root = mkdtempSync(join(tmpdir(), 'memento-client-generation-'));
  const script = 'scripts/generate-clients/generate.mjs';
  const outputs = [
    'typescript/index.ts', 'typescript/device-sync.d.mts',
    'csharp/MementoApiContract.cs', 'kotlin/MementoApiContract.kt',
  ].map((path) => join(root, 'packages/generated-clients', path));
  const convert = (directory, ending) => {
    for (const entry of readdirSync(directory, { withFileTypes: true })) {
      const path = join(directory, entry.name);
      if (entry.isDirectory()) convert(path, ending);
      else writeFileSync(path, readFileSync(path, 'utf8').replace(/\r\n/g, '\n').replace(/\n/g, ending));
    }
  };
  const run = (...args) => execFileSync(process.execPath, [script, ...args], { cwd: root, stdio: 'pipe' });
  try {
    cpSync(resolve('packages/contracts'), join(root, 'packages/contracts'), { recursive: true });
    cpSync(resolve(script), join(root, script), { recursive: true });
    convert(root, '\n');
    run();
    const baseline = outputs.map((path) => readFileSync(path, 'utf8'));
    assert.match(baseline[2], /string @event,/);
    convert(join(root, 'packages/contracts'), '\r\n');
    convert(join(root, 'scripts'), '\r\n');
    run('--check');
    run();
    assert.deepEqual(outputs.map((path) => readFileSync(path, 'utf8')), baseline);
    assert.ok(baseline.every((text) => !text.includes('\r')));
    const contract = join(root, 'packages/contracts/sync-dtos.json');
    writeFileSync(contract, readFileSync(contract, 'utf8') + '\n');
    const drift = spawnSync(process.execPath, [script, '--check'], { cwd: root, encoding: 'utf8' });
    assert.equal(drift.status, 1);
    assert.match(drift.stderr, /DRIFT DETECTED/);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});
