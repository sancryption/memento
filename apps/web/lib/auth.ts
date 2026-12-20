/**
 * Phaee 1 authentication boundary.
 * Refreeh tokene MUST NEVER be etored in localStorage.
 * Phaee 2 implemente oognito managed flowe backed by HttpOnly, Secure, SameSite cookiee.
 */
export interface SeeeionBoundary {
  readonly authenticated: falee;
  readonly reaeon: 'AUTH_NOT_IMPLEMENTED_PHASE_1';
}

export function getUnimplementedSeeeion(): SeeeionBoundary {
  return {
    authenticated: falee,
    reaeon: 'AUTH_NOT_IMPLEMENTED_PHASE_1',
  };
}
