import type { FastifyInstance, FastifyReply, FastifyRequest } from 'fastify';
import type { AuthService } from '@memento/auth';
import { lookupAndroid, decideAndroid, recordAndroidReceipt, DeviceProtocolError, type CommandStore, type DeviceSession, type DeviceStore, type SignedDeviceRequest } from '@memento/devices';
import { z } from 'zod';
import type { SyncStore } from '@memento/sync';

const uuid = z.string().uuid().refine((value) => value === value.toLowerCase());
const keyId = z.string().regex(/^[A-Za-z0-9._-]{1,128}$/);
const publicKey = z.string().regex(/^[A-Za-z0-9_-]{43}$/);
const signature = z.string().regex(/^[A-Za-z0-9_-]{86}$/);
const name = z.string().min(1).max(100).refine((value) => value.trim().length > 0);
const challenge = z.object({ step: z.literal('challenge'), keyId, publicKey }).strict();
const completion = z.object({ step: z.literal('complete'), challengeId: uuid, signature }).strict();
const registration = z.discriminatedUnion('step', [challenge, completion.extend({
  deviceId: uuid, name, platform: z.enum(['WINDOWS', 'ANDROID']),
  platformVersion: z.string().min(1).max(32), appVersion: z.string().min(1).max(32),
  capabilities: z.array(z.string().regex(/^[A-Za-z0-9_-]{1,48}$/)).max(32)
    .refine((values) => new Set(values).size === values.length),
})]);
const rotation = z.discriminatedUnion('step', [challenge, completion]);
const resource = z.object({ id: uuid });
const idempotency = z.string().regex(/^[\x21-\x7e]{1,128}$/);
const signedHeaders = z.object({
  'x-memento-device-id': uuid, 'x-memento-key-id': keyId, 'x-memento-timestamp': z.string().max(16),
  'x-memento-nonce': z.string().regex(/^[A-Za-z0-9_-]{43}$/), 'x-memento-signature': signature,
});
const eventVersion = z.number().int().min(1).max(2147483647);
const qualifiedAndroidDevices: ReadonlySet<string> = new Set();
const androidBase = z.object({
  serverOrigin: z.string().url().max(512), itemId: uuid, operation: z.enum(['TRASH', 'RESTORE']),
  expectedVersion: eventVersion,
}).strict();
const androidConfirmation = androidBase.extend({ reviewId: uuid, referenceId: uuid, expectedObservationVersion: eventVersion });
const androidReceipt = androidBase.extend({ operationId: uuid, receiptId: uuid,
  outcome: z.enum(['UNCERTAIN', 'CANCELLED', 'DENIED', 'UNAVAILABLE', 'STALE']) });

const cleanupConfirmation = z.object({
  selectedItems: z.array(z.object({ itemId: uuid, expectedVersion: eventVersion,
    expectedObservationVersion: eventVersion }).strict()).min(1).max(50),
  confirmationText: z.literal('MOVE_TO_RECOVERABLE_TRASH'),
}).strict().refine(({ selectedItems }) => new Set(selectedItems.map(({ itemId }) => itemId)).size === selectedItems.length);
const timezone = z.string().min(1).max(128).refine((value) => {
  try { new Intl.DateTimeFormat('en', { timeZone: value }); return true; } catch { return false; }
});
const syncEvent = z.object({
  clientEventId: uuid, itemId: uuid, baseVersion: eventVersion, action: z.enum(['SCHEDULE', 'EXTEND', 'KEEP_FOREVER']),
  clientOccurredAt: z.string().datetime({ offset: true }).max(40), clientTimezone: timezone, idempotencyKey: idempotency,
  decision: z.object({ expectedVersion: eventVersion, preset: z.literal('CUSTOM'),
    expiresAt: z.string().datetime({ offset: true }).max(40), decisionTimezone: timezone }).strict().optional(),
}).strict().refine((event) => event.action === 'KEEP_FOREVER' ? !event.decision : event.decision?.expectedVersion === event.baseVersion);
const observationDate = z.string().datetime({ offset: true }).max(40).refine((value) =>
  !value.startsWith('0000') && Number.isFinite(Date.parse(value)));
