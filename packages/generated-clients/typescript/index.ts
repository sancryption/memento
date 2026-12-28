// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: 818928132fdeafce

export type Platform = 'WINDOWS' | 'ANDROID' | 'WEB';

export type DeviceStatus = 'PENDING' | 'ACTIVE' | 'REVOKED' | 'LOST' | 'DELETED';

export type MediaType = 'IMAGE' | 'VIDEO' | 'DOCUMENT' | 'OTHER';

export type LifecycleState = 'DETECTED' | 'STABILITY_CHECK' | 'AWAITING_DECISION' | 'ACTIVE' | 'EXPIRING_SOON' | 'EXPIRED' | 'AWAITING_USER_REVIEW' | 'USER_CONFIRMED' | 'AWAITING_PLATFORM_APPROVAL' | 'TRASH_PENDING' | 'TRASHED' | 'RESTORED' | 'MISSING' | 'FAILED' | 'KEPT_FOREVER' | 'PERMANENTLY_DELETED' | 'DEVICE_REVOKED';

export type OperationType = 'TRASH' | 'RESTORE' | 'PERMANENT_DELETE' | 'VAULT_UPLOAD' | 'VAULT_DELETE';

export type OperationStatus = 'CREATED' | 'QUEUED' | 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'CANCELLED' | 'EXPIRED';

export type CommandStatus = 'CREATED' | 'DELIVERED' | 'ACKNOWLEDGED' | 'SUCCEEDED' | 'FAILED' | 'EXPIRED' | 'CANCELLED';

export type CleanupBatchStatus = 'OPEN' | 'PARTIALLY_CONFIRMED' | 'CONFIRMED' | 'COMPLETED' | 'DISMISSED';

export type SyncDirection = 'PUSH' | 'PULL';

export type ConfirmationToken = 'MOVE_TO_RECOVERABLE_TRASH';

export type JobStatus = 'READY' | 'LEASED' | 'SUCCEEDED' | 'RETRY_WAIT' | 'DEAD' | 'CANCELLED';

export type NotificationChannel = 'IN_APP' | 'WINDOWS_LOCAL' | 'ANDROID_LOCAL' | 'WEB_SSE' | 'DEVELOPMENT';

export type VaultStorageKind = 'LOCAL_MANAGED' | 'USER_DIRECTORY';
export interface Credentials {
  readonly email: string;
  readonly password: string;
}

export interface OneTimeSecret {
  readonly token: string;
}

export interface ResetPassword {
  readonly token: string;
  readonly newPassword: string;
}

export interface RecentAuthRequest {
  readonly password: string;
}

export interface AuthSessionDto {
  readonly accessToken: string;
  readonly expiresAt: string;
  readonly userId: string;
}

export interface SessionDto {
  readonly id: string;
  readonly createdAt: string;
  readonly expiresAt: string;
  readonly recentAuthAt: string | null;
}

export interface AcceptedDto {
  readonly accepted: boolean;
}

export interface ErrorDto {
  readonly code: string;
  readonly message: string;
}

export interface EmailDto {
  readonly email: string;
}

export interface SessionListDto {
  readonly data: SessionDto[];
}
export interface LibraryLocation {
  readonly deviceId: string;
  readonly availability: string;
}

export interface LibraryItem {
  readonly itemId: string;
  readonly state: string;
  readonly version: number;
  readonly byteSize: string | null;
  readonly expiresAt: string | null;
  readonly decisionTimezone: string;
  readonly keepForever: boolean;
  readonly locations: LibraryLocation[];
}

export interface HistoryEntry {
  readonly id: string;
  readonly recordedAt: string;
  readonly event: string;
  readonly outcome?: string;
}

export interface LibraryPage {
  readonly items: LibraryItem[];
  readonly nextCursor: string | null;
}

export interface LibraryEnvelope {
  readonly data: LibraryPage;
  readonly requestId: string;
}

export interface HistoryPage {
  readonly items: HistoryEntry[];
  readonly nextCursor: string | null;
}

