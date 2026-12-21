/**
 * Phase 1 authentication boundary.
 * Refresh tokens MUST NEVER be stored in localStorage.
 * Phase 2 implements self-hosted authentication flows backed by HttpOnly, Secure, SameSite cookies.
 */
export interface SessionBoundary {
  readonly authenticated: false;
  readonly reason: 'AUTH_NOT_IMPLEMENTED_PHASE_1';
}

export function getUnimplementedSession(): SessionBoundary {
  return {
    authenticated: false,
    reason: 'AUTH_NOT_IMPLEMENTED_PHASE_1',
  };
}
