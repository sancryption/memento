import { loadApiEnv } from './config/env.js';
import { buildApp } from './app.js';

async function main(): Promise<void> {
  const env = loadApiEnv();
  const app = buildApp({ env });

  const shutdown = async (signal: string) => {
    app.log.info({ signal }, 'Shutting down Memento API gracefully');
    await app.close();
    process.exit(0);
  };

  process.once('SIGINT', () => void shutdown('SIGINT'));
  process.once('SIGTERM', () => void shutdown('SIGTERM'));

  await app.listen({ host: env.API_HOST, port: env.API_PORT });
}

main().catch((err) => {
  console.error('Failed to start Memento API:', err);
  process.exit(1);
});
