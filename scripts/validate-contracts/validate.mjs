import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const root = process.cwd();

function fail(msg) {
  console.error(`[contracts:validate] ERROR: ${msg}`);
  process.exitCode = 1;
}

function readJson(relPath) {
  const full = resolve(root, relPath);
  const raw = readFileSync(full, 'utf8');
  return JSON.parse(raw);
}

// 1. Validate canonical JSON contracts
const enumsDoc = readJson('packages/contracts/schemas/enums.json');
const lifecycleDoc = readJson('packages/contracts/lifecycle.json');
const lifecycleDtos = readJson('packages/contracts/lifecycle-dtos.json').$defs;
const syncEventDoc = readJson('packages/contracts/events/sync-event.json');
const syncDtos = readJson('packages/contracts/sync-dtos.json').$defs;
const deviceSignature = readJson('packages/contracts/events/device-signature-v1.json');
const jobsDoc = readJson('packages/contracts/jobs.json');
const vaultDoc = readJson('packages/contracts/vault.json');
const notificationsDoc = readJson('packages/contracts/notifications.json');
const authDtos = readJson('packages/contracts/auth-dtos.json');
for (const [name, fields] of Object.entries(authDtos.schemas ?? {})) {
  if (!Object.keys(fields).length) fail(`Empty authentication DTO: ${name}`);
  for (const type of Object.values(fields)) if (!['string', 'string?', 'boolean', 'SessionDto[]'].includes(type)) fail(`Unsupported authentication DTO type: ${type}`);
}
for (const [name, operation] of Object.entries(authDtos.operations ?? {})) {
  if (operation.request && !authDtos.schemas[operation.request]) fail(`Missing request DTO for ${name}`);
  if (operation.response && !authDtos.schemas[operation.response]) fail(`Missing response DTO for ${name}`);
}
const safetyFixtures = readJson('packages/test-fixtures/lifecycle/safety-cases.json');

const lifecycleStates = new Set(enumsDoc.enums?.LifecycleState ?? []);
if (lifecycleStates.size === 0) {
  fail('enums.json is missing LifecycleState enum values.');
}

const phase3Decisions = new Set(Object.keys(lifecycleDoc.phase3?.decisions ?? {}));
const derivedStates = new Set(lifecycleDoc.derivedStates);
const wireExpirationStatuses = lifecycleDtos.LifecycleItemDto.properties.expirationStatus.enum;
if (wireExpirationStatuses.length !== derivedStates.size + 1 ||
    !wireExpirationStatuses.includes(null) ||
    [...derivedStates].some((state) => !wireExpirationStatuses.includes(state))) {
  fail('Expiration status DTO differs from the lifecycle projection contract.');
}
const wirePresets = lifecycleDtos.ExpirationDecisionRequest.properties.preset.enum;
if (JSON.stringify(Object.keys(lifecycleDoc.phase3.presets)) !== JSON.stringify(wirePresets)) {
  fail('Phase 3 wire presets differ from the lifecycle contract.');
}
const wireMinutes = lifecycleDtos.ExpirationDecisionRequest.properties.durationMinutes;
if (wireMinutes.minimum !== lifecycleDoc.phase3.customDurationMinutes.min ||
    wireMinutes.maximum !== lifecycleDoc.phase3.customDurationMinutes.max) {
  fail('Phase 3 wire duration limits differ from the lifecycle contract.');
}
const usedPhase3Decisions = new Set();
for (const transition of lifecycleDoc.transitions ?? []) {
  if (!lifecycleStates.has(transition.from)) {
    fail(`lifecycle.json invalid "from" state: ${transition.from}`);
  }
  if (!lifecycleStates.has(transition.to)) {
    fail(`lifecycle.json invalid "to" state: ${transition.to}`);
  }
  if (derivedStates.has(transition.from) || derivedStates.has(transition.to)) {
    fail(`Derived expiration status cannot participate in lifecycle transitions: ${transition.from} -> ${transition.to}`);
  }
  if (transition.phase3Decision !== undefined) {
    if (!phase3Decisions.has(transition.phase3Decision)) {
      fail(`Unrecognized Phase 3 decision: ${transition.phase3Decision}`);
    }
    if (!['ACTIVE', 'KEPT_FOREVER', 'EXPIRED', 'AWAITING_USER_REVIEW'].includes(transition.to)) {
      fail(`Phase 3 cannot authorize transition to ${transition.to}`);
    }
    usedPhase3Decisions.add(transition.phase3Decision);
  }
}
for (const decision of phase3Decisions) {
  if (!usedPhase3Decisions.has(decision)) fail(`Unused Phase 3 decision: ${decision}`);
}

