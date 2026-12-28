import { generateKeyPairSync } from 'node:crypto';
import { Pool } from 'pg';
import { AuthService } from '@memento/auth';
import { LifecycleStore } from '@memento/scheduler';
import { DeviceStore } from '@memento/devices';
import { buildApp } from '../dist/app.js';
import { loadApiEnv } from '../dist/config/env.js';

// In-process test fixture. One-time codes never leave the test worker and browser.
export async function startFixture() {
  const connectionString = process.env.TEST_WEB_DATABASE_URL;
  if (
    !connectionString ||
    new URL(connectionString).hostname !== '127.0.0.1' ||
    new URL(connectionString).pathname !== '/memento_web_test'
  )
    throw Error('Disposable loopback database required');
  const pool = (role) => new Pool({ connectionString, options: '-c role=' + role });
  const authPool = pool('memento_auth'),
    lifecyclePool = pool('memento_lifecycle');
  const { privateKey, publicKey } = generateKeyPairSync('ed25519');
  let code;
  const auth = new AuthService(authPool, {
    privateKey,
    kid: 'test',
    publicKeys: new Map([['test', publicKey]]),
    issuer: 'local',
    audience: 'test',
    mailbox: {
      async deliver(_user, _purpose, token) {
        code = token;
      },
    },
  });
  const app = buildApp({
    env: loadApiEnv({ NODE_ENV: 'test', LOG_LEVEL: 'fatal' }),
    auth,
    lifecycle: new LifecycleStore(lifecyclePool),
    devices: new DeviceStore(lifecyclePool),
  });
  await app.listen({ host: '127.0.0.1', port: 0 });
  return {
    port: app.server.address().port,
    async expireSessions(email) {
      const result = await authPool.query(
        `UPDATE "AuthSession" SET "expiresAt" = now()
         WHERE "userId" = (SELECT id FROM "User" WHERE email = $1)
           AND "rotatedAt" IS NULL AND "revokedAt" IS NULL`,
        [email],
      );
      if (result.rowCount !== 1) throw Error('Expected one active test session');
    },
    takeCode() {
      const result = code;
      code = undefined;
      return result;
    },
    async close() {
      await app.close();
      await Promise.all([authPool.end(), lifecyclePool.end()]);
    },
  };
}