const observationEvent = z.object({
  clientEventId: uuid, itemId: uuid, baseVersion: z.number().int().min(0).max(2147483646),
  clientOccurredAt: observationDate, idempotencyKey: idempotency,
  observation: z.object({
    mediaType: z.enum(['IMAGE', 'VIDEO']),
    byteSize: z.string().regex(/^(0|[1-9][0-9]{0,18})$/).refine((value) => value.length < 19 || value <= '9223372036854775807'),
    createdAt: observationDate, modifiedAt: observationDate,
    availability: z.enum(['AVAILABLE', 'MISSING', 'PERMISSION_REQUIRED', 'UNAVAILABLE', 'EXCLUDED', 'PENDING']),
  }).strict(),
}).strict().refine((event) => event.baseVersion !== 0 || event.observation.availability === 'AVAILABLE');
const cursor = z.string();
const commandResource = resource.extend({ commandId: uuid });
const acknowledgement = z.object({
  commandId: uuid, deviceId: uuid, resultEventId: uuid, status: z.enum(['SUCCEEDED', 'FAILED', 'CANCELLED']),
  expectedVersion: eventVersion, clientOccurredAt: z.string().datetime({ offset: true }).max(40), receiptId: uuid.optional(),
  executionStartedAt: z.string().datetime({ offset: true }).max(40).optional(),
  restoreAvailable: z.boolean().optional(),
  failureReason: z.enum(['MISSING', 'PERMISSION_DENIED', 'LOCKED', 'IDENTITY_CHANGED', 'PLATFORM_CANCELLED',
    'PLATFORM_ERROR', 'STALE_VERSION', 'PROTECTED', 'UNSTABLE', 'UNSUPPORTED', 'DESTINATION_OCCUPIED', 'RESULT_UNCERTAIN']).optional(),
}).strict().refine((value) => value.status === 'SUCCEEDED' ? Boolean(value.receiptId && !value.failureReason) :
  Boolean(value.failureReason && !value.receiptId && value.restoreAvailable === undefined)).transform(({ receiptId, failureReason, executionStartedAt, restoreAvailable, ...result }) => ({
    ...result, ...(receiptId ? { receiptId } : {}), ...(failureReason ? { failureReason } : {}),
    ...(executionStartedAt ? { executionStartedAt } : {}),
    ...(restoreAvailable === undefined ? {} : { restoreAvailable }),
  }));
const restoreOperation = z.object({ deviceId: uuid, expectedVersion: eventVersion }).strict();
const permanentDeleteOperation = z.object({
  expectedVersion: eventVersion, confirmationText: z.literal('PERMANENTLY_DELETE'),
}).strict();

function deviceError(request: FastifyRequest, reply: FastifyReply, error: unknown) {
  const failure = error instanceof DeviceProtocolError ? error
    : error instanceof z.ZodError ? new DeviceProtocolError('INVALID_REQUEST', 400)
      : error instanceof Error && ['INVALID_ACCESS_TOKEN', 'SESSION_REVOKED', 'RECENT_AUTH_REQUIRED'].includes(error.message)
        ? new DeviceProtocolError(error.message, 401) : new DeviceProtocolError('DEVICE_SERVICE_UNAVAILABLE', 503);
  if (failure.status === 503) request.log.error({ requestId: request.id }, 'Device transaction unavailable');
  return reply.code(failure.status).send({ error: { code: failure.code, message: 'Device request could not be completed.',
    ...(failure.code === 'SYNC_CURSOR_INVALID' ? { recovery: 'RESTART_FROM_ORIGIN' } : {}) }, requestId: request.id });
}