export interface HistoryEnvelope {
  readonly data: HistoryPage;
  readonly requestId: string;
}

export interface AndroidStatusDto {
  readonly serverOrigin: string;
  readonly itemId: string;
  readonly operation: "TRASH" | "RESTORE";
  readonly expectedVersion: number;
  readonly operationId?: string;
  readonly deviceId: string;
  readonly reviewId: string;
  readonly expiresAt?: string;
  readonly status: "UNKNOWN" | "ACCEPTED" | "EXPIRED" | "REJECTED" | "UNCERTAIN" | "CLOSED";
}

export interface AndroidStatusEnvelope {
  readonly data: AndroidStatusDto;
  readonly requestId: string;
}

export interface AndroidConfirmationRequest {
  readonly serverOrigin: string;
  readonly itemId: string;
  readonly operation: "TRASH" | "RESTORE";
  readonly expectedVersion: number;
  readonly referenceId: string;
  readonly expectedObservationVersion: number;
  readonly reviewId: string;
}

export interface AndroidFreezeDto {
  readonly serverOrigin: string;
  readonly itemId: string;
  readonly operation: "TRASH" | "RESTORE";
  readonly expectedVersion: number;
  readonly operationId: string;
  readonly deviceId: string;
  readonly reviewId: string;
  readonly expiresAt: string;
}

export interface AndroidReceiptRequest {
  readonly serverOrigin: string;
  readonly itemId: string;
  readonly operation: "TRASH" | "RESTORE";
  readonly expectedVersion: number;
  readonly operationId: string;
  readonly receiptId: string;
  readonly outcome: "UNCERTAIN" | "DENIED" | "CANCELLED" | "UNAVAILABLE" | "STALE";
}

export interface AndroidDeliveryDto {
  readonly operationId: string;
  readonly receiptId: string;
}

export interface AndroidFreezeEnvelope {
  readonly data: AndroidFreezeDto;
  readonly requestId: string;
}

export interface AndroidDeliveryEnvelope {
  readonly data: AndroidDeliveryDto;
  readonly requestId: string;
}

export interface LifecycleItemDto {
  readonly itemId: string;
  readonly version: number;
  readonly state: string;
  readonly isProtected: boolean;
  readonly keepForever: boolean;
  readonly expiresAt: string | null;
  readonly decisionTimezone: string;
  readonly expirationStatus: "EXPIRING_SOON" | "ELIGIBLE_FOR_CLEANUP" | null;
}

export interface LifecycleItemEnvelope {
  readonly data: LifecycleItemDto;
  readonly requestId: string;
}

export interface ExpirationDecisionRequest {
  readonly expectedVersion: number;
  readonly preset: "1_HOUR" | "3_HOURS" | "TONIGHT" | "TOMORROW" | "7_DAYS" | "30_DAYS" | "CUSTOM";
  readonly decisionTimezone: string;
  readonly durationMinutes?: number;
  readonly expiresAt?: string;
  readonly localDateTime?: string;
}

export interface KeepForeverRequest {
  readonly expectedVersion: number;
}

export interface CleanupSelectionDto {
  readonly itemId: string;
  readonly expectedVersion: number;
  readonly expectedObservationVersion: number;
}

export interface ConfirmCleanupRequest {
  readonly selectedItems: CleanupSelectionDto[];
  readonly confirmationText: "MOVE_TO_RECOVERABLE_TRASH";
}

export interface CleanupOperationAcceptedDto {
  readonly operationId: string;
  readonly commandId: string;
  readonly itemId: string;
  readonly deviceId: string;
  readonly status: "CREATED";
  readonly expiresAt: string;
  readonly expectedVersion: number;
}

export interface CleanupConfirmationDto {
  readonly confirmationId: string;
  readonly batchId: string;
  readonly operations: CleanupOperationAcceptedDto[];
}

export interface CleanupConfirmationEnvelope {
  readonly data: CleanupConfirmationDto;
  readonly requestId: string;
}

