import Fastify, { type FastifyInstance } from 'fastify';
import { randomUUID } from 'node:crypto';
import type { ApiEnv } from './config/env.js';

export interface ReadinessCheckResult {
  readonly status: 'ready' | 'not_ready';
  readonly dependencies: {
    readonly database: 'configured' | 'unconfigured' | 'unreachable';
    readonly queue: 'configured' | 'unconfigured' | 'unreachable';
    readonly auth: 'configured' | 'unconfigured';
  };
}

export interface BuildAppOptions {
  readonly env: ApiEnv;
  readonly checkReadiness?: () => Promise<ReadinessCheckResult>;
}

const defaultReadinessCheck = (env: ApiEnv) => async (): Promise<ReadinessCheckResult> => {
  const databaseConfigured = Boolean(env.DATABASE_URL && env.DATABASE_URL.trim().length > 0);
  const queueConfigured = Boolean(
    env.SQS_EXPIRATION_QUEUE_URL && env.SQS_EXPIRATION_QUEUE_URL.trim().length > 0,
  );
  const authConfigured = Boolean(
    env.COGNITO_USER_POOL_ID && env.COGNITO_APP_CLIENT_ID,
  );

  const ready = databaseConfigured && queueConfigured;

  return {
    status: ready ? 'ready' : 'not_ready',
    dependencies: {
      database: databaseConfigured ? 'configured' : 'unconfigured',
      queue: queueConfigured ? 'configured' : 'unconfigured',
      auth: authConfigured ? 'configured' : 'unconfigured',
    },
  };
};

export function buildApp(options: BuildAppOptions): FastifyInstance {
  const { env } = options;
  const checkReadiness = options.checkReadiness ?? defaultReadinessCheck(env);

  const app = Fastify({
    genReqId: (req) => {
      const incoming = req.headers['x-request-id'];
      if (typeof incoming === 'string' && incoming.trim().length > 0) {
        return incoming.trim();
      }
      return randomUUID();
    },
    logger: {
      level: env.LOG_LEVEL,
      redact: {
        paths: [
          'req.headers.authorization',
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
    request.log.error({ err: error, requestId: request.id }, 'Unhandled API error');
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

  // Protected /v1 routes fail closed during Phase 1 while Cognito JWT verification
  // is implemented in Phase 2 (BE-002).
  app.all('/v1/*', async (request, reply) => {
    return reply.status(501).send({
      error: {
        code: 'NOT_IMPLEMENTED',
        message: 'Authentication and /v1 endpoints are not yet enabled in Phase 1.',
      },
      requestId: request.id,
    });
  });

  return app;
}
