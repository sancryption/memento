/**
 * @memento/notifications
 * FCM, SES, Windows notification request dispatch, web SSE streaming, deduplication, preferences, and delivery failure handling.
 * Status: Phase 1 fail-closed boundary. Full implementation: Phase 10 (BE-010).
 */
export interface NotificationServiceBoundary {
  dispatch(notificationKey: string, payload: unknown): Promise<never>;
}

export const unimplementedNotificationService: NotificationServiceBoundary = {
  async dispatch() {
    throw new Error('NOTIFICATIONS_NOT_IMPLEMENTED_PHASE_1: Notification dispatch belongs to Phase 10.');
  },
};