/**
 * Phase 1 telemetry boundary (OpenTelemetry + Sentry integration scheduled for later phases).
 * Never log filenames, paths, URIs, tokens, or vault metadata.
 */
export interface TelemetryEvent {
  readonly name: string;
  readonly attributes?: Readonly<Record<string, string | number | boolean>>;
}

export function recordTelemetry(_event: TelemetryEvent): void {
  // Intentionally a no-op during Phase 1 foundation.
}
