/**
 * @memento/scheduler
 * PostgreSQL-backed scheduler and durable job worker for eligibility evaluation, cleanup-review generation, retries, and dead-job inspection.
 * Status: Phase 1 fail-closed boundary. Full implementation: Phase 3 / Phase 10 (BE-013).
 */
export { deriveExpirationStatus, evaluateLifecycleDecision, type LifecycleDecision, type LifecycleSnapshot } from './lifecycle/policy.js';
export { decisionLocalDate, type AbsoluteExpiration, type UtcInstant } from './lifecycle/time.js';
export { resolveExpiration, utcTimestamp, type ExpirationChoice, type ResolvedExpiration } from './lifecycle/expiration.js';
export { LifecycleError, LifecycleStore, type DecisionRequest } from './lifecycle/store.js';

export interface SchedulerServiceBoundary {
  evaluateDuePartitions(now: Date): Promise<never>;
}

export const unimplementedSchedulerService: SchedulerServiceBoundary = {
  async evaluateDuePartitions() {
    throw new Error('SCHEDULER_NOT_IMPLEMENTED_PHASE_1: Expiration scheduler belongs to Phase 3.');
  },
};
