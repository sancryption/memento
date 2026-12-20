/**
 * @memento/auth
 * Amazon Cognito integration, user bootstrap, verified-email checks, recent-auth enforcement, export, and account deletion workflow.
 * Status: Phase 1 fail-closed boundary. Full implementation: Phase 2 (BE-002).
 */
export interface AuthBoundary {
  readonly provider: 'cognito';
  verifyAccessToken(token: string): Promise<never>;
}

export const unimplementedAuthBoundary: AuthBoundary = {
  provider: 'cognito',
  async verifyAccessToken() {
    throw new Error('AUTH_NOT_IMPLEMENTED_PHASE_1: Cognito JWT verification belongs to Phase 2.');
  },
};