export interface RestoreCleanupOperationRequest {
  readonly deviceId: string;
  readonly expectedVersion: number;
}

export interface PermanentlyDeleteCleanupOperationRequest {
  readonly expectedVersion: number;
  readonly confirmationText: "PERMANENTLY_DELETE";
}

export interface LifecycleDecisionDto {
  readonly itemId: string;
  readonly version: number;
  readonly state: string;
  readonly keepForever: boolean;
  readonly expiresAt: string | null;
  readonly decisionTimezone: string | null;
  readonly resolvedOffset: string | null;
}

export interface LifecycleDecisionEnvelope {
  readonly data: LifecycleDecisionDto;
  readonly requestId: string;
}

export interface LifecycleReviewItemDto {
  readonly itemId: string;
  readonly expectedVersion: number;
  readonly expectedObservationVersion?: number;
  readonly expiresAt: string;
  readonly decisionTimezone: string;
  readonly byteSize: string | null;
  readonly availability: "PENDING" | "DEVICE_OFFLINE" | "WAITING_FOR_DEVICE" | "PERMISSION_REQUIRED" | "MISSING" | "PROTECTED" | "DEVICE_REVOKED";
}

export interface LifecycleReviewDto {
  readonly batchId: string;
  readonly deviceId: string;
  readonly reviewDate: string;
  readonly totalCount: number;
  readonly knownTotalBytes: string;
  readonly unknownSizeCount: number;
  readonly items: LifecycleReviewItemDto[];
  readonly nextCursor: string | null;
}

export interface LifecycleReviewEnvelope {
  readonly data: LifecycleReviewDto;
  readonly requestId: string;
}

export interface LifecycleReviewReferenceDto {
  readonly batchId: string;
  readonly deviceId: string;
  readonly reviewDate: string;
}

export interface LifecycleReviewListDto {
  readonly items: LifecycleReviewReferenceDto[];
  readonly nextCursor: string | null;
}

export interface LifecycleReviewListEnvelope {
  readonly data: LifecycleReviewListDto;
  readonly requestId: string;
}

export interface DeviceSummaryDto {
  readonly deviceId: string;
  readonly name: string;
  readonly platform: "WINDOWS" | "ANDROID" | "WEB";
  readonly platformVersion: string;
  readonly appVersion: string;
  readonly capabilities: string[];
  readonly status: "PENDING" | "ACTIVE" | "REVOKED" | "LOST" | "DELETED";
  readonly availability: "ONLINE" | "OFFLINE" | "STALE" | "REVOKED";
  readonly lastSeenAt: string | null;
  readonly lastSyncSequence: string;
  readonly revokedAt: string | null;
}

export interface SignedDeviceCommandDto {
  readonly commandId: string;
  readonly deviceId: string;
  readonly confirmationId: string;
  readonly itemId: string;
  readonly expectedVersion: number;
  readonly expectedObservationVersion?: number;
  readonly sourceOperationId?: string;
  readonly recentAuthAt?: string;
  readonly type: "TRASH" | "RESTORE" | "PERMANENT_DELETE";
  readonly expiresAt: string;
  readonly keyId: string;
  readonly signature: string;
  readonly status: "DELIVERED";
}

export interface DeviceCommandAcknowledgement {
  readonly commandId: string;
  readonly deviceId: string;
  readonly resultEventId: string;
  readonly status: "SUCCEEDED" | "FAILED" | "CANCELLED";
  readonly clientOccurredAt: string;
  readonly executionStartedAt?: string;
  readonly expectedVersion: number;
  readonly receiptId?: string;
  readonly restoreAvailable?: boolean;
  readonly failureReason?: "MISSING" | "PERMISSION_DENIED" | "LOCKED" | "IDENTITY_CHANGED" | "PLATFORM_CANCELLED" | "PLATFORM_ERROR" | "STALE_VERSION" | "PROTECTED" | "UNSTABLE" | "UNSUPPORTED" | "DESTINATION_OCCUPIED" | "RESULT_UNCERTAIN";
}

