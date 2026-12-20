/**
 * Phase 1 API client boundary for the Memento web control plane.
 * All requests will target the canonical /v1 REST API generated from packages/contracts.
 */
export interface MementoWebApiBoundary {
  readonly baseUrl: string;
}

export class UnimplementedWebApiError extends Error {
  constructor(operation: string) {
    super(`Web API operation "${operation}" is not implemented in Phase 1.`);
    this.name = 'UnimplementedWebApiError';
  }
}

export function createApiBoundary(baseUrl: string): MementoWebApiBoundary {
  return Object.freeze({ baseUrl });
}