export function registerDeviceRoutes(app: FastifyInstance, auth: AuthService, store: DeviceStore, origin: string,
  sync?: SyncStore, commands?: CommandStore): void {
  void app.register(async (router) => {
    const bodies = new WeakMap<FastifyRequest, Buffer>();
    const parseJson = router.getDefaultJsonParser('error', 'error');
    router.removeContentTypeParser('application/json');
    router.addContentTypeParser('application/json', { parseAs: 'buffer' }, (request, body, done) => {
      if (!Buffer.isBuffer(body)) return done(new Error('RAW_BODY_UNAVAILABLE'));
      try {
        const decoded = new TextDecoder('utf-8', { fatal: true, ignoreBOM: true }).decode(body);
        bodies.set(request, body);
        parseJson(request, decoded, done);
      } catch {
        done(Object.assign(new Error('INVALID_REQUEST'), { statusCode: 400 }));
      }
    });
    router.setErrorHandler((error, request, reply) => {
      const statusCode = error instanceof Error && 'statusCode' in error ? error.statusCode : undefined;
      return deviceError(request, reply,
        typeof statusCode === 'number' && statusCode > 0 && statusCode < 500
          ? new DeviceProtocolError('INVALID_REQUEST', statusCode) : error);
    });

    router.addHook('onRequest', async (request, reply) => {
      reply.header('Cache-Control', 'no-store');
      if (request.headers.origin && request.headers.origin !== origin) throw new DeviceProtocolError('ORIGIN_DENIED', 403);
      if (request.headers.origin === origin) reply.header('Access-Control-Allow-Origin', origin).header('Vary', 'Origin');
    });
    const preflight = (path: string, methods: string) => router.options(path, async (request, reply) => {
      if (request.headers.origin !== origin) throw new DeviceProtocolError('ORIGIN_DENIED', 403);
      return reply.header('Access-Control-Allow-Methods', methods)
        .header('Access-Control-Allow-Headers', 'Authorization, Content-Type, Idempotency-Key').code(204).send();
    });
    const session = async (request: FastifyRequest): Promise<DeviceSession & { recentAuthAt: Date | null }> => {
      const token = request.headers.authorization?.match(/^Bearer (\S+)$/i)?.[1];
      if (!token) throw new DeviceProtocolError('AUTH_REQUIRED', 401);
      return auth.authenticate(token);
    };
    const account = async (request: FastifyRequest) => {
      const principal = await session(request);
      if (principal.deviceId) throw new DeviceProtocolError('ACCOUNT_SESSION_REQUIRED', 403);
      return principal;
    };
    const signed = (request: FastifyRequest): SignedDeviceRequest => {
      const headers = signedHeaders.safeParse(request.headers);
      if (!headers.success) throw new DeviceProtocolError('DEVICE_SIGNATURE_REQUIRED', 401);
      if (request.body !== undefined && !bodies.has(request)) throw new DeviceProtocolError('UNSUPPORTED_BODY', 415);
      return { method: request.method, target: request.raw.url ?? request.url, body: bodies.get(request) ?? Buffer.alloc(0),
        deviceId: headers.data['x-memento-device-id'], keyId: headers.data['x-memento-key-id'],
        timestamp: headers.data['x-memento-timestamp'], nonce: headers.data['x-memento-nonce'],
        signature: headers.data['x-memento-signature'] };
    };
    preflight('/v1/devices', 'GET, POST, OPTIONS');
    preflight('/v1/devices/:id', 'PATCH, OPTIONS');
    preflight('/v1/devices/:id/revoke', 'POST, OPTIONS');
    router.get('/v1/devices', async (request) => ({
      data: await store.list((await account(request)).userId), requestId: request.id,
    }));
    router.post('/v1/devices', async (request, reply) => {
      const input = registration.parse(request.body);
      const key = idempotency.parse(request.headers['idempotency-key']);
      const principal = await session(request);
      const data = input.step === 'challenge' ? await store.challenge(principal, key, input)
        : await store.register(principal, key, input, request.id);
      return reply.code(input.step === 'challenge' ? 200 : 201).send({ data, requestId: request.id });
    });
    router.patch('/v1/devices/:id', async (request) => {
      const { userId } = await account(request);
      const { id } = resource.parse(request.params);
      const input = z.object({ name }).strict().parse(request.body);
      const key = idempotency.parse(request.headers['idempotency-key']);
      return { data: await store.rename(userId, id, input.name, key, request.id), requestId: request.id };
    });
    router.post('/v1/devices/:id/revoke', async (request) => {
      const principal = await account(request);
      auth.requireRecent(principal);
      const { id } = resource.parse(request.params);
      const { reason } = z.object({ reason: z.enum(['LOST', 'REMOVED']) }).strict().parse(request.body);
      const key = idempotency.parse(request.headers['idempotency-key']);
      return { data: await store.revoke(principal.userId, id, reason, key, request.id), requestId: request.id };
    });
    router.post('/v1/devices/:id/keys/rotate', async (request) => {
      const principal = await session(request);
      const authorization = signed(request);
      if (resource.parse(request.params).id !== authorization.deviceId) throw new DeviceProtocolError('DEVICE_SESSION_MISMATCH', 403);
      const key = idempotency.parse(request.headers['idempotency-key']);
      const input = rotation.parse(request.body);
      const data = await store.signed(principal, authorization, async (db) => {
        if (input.step === 'challenge') return store.createChallenge(db, principal, key, input, authorization.deviceId);
        return store.rotate(db, principal, authorization, key, input, request.id);
      });
      return { data, requestId: request.id };
    });
    const validateAndroid = (request: FastifyRequest, server: string, key: string) => {
      if (!process.env.AUTH_ISSUER || new URL(process.env.AUTH_ISSUER).origin !== server)
        throw new DeviceProtocolError('ORIGIN_DENIED', 403);
      if (idempotency.parse(request.headers['idempotency-key']) !== key)
        throw new DeviceProtocolError('IDEMPOTENCY_CONFLICT', 409);
    };
    router.post('/v1/android/cleanup/status', async (request, reply) => {
      const principal = await session(request);
      const authorization = signed(request);
      const input = androidConfirmation.parse(request.body);
      const data = await store.signed(principal, authorization, (db) => {
        validateAndroid(request, input.serverOrigin, input.reviewId);
        return lookupAndroid(db, principal.userId, authorization.deviceId, input);
      });
      return reply.code(202).send({ data, requestId: request.id });
    });
    router.post('/v1/android/cleanup/confirm', async (request, reply) => {
      const principal = await session(request);
      const authorization = signed(request);
      const input = androidConfirmation.parse(request.body);
      const data = await store.signed(principal, authorization, (db) => {
        validateAndroid(request, input.serverOrigin, input.reviewId);
        // Empty qualification set. Never infer approval from client-advertised capabilities.
        return decideAndroid(db, principal.userId, authorization.deviceId, request.id, input,
          qualifiedAndroidDevices.has(authorization.deviceId));
      });
      if ('rejected' in data) throw new DeviceProtocolError(data.rejected, 409);
      return reply.code(202).send({ data, requestId: request.id });
    });
    router.post('/v1/android/cleanup/receipt', async (request, reply) => {
      const principal = await session(request);
      const authorization = signed(request);
      const input = androidReceipt.parse(request.body);
      const data = await store.signed(principal, authorization, (db) => {
        validateAndroid(request, input.serverOrigin, input.receiptId);
        return recordAndroidReceipt(db, principal.userId, authorization.deviceId, request.id, input);
      });
      return reply.code(202).send({ data, requestId: request.id });
    });
    const commandPath = '/v1/devices/:id/commands';
    preflight(commandPath, 'POST, OPTIONS');
    preflight(`${commandPath}/:commandId/cancel`, 'POST, OPTIONS');
    router.post(commandPath, async (request) => {
      await account(request);
      resource.parse(request.params);
      idempotency.parse(request.headers['idempotency-key']);
      throw new DeviceProtocolError('COMMAND_CONFIRMATION_UNAVAILABLE', 501);
    });
    router.post('/v1/cleanup-batches/:id/confirm', async (request, reply) => {
      const principal = await session(request);
      const authorization = signed(request);
      const { id } = resource.parse(request.params);
      const input = cleanupConfirmation.parse(request.body);
      const key = idempotency.parse(request.headers['idempotency-key']);
      if (!commands) throw new DeviceProtocolError('COMMAND_CONFIRMATION_UNAVAILABLE', 501);
      const data = await store.signed(principal, authorization, (db) =>
        commands.confirm(db, principal.userId, authorization.deviceId, id, key, request.id, input));
      return reply.code(202).send({ data, requestId: request.id });
    });
    preflight('/v1/operations/:id/restore', 'POST, OPTIONS');
    preflight('/v1/operations/:id/permanent-delete', 'POST, OPTIONS');
    router.post('/v1/operations/:id/restore', async (request, reply) => {
      const principal = await account(request);
      const { id } = resource.parse(request.params);
      const input = restoreOperation.parse(request.body);
      const key = idempotency.parse(request.headers['idempotency-key']);
      if (!commands) throw new DeviceProtocolError('COMMAND_CONFIRMATION_UNAVAILABLE', 501);
      const data = await store.transaction(principal.userId, (db) =>
        commands.requestRestore(db, principal.userId, id, key, request.id, input));
      return reply.code(202).send({ data, requestId: request.id });
    });
    router.post('/v1/operations/:id/permanent-delete', async (request, reply) => {
      const principal = await account(request);
      auth.requireRecent(principal);
      if (!principal.recentAuthAt) throw new DeviceProtocolError('RECENT_AUTH_REQUIRED', 401);
      const { id } = resource.parse(request.params);
      const input = permanentDeleteOperation.parse(request.body);
      const key = idempotency.parse(request.headers['idempotency-key']);
      if (!commands) throw new DeviceProtocolError('COMMAND_CONFIRMATION_UNAVAILABLE', 501);
      const recentAuthAt = principal.recentAuthAt;
      const data = await store.transaction(principal.userId, (db) =>
        commands.requestPermanentDelete(db, principal.userId, id, recentAuthAt, key, request.id, input));
      return reply.code(202).send({ data, requestId: request.id });
    });
    if (commands) {
      router.get(commandPath, { exposeHeadRoute: false }, async (request) => {
        const principal = await session(request);
        const authorization = signed(request);
        const { id } = resource.parse(request.params);
        if (id !== authorization.deviceId) throw new DeviceProtocolError('DEVICE_SESSION_MISMATCH', 403);
        const data = await store.signed(principal, authorization, (db) =>
          commands.pull(db, principal.userId, id, request.id));
        return { data, requestId: request.id };
      });
      router.post(`${commandPath}/:commandId/cancel`, async (request) => {
        const principal = await account(request);
        const { id, commandId } = commandResource.parse(request.params);
        const key = idempotency.parse(request.headers['idempotency-key']);
        const data = await store.transaction(principal.userId, (db) =>
          commands.cancel(db, principal.userId, id, commandId, key, request.id));
        return { data, requestId: request.id };
      });
      router.post(`${commandPath}/:commandId/ack`, async (request) => {
        const principal = await session(request);
        const authorization = signed(request);
        const path = commandResource.parse(request.params);
        const input = acknowledgement.parse(request.body);
        if (path.id !== input.deviceId || path.id !== authorization.deviceId || path.commandId !== input.commandId) {
          throw new DeviceProtocolError('COMMAND_SCOPE_MISMATCH', 403);
        }
        const key = idempotency.parse(request.headers['idempotency-key']);
        const data = await store.signed(principal, authorization, (db) =>
          commands.acknowledge(db, principal.userId, key, input, request.id));
        return { data, requestId: request.id };
      });
    }
    if (sync) {
      router.get('/v1/sync/pull', { exposeHeadRoute: false }, async (request) => {
        const principal = await session(request);
        const authorization = signed(request);
        const input = z.object({ cursor: cursor.optional(), limit: z.string().regex(/^[1-9]\d{0,2}$/)
          .transform(Number).pipe(z.number().max(100)).optional(),
          includeObservations: z.enum(['true', 'false']).optional() }).strict().parse(request.query);
        const data = await store.signed(principal, authorization, (db) =>
          sync.pull(db, principal.userId, authorization.deviceId, input.limit ?? 100, input.cursor,
            input.includeObservations === 'true'));
        return { data, requestId: request.id };
      });
      router.post('/v1/sync/push', async (request) => {
        const principal = await session(request);
        const authorization = signed(request);
        const key = idempotency.parse(request.headers['idempotency-key']);
        const input = z.union([
          z.object({ cursor: cursor.optional(), events: z.array(syncEvent).min(1).max(10) }).strict(),
          z.object({ cursor: cursor.optional(), observations: z.array(observationEvent).min(1).max(10) }).strict(),
        ]).parse(request.body);
        const data = await store.signed(principal, authorization, (db) =>
          sync.push(db, principal.userId, authorization.deviceId, key, request.id, input));
        return { data, requestId: request.id };
      });
    }
  });
}
