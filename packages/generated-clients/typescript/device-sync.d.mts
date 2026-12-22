// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: b7af9677ccbfd136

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
