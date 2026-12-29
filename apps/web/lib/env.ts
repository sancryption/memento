import { z } from 'zod';

const webEnvSchema = z.object({
  NEXT_PUBLIC_API_BASE_URL: z.string().refine((value) => URL.canParse(value)).default('http://localhost:3001/v1'),
  NEXT_PUBLIC_APP_ENV: z.enum(['local', 'dev', 'staging', 'prod']).default('local'),
});

export type WebEnv = z.infer<typeof webEnvSchema>;

export function getWebEnv(): WebEnv {
  return webEnvSchema.parse({
    NEXT_PUBLIC_API_BASE_URL: process.env.NEXT_PUBLIC_API_BASE_URL,
    NEXT_PUBLIC_APP_ENV: process.env.NEXT_PUBLIC_APP_ENV,
  });
}
