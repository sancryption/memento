import type { FastifyInstance, FastifyReply, FastifyRequest } from 'fastify';
import type { AuthService } from '@memento/auth';
import { LifecycleError, type LifecycleStore, type ExpirationChoice } from '@memento/scheduler';
import { z } from 'zod';

const version = z.number().int().min(1).max(2_147_483_647);
const itemParams = z.object({ id: z.string().uuid() }).strict();
const pagination = z.object({ cursor: z.string().uuid().optional() }).strict();
const keep = z.object({ expectedVersion: version }).strict();
const schedule = keep.extend({
  preset: z.enum(['1_HOUR', '3_HOURS', 'TONIGHT', 'TOMORROW', '7_DAYS', '30_DAYS', 'CUSTOM']),
  decisionTimezone: z.string().min(1).max(128),
  durationMinutes: z.number().int().min(1).max(525_600).optional(),
  expiresAt: z.string().max(40).optional(),
  localDateTime: z.string().max(26).optional(),
});
const key = z.string().regex(/^[\x21-\x7e]{1,128}$/);
const errors: ReadonlyMap<string, number> = new Map([
  ['INVALID_REQUEST', 400], ['INVALID_DATE', 400], ['NONEXISTENT_LOCAL_TIME', 400],
  ['AUTH_REQUIRED', 401], ['ORIGIN_DENIED', 403], ['ACCOUNT_SESSION_REQUIRED', 403], ['NOT_FOUND', 404],
  ['IDEMPOTENCY_CONFLICT', 409], ['STALE_VERSION', 409], ['INVALID_TRANSITION', 409],
  ['INVALID_VERSION', 409], ['CLEANUP_CONFIRMED', 409], ['ALREADY_ELIGIBLE', 409],
]);

function failure(request: FastifyRequest, reply: FastifyReply, code: string) {
  const status = errors.get(code);
  return reply.code(status ?? 503).send({
    error: { code: status ? code : 'LIFECYCLE_UNAVAILABLE', message: 'Lifecycle request could not be completed.' },
    requestId: request.id,
  });
}

