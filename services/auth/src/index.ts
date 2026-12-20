/**
 * @memento/auth
 * Self-hosted email/password authentication, user bootstrap, verified-email checks, recent-auth enforcement, export, and account deletion workflow.
 * Status: Phase 1 fail-closed boundary. Full implementation: Phase 2 (BE-002).
 */
export interface AuthBoundary {
  readonly provider: 'self_hosted';
  verifyAccessToken(token: string): Promise<never>;
}

export const unimplementedAuthBoundary: AuthBoundary = {
  provider: 'self_hosted',
  async verifyAccessToken() {
    throw new Error('AUTH_NOT_IMPLEMENTED_PHASE_1: Self-hosted token verification belongs to Phase 2.');
  },
};