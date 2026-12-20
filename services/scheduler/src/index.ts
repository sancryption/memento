/**
 * @memento/scheduler
 * EventBridge Scheduler and SQS consumers for eligibility evaluation, cleanup-review generation, retries, and DLQ handling.
 * Status: Phase 1 fail-closed boundary. Full implementation: Phase 3 / Phase 10 (BE-013).
 */
export interface SchedulerServiceBoundary {
  evaluateDuePartitions(now: Date): Promise<never>;
}

export const unimplementedSchedulerService: SchedulerServiceBoundary = {
  async evaluateDuePartitions() {
    throw new Error('SCHEDULER_NOT_IMPLEMENTED_PHASE_1: Expiration scheduler belongs to Phase 3.');
  },
};