export interface DeviceChallengeDto {
  readonly challengeId: string;
  readonly userId: string;
  readonly deviceId: string;
  readonly keyId: string;
  readonly publicKey: string;
  readonly expiresAt: string;
  readonly nonce: string;
}

export interface DeviceLifecycleEvent {
  readonly clientEventId: string;
  readonly itemId: string;
  readonly baseVersion: number;
  readonly action: "SCHEDULE" | "EXTEND" | "KEEP_FOREVER";
  readonly clientOccurredAt: string;
  readonly clientTimezone: string;
  readonly idempotencyKey: string;
  readonly decision?: ExpirationDecisionRequest;
}

export interface DeviceSyncPushRequest {
  readonly cursor?: string;
  readonly events?: DeviceLifecycleEvent[];
  readonly observations?: DeviceObservationEvent[];
}

export interface MediaObservation {
  readonly mediaType: "IMAGE" | "VIDEO";
  readonly byteSize: string;
  readonly createdAt: string;
  readonly modifiedAt: string;
  readonly availability: "AVAILABLE" | "MISSING" | "PERMISSION_REQUIRED" | "UNAVAILABLE" | "EXCLUDED" | "PENDING";
}

export interface DeviceObservationEvent {
  readonly clientEventId: string;
  readonly itemId: string;
  readonly baseVersion: number;
  readonly clientOccurredAt: string;
  readonly idempotencyKey: string;
  readonly observation: MediaObservation;
}

export interface SyncObservationEvent {
  readonly eventId: string;
  readonly clientEventId: string;
  readonly deviceId: string;
  readonly sequence: string;
  readonly eventType: string;
  readonly itemId: string;
  readonly version: number;
  readonly occurredAt: string;
  readonly observation: MediaObservation;
}

export interface DeviceSyncPushResult {
  readonly clientEventId: string;
  readonly status: "ACCEPTED" | "REJECTED";
  readonly sequence: string | null;
  readonly errorCode: string | null;
}

export interface SyncLifecycleMetadata {
  readonly itemId: string;
  readonly version: number;
  readonly decision: string;
  readonly fromState: string | null;
  readonly state: string;
  readonly occurredAt: string;
  readonly expiresAt: string | null;
  readonly decisionTimezone: string | null;
  readonly clientOccurredAt?: string | null;
  readonly clientTimezone?: string | null;
}

export interface SyncLifecycleEvent {
  readonly eventId: string;
  readonly clientEventId: string;
  readonly deviceId: string | null;
  readonly sequence: string;
  readonly eventType: "LIFECYCLE_TRANSITION";
  readonly metadata: SyncLifecycleMetadata;
}

