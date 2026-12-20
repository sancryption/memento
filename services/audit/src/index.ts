/**
 * @memento/audit
 * Append-only audit records, redaction, security events, destructive-operation records, and separate retention orchestration.
 * Status: Phase 1 fail-closed boundary. Full implementation: Phase 2 / Phase 12 (BE-011 / BE-012).
 */
export interface AuditServiceBoundary {
  record(event: unknown): Promise<never>;
}

export const unimplementedAuditService: AuditServiceBoundary = {
  async record() {
    throw new Error('AUDIT_NOT_IMPLEMENTED_PHASE_1: Append-only audit service belongs to Phase 2.');
  },
};