import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';

const checkMode = process.argv.includes('--check');
const root = process.cwd();

const enumsRaw = readFileSync(resolve(root, 'packages/contracts/schemas/enums.json'), 'utf8');
const openapiRaw = readFileSync(resolve(root, 'packages/contracts/openapi.yaml'), 'utf8');
const jobsRaw = readFileSync(resolve(root, 'packages/contracts/jobs.json'), 'utf8');
const vaultRaw = readFileSync(resolve(root, 'packages/contracts/vault.json'), 'utf8');
const notificationsRaw = readFileSync(resolve(root, 'packages/contracts/notifications.json'), 'utf8');
const enumsDoc = JSON.parse(enumsRaw);

const contractHash = createHash('sha256')
  .update(enumsRaw)
  .update(openapiRaw)
  .update(jobsRaw)
  .update(vaultRaw)
  .update(notificationsRaw)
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

object MementoApiContract {
    const val CONTRACT_HASH = "${contractHash}"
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

public static class MementoApiContract
{
    public const string ContractHash = "${contractHash}";
    public static readonly string[] Operations =
    [
${opIds.map((id) => `        "${id}",`).join('\n')}
    ];
}
`;

const outputs = [
  ['packages/generated-clients/typescript/index.ts', tsContent],
  ['packages/generated-clients/kotlin/MementoApiContract.kt', ktContent],
  ['packages/generated-clients/csharp/MementoApiContract.cs', csContent],
];

let drifted = false;
for (const [relPath, expected] of outputs) {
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
