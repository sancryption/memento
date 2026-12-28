import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';

const checkMode = process.argv.includes('--check');
const root = process.cwd();
// Git checkouts can contain CRLF even when the committed contracts use LF.
// Hash canonical text so the contract identity is independent of the host OS.
const readContract = (path) => readFileSync(resolve(root, path), 'utf8').replace(/\r\n/g, '\n');

const enumsRaw = readContract('packages/contracts/schemas/enums.json');
const openapiRaw = readContract('packages/contracts/openapi.yaml');
const jobsRaw = readContract('packages/contracts/jobs.json');
const vaultRaw = readContract('packages/contracts/vault.json');
const notificationsRaw = readContract('packages/contracts/notifications.json');
const deviceProtocolRaw = readContract('packages/contracts/events/device-signature-v1.json');
const syncEventRaw = readContract('packages/contracts/events/sync-event.json');
const deviceProtocol = JSON.parse(deviceProtocolRaw);
const enumsDoc = JSON.parse(enumsRaw);
const authRaw = readContract('packages/contracts/auth-dtos.json');
const lifecycleRaw = readContract('packages/contracts/lifecycle.json');
const lifecycleDtosRaw = readContract('packages/contracts/lifecycle-dtos.json');
const syncDtosRaw = readContract('packages/contracts/sync-dtos.json');
const lifecycleDefinitions = { ...JSON.parse(lifecycleDtosRaw).$defs, ...JSON.parse(syncDtosRaw).$defs };
const primitiveTypes = {
  ts: { integer: 'number', boolean: 'boolean', string: 'string' },
  cs: { integer: 'int', boolean: 'bool', string: 'string' },
  kt: { integer: 'Int', boolean: 'Boolean', string: 'String' },
};

function lifecycleType(property, language) {
  const type = Array.isArray(property.type) ? property.type[0] : property.type;
  if (type === 'array') {
    const item = lifecycleType(property.items, language);
    return language === 'kt' ? `List<${item}>` : `${item}[]`;
  }
  if (property.$ref) return property.$ref.split('/').at(-1);
  if (language === 'ts' && property.enum) {
    return property.enum.filter((value) => value !== null).map((value) => JSON.stringify(value)).join(' | ');
  }
  return primitiveTypes[language][type];
}

