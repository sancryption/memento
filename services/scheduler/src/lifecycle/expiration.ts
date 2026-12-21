import { Temporal } from '@js-temporal/polyfill';
import { isDecisionTimezone, type AbsoluteExpiration, type UtcInstant } from './time.js';

const elapsedMinutes = {
  '1_HOUR': 60,
  '3_HOURS': 180,
  '7_DAYS': 7 * 1_440,
  '30_DAYS': 30 * 1_440,
} as const;
const minute = 60_000_000n;
const maxCustomMinutes = 365 * 1_440;

export interface ExpirationChoice {
  readonly preset: keyof typeof elapsedMinutes | 'TONIGHT' | 'TOMORROW' | 'CUSTOM';
  readonly decisionTimezone: string;
  readonly durationMinutes?: number;
  readonly expiresAt?: string;
  readonly localDateTime?: string;
}

export interface ResolvedExpiration extends AbsoluteExpiration {
  readonly preset: ExpirationChoice['preset'];
  readonly resolvedOffset: string;
}

export type ExpirationResolution =
  | { readonly ok: true; readonly expiration: ResolvedExpiration }
  | { readonly ok: false; readonly code: 'INVALID_DATE' | 'NONEXISTENT_LOCAL_TIME' };

const localPattern = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:[0-5]\d(?:\.\d{1,6})?$/;
const instantPattern = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:[0-5]\d(?:\.\d{1,6})?(?:Z|[+-]\d{2}:\d{2})$/;

function localInstant(time: Temporal.PlainDateTime, zone: string): Temporal.Instant | undefined {
  const zoned = time.toZonedDateTime(zone, { disambiguation: 'earlier' });
  // Temporal also adjusts gaps with "earlier". Reject any changed wall time.
  return zoned.toPlainDateTime().equals(time) ? zoned.toInstant() : undefined;
}

function asInstant(micros: UtcInstant): Temporal.Instant {
  return Temporal.Instant.fromEpochNanoseconds(micros * 1_000n);
}

export function utcTimestamp(micros: UtcInstant): string {
  return asInstant(micros).toString({ fractionalSecondDigits: 6 });
}

export function resolveExpiration(choice: ExpirationChoice, now: UtcInstant): ExpirationResolution {
  const { preset, decisionTimezone: zone, durationMinutes, expiresAt, localDateTime } = choice;
  const invalid = { ok: false, code: 'INVALID_DATE' } as const;
  if (!isDecisionTimezone(zone)) return invalid;
  const customFields = [durationMinutes, expiresAt, localDateTime].filter((value) => value !== undefined);
  if (customFields.length !== (preset === 'CUSTOM' ? 1 : 0)) return invalid;

  try {
    let instant: Temporal.Instant | undefined;
    if (durationMinutes !== undefined) {
      if (!Number.isInteger(durationMinutes) || durationMinutes < 1 || durationMinutes > maxCustomMinutes) {
        return invalid;
      }
      instant = asInstant(now + BigInt(durationMinutes) * minute);
    } else if (expiresAt !== undefined) {
      if (!instantPattern.test(expiresAt)) return invalid;
      instant = Temporal.Instant.from(expiresAt);
    } else if (localDateTime !== undefined) {
      if (!localPattern.test(localDateTime)) return invalid;
      instant = localInstant(Temporal.PlainDateTime.from(localDateTime, { overflow: 'reject' }), zone);
    } else if (preset === 'TONIGHT' || preset === 'TOMORROW') {
      const today = asInstant(now).toZonedDateTimeISO(zone).toPlainDate();
      const date = preset === 'TOMORROW' ? today.add({ days: 1 }) : today;
      instant = localInstant(date.toPlainDateTime('23:59:59'), zone);
    } else if (Object.hasOwn(elapsedMinutes, preset)) {
      instant = asInstant(now + BigInt(elapsedMinutes[preset as keyof typeof elapsedMinutes]) * minute);
    } else {
      return invalid;
    }
    if (!instant) return { ok: false, code: 'NONEXISTENT_LOCAL_TIME' };
    const micros = instant.epochNanoseconds / 1_000n;
    if (micros <= now || (preset === 'CUSTOM' && micros > now + BigInt(maxCustomMinutes) * minute)) {
      return invalid;
    }
    return {
      ok: true,
      expiration: {
        preset,
        expiresAt: micros,
        decisionTimezone: zone,
        resolvedOffset: instant.toZonedDateTimeISO(zone).offset,
      },
    };
  } catch (error) {
    if (error instanceof RangeError) return invalid;
    throw error;
  }
}
