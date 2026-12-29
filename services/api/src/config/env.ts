import { z } from 'zod';

const booleanString = z
  .enum(['true', 'false'])
  .default('false')
  .transform((v) => v === 'true');

export const apiEnvSchema = z.object({
  NODE_ENV: z.enum(['development', 'test', 'production']).default('development'),
  APP_ENV: z.enum(['local', 'dev', 'staging', 'prod']).default('local'),
  LOG_LEVEL: z.enum(['fatal', 'error', 'warn', 'info', 'debug', 'trace']).default('info'),
  API_HOST: z.string().min(1).default('0.0.0.0'),
  API_PORT: z.coerce.number().int().min(1).max(65535).default(3001),
  DATABASE_URL: z.string().optional(),
  AUTH_ISSUER: z.string().refine((value) => URL.canParse(value)).optional(),
  AUTH_AUDIENCE: z.string().min(1).optional(),
  AUTH_SIGNING_KEY_FILE: z.string().optional(),
  AUTH_EMAIL_DELIVERY: z.enum(['local-file', 'disabled']).default('disabled'),
  AUTH_LOCAL_MAILBOX_DIR: z.string().optional(),
  JOB_POLL_INTERVAL_MS: z.coerce.number().min(1000).refine(Number.isInteger).default(5000),
  VAULT_STORAGE_ROOT: z.string().optional(),
  FEATURE_VAULT_ENABLED: booleanString,
  FEATURE_REMOTE_CLEANUP_COMMANDS_ENABLED: booleanString,
  FEATURE_BROWSER_PUSH_ENABLED: booleanString,
  FEATURE_EXPERIMENTAL_HEURISTICS_ENABLED: booleanString,
});

export type ApiEnv = z.infer<typeof apiEnvSchema>;

export function loadApiEnv(raw: NodeJS.ProcessEnv = process.env): ApiEnv {
  return apiEnvSchema.parse(raw);
}