function lifecycleDtos(language) {
  return Object.entries(lifecycleDefinitions).map(([name, definition]) => {
    const properties = Object.entries(definition.properties);
    if (language === 'cs') {
      properties.sort(([left], [right]) => Number(definition.required.includes(right)) - Number(definition.required.includes(left)));
    }
    const fields = properties.map(([key, property]) => {
      const optional = !definition.required.includes(key);
      const nullable = property.type?.includes('null') === true;
      const type = lifecycleType(property, language);
      if (language === 'ts') return `  readonly ${key}${optional ? '?' : ''}: ${type}${nullable ? ' | null' : ''};`;
      const nativeType = type + (optional || nullable ? '?' : '');
      return language === 'cs'
        ? `    ${nativeType} ${key === 'event' ? '@event' : key}${optional ? ' = null' : ''}`
        : `    val ${key}: ${nativeType}${optional ? ' = null' : ''}`;
    });
    if (language === 'ts') return `export interface ${name} {\n${fields.join('\n')}\n}`;
    return language === 'cs'
      ? `public sealed record ${name}(\n${fields.join(',\n')}\n);`
      : `data class ${name}(\n${fields.join(',\n')}\n)`;
  }).join('\n\n');
}
const authSchemas = JSON.parse(authRaw).schemas;
const authOperations = JSON.parse(authRaw).operations;
const sessionEndpoints = JSON.parse(authRaw).sessionEndpoints;
const tsClient = `export class MementoAuthClient {
  constructor(private readonly baseUrl: string, private readonly fetcher: typeof fetch = fetch) {}
  private async request<T>(path: string, body: unknown, accessToken?: string, idempotencyKey?: string, method = 'POST'): Promise<T> {
    const response = await this.fetcher(this.baseUrl + '/auth/' + path, { method, credentials: 'include', headers: { ...(body === undefined ? {} : { 'Content-Type': 'application/json' }), ...(idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {}), ...(accessToken ? { Authorization: 'Bearer ' + accessToken } : {}) }, ...(body === undefined ? {} : { body: JSON.stringify(body) }) });
    if (!response.ok) throw new Error('AUTH_REQUEST_REJECTED_' + response.status);
    return response.status === 204 ? undefined as T : await response.json() as T;
  }
${Object.entries(authOperations).map(([name, op]) => `  ${name}(${op.request ? `body: ${op.request}, ` : ''}accessToken?: string, idempotencyKey: string = crypto.randomUUID()): Promise<${op.response ?? 'void'}> { return this.request('${op.path}', ${op.request ? 'body' : 'undefined'}, accessToken, idempotencyKey); }`).join('\n')}
  listAuthSessions(accessToken: string): Promise<SessionListDto> { return this.request('${sessionEndpoints.list}', undefined, accessToken, undefined, 'GET'); }
  revokeAuthSession(id: string, accessToken: string, idempotencyKey = crypto.randomUUID()): Promise<void> { return this.request('${sessionEndpoints.revoke}'.replace('{id}', encodeURIComponent(id)), undefined, accessToken, idempotencyKey); }
}`;
const csClient = `public interface IMementoAuthTransport { System.Threading.Tasks.Task<T> Post<T>(string path, object? body, string? accessToken, string idempotencyKey); System.Threading.Tasks.Task<T> Get<T>(string path, string accessToken); }
public sealed class MementoAuthClient(IMementoAuthTransport transport) {
${Object.entries(authOperations).map(([name, op]) => `    public System.Threading.Tasks.Task<${op.response ?? 'object?'}> ${name}(${op.request ? `${op.request} body, ` : ''}string? accessToken = null, string? idempotencyKey = null) => transport.Post<${op.response ?? 'object?'}>("/auth/${op.path}", ${op.request ? 'body' : 'null'}, accessToken, idempotencyKey ?? System.Guid.NewGuid().ToString());`).join('\n')}
    public System.Threading.Tasks.Task<SessionListDto> listAuthSessions(string accessToken) => transport.Get<SessionListDto>("/auth/${sessionEndpoints.list}", accessToken);
    public System.Threading.Tasks.Task<object?> revokeAuthSession(string id, string accessToken, string idempotencyKey) => transport.Post<object?>("/auth/${sessionEndpoints.revoke}".Replace("{id}", System.Uri.EscapeDataString(id)), null, accessToken, idempotencyKey);
}`;
const ktClient = `interface MementoAuthTransport { suspend fun <T> post(path: String, body: Any?, accessToken: String?, idempotencyKey: String, responseType: Class<T>): T; suspend fun <T> get(path: String, accessToken: String, responseType: Class<T>): T }
class MementoAuthClient(private val transport: MementoAuthTransport) {
${Object.entries(authOperations).map(([name, op]) => `    suspend fun ${name}(${op.request ? `body: ${op.request}, ` : ''}accessToken: String? = null, idempotencyKey: String = java.util.UUID.randomUUID().toString()): ${op.response ?? 'Unit'} = transport.post("/auth/${op.path}", ${op.request ? 'body' : 'null'}, accessToken, idempotencyKey, ${op.response ?? 'Unit'}::class.java)`).join('\n')}
    suspend fun listAuthSessions(accessToken: String): SessionListDto = transport.get("/auth/${sessionEndpoints.list}", accessToken, SessionListDto::class.java)
    suspend fun revokeAuthSession(id: String, accessToken: String, idempotencyKey: String): Unit = transport.post("/auth/${sessionEndpoints.revoke}".replace("{id}", java.net.URLEncoder.encode(id, "UTF-8")), null, accessToken, idempotencyKey, Unit::class.java)
}`;
const tsDtos = Object.entries(authSchemas).map(([name, fields]) => `export interface ${name} {\n${Object.entries(fields).map(([field, type]) => `  readonly ${field}: ${type === 'string?' ? 'string | null' : type};`).join('\n')}\n}`).join('\n\n');
const csDtos = Object.entries(authSchemas).map(([name, fields]) => `public sealed record ${name}(\n${Object.entries(fields).map(([field, type]) => `    ${type === 'boolean' ? 'bool' : type === 'string?' ? 'string?' : type === 'SessionDto[]' ? 'SessionDto[]' : 'string'} ${field}`).join(',\n')}\n);`).join('\n\n');
const ktDtos = Object.entries(authSchemas).map(([name, fields]) => `data class ${name}(\n${Object.entries(fields).map(([field, type]) => `    val ${field}: ${type === 'boolean' ? 'Boolean' : type === 'string?' ? 'String?' : type === 'SessionDto[]' ? 'List<SessionDto>' : 'String'}`).join(',\n')}\n)`).join('\n\n');

const contractHash = createHash('sha256')
  .update(enumsRaw)
  .update(openapiRaw)
  .update(jobsRaw)
  .update(vaultRaw)
  .update(notificationsRaw)
  .update(authRaw)
  .update(lifecycleRaw)
  .update(lifecycleDtosRaw)
  .update(deviceProtocolRaw)
  .update(syncEventRaw)
  .update(syncDtosRaw)
  .digest('hex')
  .slice(0, 16);

