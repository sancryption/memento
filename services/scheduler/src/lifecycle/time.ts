/**
 * Instants in UTC microseconds, matching PostgreSQL timestamptz(6).
 * The caller supplies the clock and resolves any offset or local time input.
 */
export type UtcInstant = bigint;

export interface AbsoluteExpiration {
  readonly expiresAt: UtcInstant;
  readonly decisionTimezone: string;
}

function dateFormatter(zone: string): Intl.DateTimeFormat | undefined {
  // Intl also accepts literal offsets. A decision needs a named IANA zone.
  if (!/^[A-Za-z][A-Za-z0-9_+/-]*$/.test(zone)) return undefined;
  try {
    return new Intl.DateTimeFormat('en-US', {
      timeZone: zone,
      calendar: 'gregory',
      numberingSystem: 'latn',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      era: 'short',
    });
  } catch (error) {
    if (error instanceof RangeError) return undefined;
    throw error;
  }
}

export function isDecisionTimezone(zone: string): boolean {
  return dateFormatter(zone) !== undefined;
}

/** Projects an already chosen instant into its decision zone. */
export function decisionLocalDate(expiration: AbsoluteExpiration): string | undefined {
  const formatter = dateFormatter(expiration.decisionTimezone);
  if (!formatter) return undefined;

  const micros = expiration.expiresAt;
  // BigInt division truncates toward zero. Floor so a pre-epoch fraction
  // stays on the correct side of midnight.
  const milliseconds = micros / 1000n - (micros % 1000n < 0n ? 1n : 0n);
  const date = new Date(Number(milliseconds));
  if (!Number.isFinite(date.getTime())) return undefined;

  const parts = formatter.formatToParts(date);
  const era = parts.find(({ type }) => type === 'era')?.value;
  const year = parts.find(({ type }) => type === 'year')?.value;
  const month = parts.find(({ type }) => type === 'month')?.value;
  const day = parts.find(({ type }) => type === 'day')?.value;
  if (era !== 'AD' || !year || year.length > 4 || !month || !day) return undefined;
  return `${year.padStart(4, '0')}-${month}-${day}`;
}
