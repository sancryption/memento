import { loadApiEnv } from './config/env.js';
import { buildApp } from './app.js';
import { createLocalAuth } from './auth-runtime.js';
import { Pool } from 'pg';
import { LifecycleStore } from '@memento/scheduler';
import { CommandStore, DeviceStore } from '@memento/devices';
import { SyncCursor, SyncStore } from '@memento/sync';
import { createPrivateKey, createPublicKey, hkdfSync } from 'node:crypto';
import { readFileSync } from 'node:fs';

async function main(): Promise<void> {
  const env = loadApiEnv();
  const auth = createLocalAuth();
  const role=(await auth.pool.query("SELECT rolsuper OR rolbypassrls AS unsafe, pg_has_role(current_user,'memento_auth','member') AS authorized FROM pg_roles WHERE rolname=current_user")).rows[0];
  if(!role||role.unsafe||!role.authorized){await auth.pool.end();throw new Error('UNSAFE_AUTH_DATABASE_ROLE');}
  const connectionString = process.env.LIFECYCLE_DATABASE_URL;
  if (!connectionString) throw new Error('LIFECYCLE_DATABASE_URL_REQUIRED');
  const lifecyclePool = new Pool({ connectionString, max: 10, statement_timeout: 10000, connectionTimeoutMillis: 5000 });
  const lifecycleRole = (await lifecyclePool.query(`
    SELECT rolsuper OR rolbypassrls OR rolcreaterole OR rolcreatedb
      OR pg_has_role(current_user,'memento_auth','member')
      OR pg_has_role(current_user,'memento_worker','member')
      OR pg_has_role(current_user,'memento_tenant','member') AS unsafe,
      pg_has_role(current_user,'memento_lifecycle','member') AS authorized
    FROM pg_roles WHERE rolname=current_user
  `)).rows[0];
  if (!lifecycleRole || lifecycleRole.unsafe || !lifecycleRole.authorized) throw new Error('UNSAFE_LIFECYCLE_DATABASE_ROLE');
  const lifecycle = new LifecycleStore(lifecyclePool);
  const devices = new DeviceStore(lifecyclePool);
  const authKeyFile = process.env.AUTH_SIGNING_KEY_FILE;
  if (!authKeyFile) throw new Error('AUTH_SIGNING_KEY_FILE_REQUIRED');
  const signingKey = createPrivateKey(readFileSync(authKeyFile));
  const seed = signingKey.export({ format: 'der', type: 'pkcs8' });
  const cursorKey = Buffer.from(hkdfSync('sha256', seed, Buffer.alloc(0), 'memento-sync-cursor-v1', 32));
  const sync = new SyncStore(lifecycle, new SyncCursor(cursorKey));
  const commandKeyId = process.env.AUTH_KEY_ID;
  const commands = env.FEATURE_REMOTE_CLEANUP_COMMANDS_ENABLED && commandKeyId
    ? { commands: new CommandStore(commandKeyId, createPublicKey(signingKey)) } : {};
  const app = buildApp({ env, auth, lifecycle, devices, sync, ...commands, checkReadiness: async () => {
    try {
      await auth.pool.query('SELECT id FROM "AuthSession" LIMIT 1');
      await lifecyclePool.query('SELECT "expiresAt" FROM "LifecycleDecisionReceipt" LIMIT 1');
      await lifecyclePool.query('SELECT "expiresAt" FROM "DeviceRegistrationChallenge" LIMIT 1');
      const worker = await fetch('http://worker:3002/ready', { signal: AbortSignal.timeout(2000) });
      return { status: worker.ok ? 'ready' : 'not_ready', dependencies: { database: 'configured', auth: 'ready', jobs: worker.ok ? 'ready' : 'unreachable' } };
    } catch { return { status: 'not_ready', dependencies: { database: 'unreachable', auth: 'ready', jobs: 'unreachable' } }; }
  } });
  app.addHook('onClose', async () => { await Promise.all([auth.pool.end(), lifecyclePool.end()]); });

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
