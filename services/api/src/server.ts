import { loadApiEnv } from './config/env.js';
import { buildApp } from './app.js';
import { createLocalAuth } from './auth-runtime.js';

async function main(): Promise<void> {
  const env = loadApiEnv();
  const auth = createLocalAuth();
  const role=(await auth.pool.query("SELECT rolsuper OR rolbypassrls AS unsafe, pg_has_role(current_user,'memento_auth','member') AS authorized FROM pg_roles WHERE rolname=current_user")).rows[0];
  if(!role||role.unsafe||!role.authorized){await auth.pool.end();throw new Error('UNSAFE_AUTH_DATABASE_ROLE');}
  const app = buildApp({ env, auth, checkReadiness: async () => {
    try {
      await auth.pool.query('SELECT id FROM "AuthSession" LIMIT 1');
      const worker = await fetch('http://worker:3002/ready', { signal: AbortSignal.timeout(2000) });
      return { status: worker.ok ? 'ready' : 'not_ready', dependencies: { database: 'configured', auth: 'ready', jobs: worker.ok ? 'ready' : 'unreachable' } };
    } catch { return { status: 'not_ready', dependencies: { database: 'unreachable', auth: 'ready', jobs: 'unreachable' } }; }
  } });
  app.addHook('onClose', async () => { await auth.pool.end(); });

  const shutdown = async (signal: string) => {
    app.log.info({ signal }, 'Shutting down Memento API gracefully');
    await app.close();
    process.exit(0);
  };

  process.once('SIGINT', () => void shutdown('SIGINT'));
  process.once('SIGTERM', () => void shutdown('SIGTERM'));

  await app.listen({ host: env.API_HOST, port: env.API_PORT });
}

main().catch(() => {
  console.error('Failed to start Memento API. Check local configuration and database readiness.');
  process.exit(1);
});