export function registerLifecycleRoutes(
  app: FastifyInstance, auth: AuthService, store: LifecycleStore, allowedOrigin: string,
): void {
  async function authorizedUser(request: FastifyRequest, reply: FastifyReply): Promise<string | undefined> {
    reply.header('Cache-Control', 'no-store');
    if (request.headers.origin && request.headers.origin !== allowedOrigin) {
      failure(request, reply, 'ORIGIN_DENIED');
      return;
    }
    if (request.headers.origin === allowedOrigin) {
      reply.header('Access-Control-Allow-Origin', allowedOrigin).header('Vary', 'Origin');
    }
    const token = request.headers.authorization?.match(/^Bearer (\S+)$/i)?.[1];
    if (!token) {
      failure(request, reply, 'AUTH_REQUIRED');
      return;
    }
    try {
      const session = await auth.authenticate(token);
      if (session.deviceId) {
        failure(request, reply, 'ACCOUNT_SESSION_REQUIRED');
        return;
      }
      return session.userId;
    } catch (error) {
      const authFailure = error instanceof Error && ['INVALID_ACCESS_TOKEN', 'SESSION_REVOKED'].includes(error.message);
      failure(request, reply, authFailure ? 'AUTH_REQUIRED' : 'LIFECYCLE_UNAVAILABLE');
    }
  }

  function preflight(method: string) {
    return async (request: FastifyRequest, reply: FastifyReply) => {
      if (request.headers.origin !== allowedOrigin) return failure(request, reply, 'ORIGIN_DENIED');
      return reply.header('Access-Control-Allow-Origin', allowedOrigin).header('Vary', 'Origin')
        .header('Access-Control-Allow-Methods', `${method}, OPTIONS`)
        .header('Access-Control-Allow-Headers', 'Content-Type, Authorization, Idempotency-Key')
        .code(204).send();
    };
  }

  function handleFailure(error: unknown, request: FastifyRequest, reply: FastifyReply) {
    const code = error instanceof z.ZodError ? 'INVALID_REQUEST'
      : error instanceof LifecycleError ? error.code : 'LIFECYCLE_UNAVAILABLE';
    if (code === 'LIFECYCLE_UNAVAILABLE') request.log.error({ requestId: request.id }, 'Lifecycle transaction unavailable');
    return failure(request, reply, code);
  }

  const routes = [
    { method: 'PATCH', url: '/v1/media/:id/expiration', action: 'schedule' },
    { method: 'POST', url: '/v1/media/:id/extend', action: 'extend' },
    { method: 'POST', url: '/v1/media/:id/keep-forever', action: 'keep' },
  ] as const;
  for (const { method, url, action } of routes) {
    app.options(url, preflight(method));
    app.route({
      method, url,
      async handler(request, reply) {
        const userId = await authorizedUser(request, reply);
        if (!userId) return reply;
        try {
          const itemId = itemParams.parse(request.params).id.toLowerCase();
          const idempotencyKey = key.parse(request.headers['idempotency-key']);
          const parsed = action === 'keep' ? undefined : schedule.parse(request.body);
          const expectedVersion = parsed?.expectedVersion ?? keep.parse(request.body).expectedVersion;
          let choice: ExpirationChoice | undefined;
          if (parsed) {
            choice = {
              preset: parsed.preset,
              decisionTimezone: parsed.decisionTimezone,
              ...(parsed.durationMinutes === undefined ? {} : { durationMinutes: parsed.durationMinutes }),
              ...(parsed.expiresAt === undefined ? {} : { expiresAt: parsed.expiresAt }),
              ...(parsed.localDateTime === undefined ? {} : { localDateTime: parsed.localDateTime }),
            };
          }
          const result = await store.decide(userId, {
            itemId, expectedVersion, idempotencyKey, requestId: request.id, action, ...(choice ? { choice } : {}),
          });
          return { data: result, requestId: request.id };
        } catch (error) {
          return handleFailure(error, request, reply);
        }
      },
    });
  }
  for (const path of ['/v1/media', '/v1/history','/v1/calendar']) {
    app.options(path, preflight('GET'));
    app.get(path, async (request, reply) => {
      const userId = await authorizedUser(request, reply);
      if (!userId) return reply;
      try {
        if (path === '/v1/history') {
          const query = pagination.extend({source:z.enum(['audit','sync']).optional()}).parse(request.query);
          const data = query.source === 'audit'
            ? await store.auditHistory(userId,query.cursor ?? null)
            : await store.projection(userId,query.cursor ?? null,true);
          return {data,requestId:request.id};
        }
        const calendar = path==='/v1/calendar' ? pagination.extend({from:z.string().date().optional(),to:z.string().date().optional()}).parse(request.query) : undefined;
        if(calendar?.from && calendar.to && calendar.from>calendar.to) throw new LifecycleError('INVALID_DATE');
        const { cursor } = calendar ?? pagination.parse(request.query);
        return { data: await store.projection(userId, cursor ?? null, false,calendar), requestId: request.id };
      } catch (error) {
        return handleFailure(error, request, reply);
      }
    });
  }

  const itemPath = '/v1/media/:id';
  app.options(itemPath, preflight('GET'));
  app.get(itemPath, async (request, reply) => {
    const userId = await authorizedUser(request, reply);
    if (!userId) return reply;
    try {
      const itemId = itemParams.parse(request.params).id.toLowerCase();
      return { data: await store.readItem(userId, itemId), requestId: request.id };
    } catch (error) {
      return handleFailure(error, request, reply);
    }
  });
  const reviewPath = '/v1/cleanup-batches/:id';
  app.options('/v1/cleanup-batches', preflight('GET'));
  app.get('/v1/cleanup-batches', async (request, reply) => {
    const userId = await authorizedUser(request, reply);
    if (!userId) return reply;
    try {
      const { cursor } = pagination.parse(request.query);
      return { data: await store.listReviews(userId, cursor ?? null), requestId: request.id };
    } catch (error) {
      return handleFailure(error, request, reply);
    }
  });
  app.options(reviewPath, preflight('GET'));
  app.get(reviewPath, async (request, reply) => {
    const userId = await authorizedUser(request, reply);
    if (!userId) return reply;
    try {
      const batchId = itemParams.parse(request.params).id.toLowerCase();
      const { cursor } = pagination.parse(request.query);
      return { data: await store.review(userId, batchId, cursor ?? null), requestId: request.id };
    } catch (error) {
      return handleFailure(error, request, reply);
    }
  });
}