const opIds = [];
const opIdRegex = /operationId:\s*([A-Za-z0-9_]+)/g;
let m;
while ((m = opIdRegex.exec(openapiRaw)) !== null) {
  opIds.push(m[1]);
}

function toPascal(s) {
  return s
    .toLowerCase()
    .split('_')
    .map((p) => p.charAt(0).toUpperCase() + p.slice(1))
    .join('');
}

// TypeScript client contract file
const tsEnums = Object.entries(enumsDoc.enums)
  .map(([name, values]) => {
    const union = values.map((v) => `'${v}'`).join(' | ');
    return `export type ${name} = ${union};`;
  })
  .join('\n\n');

const tsOps = opIds.map((id) => `  '${id}',`).join('\n');
const tsContent = `// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: ${contractHash}

${tsEnums}
${tsDtos}
${lifecycleDtos('ts')}
${tsClient}

export const MEMENTO_DEVICE_SIGNATURE_PROTOCOL = ${JSON.stringify(deviceProtocol.id)};
export const MEMENTO_DEVICE_CLOCK_SKEW_MS = ${deviceProtocol.clockSkewMs};

export const MEMENTO_API_OPERATIONS = [
${tsOps}
] as const;

export type MementoApiOperationId = (typeof MEMENTO_API_OPERATIONS)[number];

export interface MementoGeneratedClientConfig {
  readonly baseUrl: string;
}
`;

// Kotlin client contract file
const ktEnums = Object.entries(enumsDoc.enums)
  .map(([name, values]) => {
    const entries = values.map((v) => `    ${v},`).join('\n');
    return `enum class ${name} {\n${entries}\n}`;
  })
  .join('\n\n');

const ktContent = `// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: ${contractHash}
package com.memento.generated

${ktEnums}
${ktDtos}
${lifecycleDtos('kt')}
${ktClient}

object MementoApiContract {
    const val CONTRACT_HASH = "${contractHash}"
    const val DEVICE_SIGNATURE_PROTOCOL = "${deviceProtocol.id}"
    const val DEVICE_CLOCK_SKEW_MS = ${deviceProtocol.clockSkewMs}
    val OPERATIONS: List<String> = listOf(
${opIds.map((id) => `        "${id}",`).join('\n')}
    )
}
`;

// C# client contract file
const csEnums = Object.entries(enumsDoc.enums)
  .map(([name, values]) => {
    const entries = values.map((v) => `    ${toPascal(v)},`).join('\n');
    return `public enum ${name}\n{\n${entries}\n}`;
  })
  .join('\n\n');

const csContent = `// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: ${contractHash}
namespace Memento.Generated;

${csEnums}
${csDtos}
${lifecycleDtos('cs')}
${csClient}

public static class MementoApiContract
{
    public const string ContractHash = "${contractHash}";
    public const string DeviceSignatureProtocol = "${deviceProtocol.id}";
    public const int DeviceClockSkewMs = ${deviceProtocol.clockSkewMs};
    public static readonly string[] Operations =
    [
${opIds.map((id) => `        "${id}",`).join('\n')}
    ];
}
`;

const outputs = [
  ['packages/generated-clients/typescript/index.ts', tsContent],
  ['packages/generated-clients/typescript/device-sync.d.mts', `// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.\n// Contract hash: ${contractHash}\n\n${lifecycleDtos('ts')}\n`],
  ['packages/generated-clients/kotlin/MementoApiContract.kt', ktContent],
  ['packages/generated-clients/csharp/MementoApiContract.cs', csContent],
];

let drifted = false;
for (const [relPath, generated] of outputs) {
  const expected = generated.replace(/\r\n/g, '\n');
  const fullPath = resolve(root, relPath);
  if (checkMode) {
    if (!existsSync(fullPath)) {
      console.error(`[clients:check-drift] MISSING: ${relPath}`);
      drifted = true;
      continue;
    }
    const actual = readFileSync(fullPath, 'utf8');
    if (actual !== expected) {
      console.error(`[clients:check-drift] DRIFT DETECTED: ${relPath}`);
      drifted = true;
    }
  } else {
    mkdirSync(dirname(fullPath), { recursive: true });
    writeFileSync(fullPath, expected, 'utf8');
    console.log(`[clients:generate] Wrote ${relPath} (hash ${contractHash})`);
  }
}

if (checkMode) {
  if (drifted) {
    console.error('[clients:check-drift] Run "pnpm clients:generate" to sync generated clients.');
    process.exit(1);
  }
  console.log(`[clients:check-drift] OK (all clients match contract hash ${contractHash}).`);
}