// Safety invariant check: ACTIVE -> TRASHED / PERMANENTLY_DELETED must never exist
for (const transition of lifecycleDoc.transitions ?? []) {
  if (
    transition.from === 'ACTIVE' &&
    ['TRASH_PENDING', 'TRASHED', 'PERMANENTLY_DELETED'].includes(transition.to)
  ) {
    fail(`Unsafe transition detected: ${transition.from} -> ${transition.to}`);
  }
}

for (const schema of [syncEventDoc.pushEventSchema, syncEventDoc.pullEventSchema,
  syncEventDoc.observationPushSchema, syncEventDoc.observationPullSchema]) {
  if (typeof schema !== 'string' || !syncDtos[schema.split('/').at(-1)]) fail('sync-event.json must reference a typed event.');
}
if (deviceSignature.requestFields.join('\n') !== 'protocol\nmethod\npath\nquery\ndeviceId\nkeyId\ntimestamp\nnonce\nbodySha256') {
  fail('Device signature canonical field order changed.');
}
if (jobsDoc.backend !== 'POSTGRESQL' || !jobsDoc.requiredFields.includes('idempotencyKey')) {
  fail('jobs.json must define PostgreSQL durable, idempotent jobs.');
}
if (vaultDoc.enabledByDefault !== false || !vaultDoc.invariants.includes('CLIENT_ENCRYPTS_BEFORE_TRANSFER')) {
  fail('vault.json must remain opt-in and client encrypted.');
}
if (notificationsDoc.externalPushRequired !== false || !notificationsDoc.requiredChannels.includes('IN_APP')) {
  fail('notifications.json must require in-app records without external push.');
}

if (!Array.isArray(safetyFixtures.cases) || safetyFixtures.cases.length === 0) {
  fail('lifecycle safety fixtures must contain at least one test case.');
}

// 2. Validate OpenAPI 3.1 skeleton and internal $ref integrity
const openapi = readFileSync(resolve(root, 'packages/contracts/openapi.yaml'), 'utf8');
for (const [, name] of openapi.matchAll(/lifecycle-dtos\.json#\/\$defs\/([A-Za-z0-9_]+)/g)) {
  if (!lifecycleDtos[name]) fail(`Unknown lifecycle DTO: ${name}`);
}
for (const [, name] of openapi.matchAll(/sync-dtos\.json#\/\$defs\/([A-Za-z0-9_]+)/g)) {
  if (!syncDtos[name]) fail(`Unknown device sync DTO: ${name}`);
}
for (const header of syncEventDoc.signatureHeaders) {
  if (!openapi.includes(`name: ${header}`)) fail(`Missing device signature header: ${header}`);
}
if (!openapi.includes('openapi: 3.1.0')) {
  fail('openapi.yaml must declare openapi: 3.1.0');
}
if (!openapi.includes('/cleanup-batches/{id}/confirm:')) {
  fail('openapi.yaml missing /cleanup-batches/{id}/confirm endpoint.');
}
for (const [name, phrase] of [
  ['ConfirmCleanupRequest', 'MOVE_TO_RECOVERABLE_TRASH'],
  ['PermanentlyDeleteCleanupOperationRequest', 'PERMANENTLY_DELETE'],
]) {
  const values = lifecycleDtos[name]?.properties?.confirmationText?.enum;
  if (!openapi.includes(`./lifecycle-dtos.json#/$defs/${name}`) || values?.length !== 1 || values[0] !== phrase) {
    fail(`${name} must require its own explicit confirmation phrase.`);
  }
}

// Verify every $ref '#/components/<section>/<name>' is defined in openapi.yaml
const refRegex = /\$ref:\s*'#\/components\/(parameters|schemas|responses)\/([A-Za-z0-9_]+)'/g;
let match;
const refs = new Set();
while ((match = refRegex.exec(openapi)) !== null) {
  refs.add(`${match[1]}:${match[2]}`);
}
for (const ref of refs) {
  const [section, name] = ref.split(':');
  const defPattern = new RegExp(`^    ${name}:`, 'm');
  if (!defPattern.test(openapi)) {
    fail(`Unresolved OpenAPI $ref: #/components/${section}/${name}`);
  }
}

// Verify unique operationIds
const opIds = new Set();
const opIdRegex = /operationId:\s*([A-Za-z0-9_]+)/g;
while ((match = opIdRegex.exec(openapi)) !== null) {
  const id = match[1];
  if (opIds.has(id)) {
    fail(`Duplicate OpenAPI operationId: ${id}`);
  }
  opIds.add(id);
}

if (!process.exitCode) {
  console.log(
    `[contracts:validate] OK (${opIds.size} operations, ${refs.size} component refs, ${lifecycleStates.size} lifecycle states, ${lifecycleDoc.transitions.length} transitions).`,
  );
}
