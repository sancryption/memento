import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const root = process.cwd();
let failed = false;

function assertCheck(condition, message) {
  if (!condition) {
    console.error(`[security:check] FAIL: ${message}`);
    failed = true;
  }
}

const envExample = readFileSync(resolve(root, '.env.example'), 'utf8');
assertCheck(
  envExample.includes('FEATURE_VAULT_ENABLED=false'),
  'FEATURE_VAULT_ENABLED must default to false in .env.example',
);
assertCheck(
  envExample.includes('FEATURE_REMOTE_CLEANUP_COMMANDS_ENABLED=false'),
  'FEATURE_REMOTE_CLEANUP_COMMANDS_ENABLED must default to false in .env.example',
);
assertCheck(
  envExample.includes('FEATURE_BROWSER_PUSH_ENABLED=false'),
  'FEATURE_BROWSER_PUSH_ENABLED must default to false in .env.example',
);
assertCheck(
  envExample.includes('FEATURE_EXPERIMENTAL_HEURISTICS_ENABLED=false'),
  'FEATURE_EXPERIMENTAL_HEURISTICS_ENABLED must default to false in .env.example',
);

const androidManifest = readFileSync(
  resolve(root, 'apps/android/app/src/main/AndroidManifest.xml'),
  'utf8',
);
assertCheck(
  !/<uses-permission[^>]*MANAGE_EXTERNAL_STORAGE/.test(androidManifest),
  'AndroidManifest.xml must not request MANAGE_EXTERNAL_STORAGE',
);

const apiApp = readFileSync(resolve(root, 'services/api/src/app.ts'), 'utf8');
assertCheck(
  apiApp.includes('NOT_IMPLEMENTED'),
  'services/api must keep unimplemented /v1 endpoints failing closed',
);

if (failed) {
  process.exit(1);
}

console.log('[security:check] OK (safe defaults and fail-closed boundaries verified).');