export interface DeviceSyncPullResult {
  readonly events: SyncLifecycleEvent[];
  readonly nextCursor: string;
  readonly hasMore: boolean;
  readonly observations?: SyncObservationEvent[];
}
export class MementoAuthClient {
  constructor(private readonly baseUrl: string, private readonly fetcher: typeof fetch = fetch) {}
  private async request<T>(path: string, body: unknown, accessToken?: string, idempotencyKey?: string, method = 'POST'): Promise<T> {
    const response = await this.fetcher(this.baseUrl + '/auth/' + path, { method, credentials: 'include', headers: { ...(body === undefined ? {} : { 'Content-Type': 'application/json' }), ...(idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {}), ...(accessToken ? { Authorization: 'Bearer ' + accessToken } : {}) }, ...(body === undefined ? {} : { body: JSON.stringify(body) }) });
    if (!response.ok) throw new Error('AUTH_REQUEST_REJECTED_' + response.status);
    return response.status === 204 ? undefined as T : await response.json() as T;
  }
  registerAccount(body: Credentials, accessToken?: string, idempotencyKey: string = crypto.randomUUID()): Promise<AcceptedDto> { return this.request('register', body, accessToken, idempotencyKey); }
  createAuthSession(body: Credentials, accessToken?: string, idempotencyKey: string = crypto.randomUUID()): Promise<AuthSessionDto> { return this.request('session', body, accessToken, idempotencyKey); }
  refreshAuthSession(accessToken?: string, idempotencyKey: string = crypto.randomUUID()): Promise<AuthSessionDto> { return this.request('refresh', undefined, accessToken, idempotencyKey); }
  logoutSession(accessToken?: string, idempotencyKey: string = crypto.randomUUID()): Promise<void> { return this.request('logout', undefined, accessToken, idempotencyKey); }
  verifyEmail(body: OneTimeSecret, accessToken?: string, idempotencyKey: string = crypto.randomUUID()): Promise<void> { return this.request('verify-email', body, accessToken, idempotencyKey); }
  requestPasswordReset(body: EmailDto, accessToken?: string, idempotencyKey: string = crypto.randomUUID()): Promise<AcceptedDto> { return this.request('password-reset/request', body, accessToken, idempotencyKey); }
  completePasswordReset(body: ResetPassword, accessToken?: string, idempotencyKey: string = crypto.randomUUID()): Promise<void> { return this.request('password-reset/complete', body, accessToken, idempotencyKey); }
  establishRecentAuthentication(body: RecentAuthRequest, accessToken?: string, idempotencyKey: string = crypto.randomUUID()): Promise<void> { return this.request('recent', body, accessToken, idempotencyKey); }
  listAuthSessions(accessToken: string): Promise<SessionListDto> { return this.request('sessions', undefined, accessToken, undefined, 'GET'); }
  revokeAuthSession(id: string, accessToken: string, idempotencyKey = crypto.randomUUID()): Promise<void> { return this.request('sessions/{id}/revoke'.replace('{id}', encodeURIComponent(id)), undefined, accessToken, idempotencyKey); }
}

export const MEMENTO_DEVICE_SIGNATURE_PROTOCOL = "memento-device-signature-v1";
export const MEMENTO_DEVICE_CLOCK_SKEW_MS = 300000;

export const MEMENTO_API_OPERATIONS = [
  'getHealth',
  'getReadiness',
  'registerAccount',
  'verifyEmail',
  'createAuthSession',
  'logoutSession',
  'refreshAuthSession',
  'requestPasswordReset',
  'completePasswordReset',
  'establishRecentAuthentication',
  'listAuthSessions',
  'revokeAuthSession',
  'listDevices',
  'registerDevice',
  'updateDevice',
  'revokeDevice',
  'rotateDeviceKey',
  'pullDeviceCommands',
  'createDeviceCommand',
  'cancelDeviceCommand',
  'acknowledgeDeviceCommand',
  'getSettings',
  'updateSettings',
  'createExpirationRule',
  'updateExpirationRule',
  'deleteExpirationRule',
  'listHistory',
  'listLibrary',
  'registerMediaItem',
  'getMediaItem',
  'updateMediaExpiration',
  'extendMediaExpiration',
  'keepMediaForever',
  'listCalendar',
  'getCalendarDate',
  'listOpenLifecycleReviews',
  'createCleanupBatch',
  'getCleanupBatch',
  'lookupAndroidCleanup',
  'confirmAndroidCleanup',
  'recordAndroidReceipt',
  'confirmCleanup',
  'skipCleanupItem',
  'restoreOperation',
  'permanentlyDeleteOperation',
  'pushSyncEvents',
  'pullSyncEvents',
  'createVaultUpload',
  'writeVaultCiphertext',
  'completeVaultUpload',
  'getVaultDownload',
  'listNotifications',
  'deleteVaultObject',
  'requestAccountExport',
  'requestAccountDeletion',
] as const;

export type MementoApiOperationId = (typeof MEMENTO_API_OPERATIONS)[number];

export interface MementoGeneratedClientConfig {
  readonly baseUrl: string;
}
