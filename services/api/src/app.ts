import Fastify, { type FastifyInstance } from 'fastify';
import type { AuthService } from '@memento/auth';
import type { LifecycleStore } from '@memento/scheduler';
import { registerAuthRoutes } from './auth-routes.js';
import { registerLifecycleRoutes } from './lifecycle-routes.js';
import { registerDeviceRoutes } from './device-routes.js';
import type { CommandStore, DeviceStore } from '@memento/devices';
import type { SyncStore } from '@memento/sync';
import { randomUUID } from 'node:crypto';
import type { ApiEnv } from './config/env.js';

export interface ReadinessCheckResult {
  readonly status: 'ready' | 'not_ready';
  readonly dependencies: {
    readonly database: 'configured' | 'unconfigured' | 'unreachable';
    readonly jobs: 'not_implemented' | 'ready' | 'unreachable';
    readonly auth: 'not_implemented' | 'ready';
  };
}

export interface BuildAppOptions {
  readonly env: ApiEnv;
  readonly auth?: AuthService;
  readonly lifecycle?: LifecycleStore;
  readonly devices?: DeviceStore;
  readonly sync?: SyncStore;
  readonly commands?: CommandStore;
  readonly checkReadiness?: () => Promise<ReadinessCheckResult>;
}

const defaultReadinessCheck = (env: ApiEnv) => async (): Promise<ReadinessCheckResult> => {
  const databaseConfigured = Boolean(env.DATABASE_URL && env.DATABASE_URL.trim().length > 0);
  // A configured URL is not proof of a reachable database or implemented worker/auth.

  return {
    status: 'not_ready',
    dependencies: {
      database: databaseConfigured ? 'configured' : 'unconfigured',
      jobs: 'not_implemented',
      auth: 'not_implemented',
    },
  };
};

export function buildApp(options: BuildAppOptions): FastifyInstance {
  const { env } = options;
  const checkReadiness = options.checkReadiness ?? defaultReadinessCheck(env);

  const app = Fastify({
    bodyLimit: 8192,
    disableRequestLogging: true,
    genReqId: (req) => {
      const incoming = req.headers['x-request-id'];
      if (typeof incoming === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(incoming)) {
        return incoming.trim();
      }
      return randomUUID();
    },
    logger: {
      level: env.LOG_LEVEL,
      redact: {
        paths: [
          'req.headers.authorization',
          'req.headers.cookie',
          'res.headers.set-cookie',
          'body.password',
          'body.newPassword',
          'body.token',
          'req.headers["x-memento-signature"]',
          'body.displayName',
          'body.locatorCiphertext',
          'body.payloadCiphertext',
        ],
        censor: '[REDACTED]',
      },
    },
  });

  app.addHook('onSend', async (request, reply, payload) => {
    reply.header('x-request-id', request.id);
    return payload;
  });

  app.setErrorHandler((error, request, reply) => {
    request.log.error({ requestId: request.id }, 'Unhandled API error');
    reply.status(500).send({
      error: {
        code: 'INTERNAL_ERROR',
        message: 'An unexpected error occurred.',
      },
      requestId: request.id,
    });
  });

  app.get('/health', async (request) => {
    return {
      data: {
        status: 'ok',
        service: '@memento/api',
        environment: env.APP_ENV,
        flags: {
          vaultEnabled: env.FEATURE_VAULT_ENABLED,
          remoteCleanupCommandsEnabled: env.FEATURE_REMOTE_CLEANUP_COMMANDS_ENABLED,
          browserPushEnabled: env.FEATURE_BROWSER_PUSH_ENABLED,
          experimentalHeuristicsEnabled: env.FEATURE_EXPERIMENTAL_HEURISTICS_ENABLED,
        },
      },
      requestId: request.id,
      meta: {},
    };
  });

  app.get('/ready', async (request, reply) => {
    const result = await checkReadiness();
    const statusCode = result.status === 'ready' ? 200 : 503;
    return reply.status(statusCode).send({
      data: result,
      requestId: request.id,
      meta: {},
    });
  });

  if (options.auth) registerAuthRoutes(app, options.auth, process.env.AUTH_ALLOWED_ORIGIN ?? 'http://localhost:3000', process.env.AUTH_ALLOW_LOOPBACK_HTTP !== 'true');
  if (options.auth && options.lifecycle) {
    registerLifecycleRoutes(app, options.auth, options.lifecycle, process.env.AUTH_ALLOWED_ORIGIN ?? 'http://localhost:3000');
  }
  if (options.auth && options.devices) {
    registerDeviceRoutes(app, options.auth, options.devices, process.env.AUTH_ALLOWED_ORIGIN ?? 'http://localhost:3000', options.sync, options.commands);
  }
  app.all('/v1/*', async (request, reply) => {
    return reply.status(501).send({
      error: {
        code: 'NOT_IMPLEMENTED',
        message: 'This endpoint is unavailable.',
      },
      requestId: request.id,
    });
  });

  return app;
}
