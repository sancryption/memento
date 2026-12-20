/**
 * @memento/sync
 * Append-only per-account event ordering, cursor-based pull, deduplication, conflict classification, reducers, and projection updates.
 * Status: Phase 1 fail-closed boundary. Full implementation: Phase 4 (BE-009).
 */
export interface SyncServiceBoundary {
  push(userId: string, deviceId: string, events: readonly unknown[]): Promise<never>;
  pull(userId: string, deviceId: string, cursor: bigint, limit: number): Promise<never>;
}

export const unimplementedSyncService: SyncServiceBoundary = {
  async push() {
    throw new Error('SYNC_NOT_IMPLEMENTED_PHASE_1: Sync event ingestion belongs to Phase 4.');
  },
  async pull() {
    throw new Error('SYNC_NOT_IMPLEMENTED_PHASE_1: Sync cursor pull belongs to Phase 4.');
  },
};