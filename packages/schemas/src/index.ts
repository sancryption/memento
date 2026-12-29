import { z } from 'zod';

export const platformSchema = z.enum(['WINDOWS', 'ANDROID', 'WEB']);
export const deviceStatusSchema = z.enum(['PENDING', 'ACTIVE', 'REVOKED', 'LOST', 'DELETED']);
export const mediaTypeSchema = z.enum(['IMAGE', 'VIDEO', 'DOCUMENT', 'OTHER']);

export const lifecycleStateSchema = z.enum([
  'DETECTED',
  'STABILITY_CHECK',
  'AWAITING_DECISION',
  'ACTIVE',
  'EXPIRING_SOON',
  'EXPIRED',
  'AWAITING_USER_REVIEW',
  'USER_CONFIRMED',
  'AWAITING_PLATFORM_APPROVAL',
  'TRASH_PENDING',
  'TRASHED',
  'RESTORED',
  'MISSING',
  'FAILED',
  'KEPT_FOREVER',
  'PERMANENTLY_DELETED',
  'DEVICE_REVOKED',
]);

export const confirmCleanupRequestSchema = z.object({
  selectedItems: z
    .array(
      z.object({
        itemId: z.guid(),
        expectedVersion: z.number().min(1).refine(Number.isInteger),
      }),
    )
    .min(1),
  confirmationText: z.literal('MOVE_TO_RECOVERABLE_TRASH'),
});

export const apiErrorEnvelopeSchema = z.object({
  error: z.object({
    code: z.string().min(1),
    message: z.string().min(1),
  }),
  requestId: z.guid(),
});
