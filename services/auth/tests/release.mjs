import { spawnSync } from 'node:child_process';

const database = new URL(process.env.TEST_DATABASE_URL || 'about:blank');
if (
  !['postgres:', 'postgresql:'].includes(database.protocol) ||
  !['127.0.0.1', 'localhost'].includes(database.hostname) ||
  database.pathname !== '/memento_auth_test' ||
  database.search
) {
  throw new Error('Set TEST_DATABASE_URL to a disposable loopback memento_auth_test database');
}

const result = spawnSync(
  process.execPath,
  [
    '--test',
    '--test-reporter=tap',
    'tests/flows.test.mjs',
    'tests/concurrency.test.mjs',
    'tests/idempotency.test.mjs',
  ],
  { encoding: 'utf8', stdio: ['ignore', 'pipe', 'inherit'] },
);
if (result.error) throw result.error;
process.stdout.write(result.stdout);
if (
  result.status !== 0 ||
  !/^# skipped 0$/m.test(result.stdout) ||
  Number(result.stdout.match(/^# pass (\d+)/m)?.[1] ?? 0) < 3
) {
  process.exitCode = 1;
}
