// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: 818928132fdeafce
namespace Memento.Generated;

public enum Platform
{
    Windows,
    Android,
    Web,
}

public enum DeviceStatus
{
    Pending,
    Active,
    Revoked,
    Lost,
    Deleted,
}

public enum MediaType
{
    Image,
    Video,
    Document,
    Other,
}

public enum LifecycleState
{
    Detected,
    StabilityCheck,
    AwaitingDecision,
    Active,
    ExpiringSoon,
    Expired,
    AwaitingUserReview,
    UserConfirmed,
    AwaitingPlatformApproval,
    TrashPending,
    Trashed,
    Restored,
    Missing,
    Failed,
    KeptForever,
    PermanentlyDeleted,
    DeviceRevoked,
}

public enum OperationType
{
    Trash,
    Restore,
    PermanentDelete,
    VaultUpload,
    VaultDelete,
}

public enum OperationStatus
{
    Created,
    Queued,
    Running,
    Succeeded,
    Failed,
    Cancelled,
    Expired,
}

public enum CommandStatus
{
    Created,
    Delivered,
    Acknowledged,
    Succeeded,
    Failed,
    Expired,
    Cancelled,
}

public enum CleanupBatchStatus
{
    Open,
    PartiallyConfirmed,
    Confirmed,
    Completed,
    Dismissed,
}

public enum SyncDirection
{
    Push,
    Pull,
}

public enum ConfirmationToken
{
    MoveToRecoverableTrash,
}

public enum JobStatus
{
    Ready,
    Leased,
    Succeeded,
    RetryWait,
    Dead,
    Cancelled,
}

public enum NotificationChannel
{
    InApp,
    WindowsLocal,
    AndroidLocal,
    WebSse,
    Development,
}

public enum VaultStorageKind
{
    LocalManaged,
    UserDirectory,
}
public sealed record Credentials(
    string email,
    string password
);

public sealed record OneTimeSecret(
    string token
);

public sealed record ResetPassword(
    string token,
    string newPassword
);

public sealed record RecentAuthRequest(
    string password
);

public sealed record AuthSessionDto(
    string accessToken,
    string expiresAt,
    string userId
);

public sealed record SessionDto(
    string id,
    string createdAt,
    string expiresAt,
    string? recentAuthAt
);

public sealed record AcceptedDto(
    bool accepted
);

public sealed record ErrorDto(
    string code,
    string message
);

public sealed record EmailDto(
    string email
);

public sealed record SessionListDto(
    SessionDto[] data
);
public sealed record LibraryLocation(
    string deviceId,
    string availability
);

public sealed record LibraryItem(
    string itemId,
    string state,
    int version,
    string? byteSize,
    string? expiresAt,
    string decisionTimezone,
    bool keepForever,
    LibraryLocation[] locations
);

public sealed record HistoryEntry(
    string id,
    string recordedAt,
    string @event,
    string? outcome = null
);

public sealed record LibraryPage(
    LibraryItem[] items,
    string? nextCursor
);

public sealed record LibraryEnvelope(
    LibraryPage data,
    string requestId
);

public sealed record HistoryPage(
    HistoryEntry[] items,
    string? nextCursor
);

public sealed record HistoryEnvelope(
    HistoryPage data,
    string requestId
);

public sealed record AndroidStatusDto(
    string serverOrigin,
    string itemId,
    string operation,
    int expectedVersion,
    string deviceId,
    string reviewId,
    string status,
    string? operationId = null,
    string? expiresAt = null
);

public sealed record AndroidStatusEnvelope(
    AndroidStatusDto data,
    string requestId
);

public sealed record AndroidConfirmationRequest(
    string serverOrigin,
    string itemId,
    string operation,
    int expectedVersion,
    string referenceId,
    int expectedObservationVersion,
    string reviewId
);

public sealed record AndroidFreezeDto(
    string serverOrigin,
    string itemId,
    string operation,
    int expectedVersion,
    string operationId,
    string deviceId,
    string reviewId,
    string expiresAt
);

public sealed record AndroidReceiptRequest(
    string serverOrigin,
    string itemId,
    string operation,
    int expectedVersion,
    string operationId,
    string receiptId,
    string outcome
);

public sealed record AndroidDeliveryDto(
    string operationId,
    string receiptId
);

public sealed record AndroidFreezeEnvelope(
    AndroidFreezeDto data,
    string requestId
);

public sealed record AndroidDeliveryEnvelope(
    AndroidDeliveryDto data,
    string requestId
);

public sealed record LifecycleItemDto(
    string itemId,
    int version,
    string state,
    bool isProtected,
    bool keepForever,
    string? expiresAt,
    string decisionTimezone,
    string? expirationStatus
);

public sealed record LifecycleItemEnvelope(
    LifecycleItemDto data,
    string requestId
);

public sealed record ExpirationDecisionRequest(
    int expectedVersion,
    string preset,
    string decisionTimezone,
    int? durationMinutes = null,
    string? expiresAt = null,
    string? localDateTime = null
);

public sealed record KeepForeverRequest(
    int expectedVersion
);

public sealed record CleanupSelectionDto(
    string itemId,
    int expectedVersion,
    int expectedObservationVersion
);

public sealed record ConfirmCleanupRequest(
    CleanupSelectionDto[] selectedItems,
    string confirmationText
);

public sealed record CleanupOperationAcceptedDto(
    string operationId,
    string commandId,
    string itemId,
    string deviceId,
    string status,
    string expiresAt,
    int expectedVersion
);

public sealed record CleanupConfirmationDto(
    string confirmationId,
    string batchId,
    CleanupOperationAcceptedDto[] operations
);

public sealed record CleanupConfirmationEnvelope(
    CleanupConfirmationDto data,
    string requestId
);

public sealed record RestoreCleanupOperationRequest(
    string deviceId,
    int expectedVersion
);

public sealed record PermanentlyDeleteCleanupOperationRequest(
    int expectedVersion,
    string confirmationText
);

public sealed record LifecycleDecisionDto(
    string itemId,
    int version,
    string state,
    bool keepForever,
    string? expiresAt,
    string? decisionTimezone,
    string? resolvedOffset
);

public sealed record LifecycleDecisionEnvelope(
    LifecycleDecisionDto data,
    string requestId
);

public sealed record LifecycleReviewItemDto(
    string itemId,
    int expectedVersion,
    string expiresAt,
    string decisionTimezone,
    string? byteSize,
    string availability,
    int? expectedObservationVersion = null
);

public sealed record LifecycleReviewDto(
    string batchId,
    string deviceId,
    string reviewDate,
    int totalCount,
    string knownTotalBytes,
    int unknownSizeCount,
    LifecycleReviewItemDto[] items,
    string? nextCursor
);

public sealed record LifecycleReviewEnvelope(
    LifecycleReviewDto data,
    string requestId
);

public sealed record LifecycleReviewReferenceDto(
    string batchId,
    string deviceId,
    string reviewDate
);

public sealed record LifecycleReviewListDto(
    LifecycleReviewReferenceDto[] items,
    string? nextCursor
);

public sealed record LifecycleReviewListEnvelope(
    LifecycleReviewListDto data,
    string requestId
);

public sealed record DeviceSummaryDto(
    string deviceId,
    string name,
    string platform,
    string platformVersion,
    string appVersion,
    string[] capabilities,
    string status,
    string availability,
    string? lastSeenAt,
    string lastSyncSequence,
    string? revokedAt
);

public sealed record SignedDeviceCommandDto(
    string commandId,
    string deviceId,
    string confirmationId,
    string itemId,
    int expectedVersion,
    string type,
    string expiresAt,
    string keyId,
    string signature,
    string status,
    int? expectedObservationVersion = null,
    string? sourceOperationId = null,
    string? recentAuthAt = null
);

public sealed record DeviceCommandAcknowledgement(
    string commandId,
    string deviceId,
    string resultEventId,
    string status,
    string clientOccurredAt,
    int expectedVersion,
    string? executionStartedAt = null,
    string? receiptId = null,
    bool? restoreAvailable = null,
    string? failureReason = null
);

public sealed record DeviceChallengeDto(
    string challengeId,
    string userId,
    string deviceId,
    string keyId,
    string publicKey,
    string expiresAt,
    string nonce
);

public sealed record DeviceLifecycleEvent(
    string clientEventId,
    string itemId,
    int baseVersion,
    string action,
    string clientOccurredAt,
    string clientTimezone,
    string idempotencyKey,
    ExpirationDecisionRequest? decision = null
);

public sealed record DeviceSyncPushRequest(
    string? cursor = null,
    DeviceLifecycleEvent[]? events = null,
    DeviceObservationEvent[]? observations = null
);

public sealed record MediaObservation(
    string mediaType,
    string byteSize,
    string createdAt,
    string modifiedAt,
    string availability
);

public sealed record DeviceObservationEvent(
    string clientEventId,
    string itemId,
    int baseVersion,
    string clientOccurredAt,
    string idempotencyKey,
    MediaObservation observation
);

public sealed record SyncObservationEvent(
    string eventId,
    string clientEventId,
    string deviceId,
    string sequence,
    string eventType,
    string itemId,
    int version,
    string occurredAt,
    MediaObservation observation
);

public sealed record DeviceSyncPushResult(
    string clientEventId,
    string status,
    string? sequence,
    string? errorCode
);

public sealed record SyncLifecycleMetadata(
    string itemId,
    int version,
    string decision,
    string? fromState,
    string state,
    string occurredAt,
    string? expiresAt,
    string? decisionTimezone,
    string? clientOccurredAt = null,
    string? clientTimezone = null
);

public sealed record SyncLifecycleEvent(
    string eventId,
    string clientEventId,
    string? deviceId,
    string sequence,
    string eventType,
    SyncLifecycleMetadata metadata
);

public sealed record DeviceSyncPullResult(
    SyncLifecycleEvent[] events,
    string nextCursor,
    bool hasMore,
    SyncObservationEvent[]? observations = null
);
public interface IMementoAuthTransport { System.Threading.Tasks.Task<T> Post<T>(string path, object? body, string? accessToken, string idempotencyKey); System.Threading.Tasks.Task<T> Get<T>(string path, string accessToken); }
public sealed class MementoAuthClient(IMementoAuthTransport transport) {
    public System.Threading.Tasks.Task<AcceptedDto> registerAccount(Credentials body, string? accessToken = null, string? idempotencyKey = null) => transport.Post<AcceptedDto>("/auth/register", body, accessToken, idempotencyKey ?? System.Guid.NewGuid().ToString());
    public System.Threading.Tasks.Task<AuthSessionDto> createAuthSession(Credentials body, string? accessToken = null, string? idempotencyKey = null) => transport.Post<AuthSessionDto>("/auth/session", body, accessToken, idempotencyKey ?? System.Guid.NewGuid().ToString());
    public System.Threading.Tasks.Task<AuthSessionDto> refreshAuthSession(string? accessToken = null, string? idempotencyKey = null) => transport.Post<AuthSessionDto>("/auth/refresh", null, accessToken, idempotencyKey ?? System.Guid.NewGuid().ToString());
    public System.Threading.Tasks.Task<object?> logoutSession(string? accessToken = null, string? idempotencyKey = null) => transport.Post<object?>("/auth/logout", null, accessToken, idempotencyKey ?? System.Guid.NewGuid().ToString());
    public System.Threading.Tasks.Task<object?> verifyEmail(OneTimeSecret body, string? accessToken = null, string? idempotencyKey = null) => transport.Post<object?>("/auth/verify-email", body, accessToken, idempotencyKey ?? System.Guid.NewGuid().ToString());
    public System.Threading.Tasks.Task<AcceptedDto> requestPasswordReset(EmailDto body, string? accessToken = null, string? idempotencyKey = null) => transport.Post<AcceptedDto>("/auth/password-reset/request", body, accessToken, idempotencyKey ?? System.Guid.NewGuid().ToString());
    public System.Threading.Tasks.Task<object?> completePasswordReset(ResetPassword body, string? accessToken = null, string? idempotencyKey = null) => transport.Post<object?>("/auth/password-reset/complete", body, accessToken, idempotencyKey ?? System.Guid.NewGuid().ToString());
    public System.Threading.Tasks.Task<object?> establishRecentAuthentication(RecentAuthRequest body, string? accessToken = null, string? idempotencyKey = null) => transport.Post<object?>("/auth/recent", body, accessToken, idempotencyKey ?? System.Guid.NewGuid().ToString());
    public System.Threading.Tasks.Task<SessionListDto> listAuthSessions(string accessToken) => transport.Get<SessionListDto>("/auth/sessions", accessToken);
    public System.Threading.Tasks.Task<object?> revokeAuthSession(string id, string accessToken, string idempotencyKey) => transport.Post<object?>("/auth/sessions/{id}/revoke".Replace("{id}", System.Uri.EscapeDataString(id)), null, accessToken, idempotencyKey);
}

public static class MementoApiContract
{
    public const string ContractHash = "818928132fdeafce";
    public const string DeviceSignatureProtocol = "memento-device-signature-v1";
    public const int DeviceClockSkewMs = 300000;
    public static readonly string[] Operations =
    [
        "getHealth",
        "getReadiness",
        "registerAccount",
        "verifyEmail",
        "createAuthSession",
        "logoutSession",
        "refreshAuthSession",
        "requestPasswordReset",
        "completePasswordReset",
        "establishRecentAuthentication",
        "listAuthSessions",
        "revokeAuthSession",
        "listDevices",
        "registerDevice",
        "updateDevice",
        "revokeDevice",
        "rotateDeviceKey",
        "pullDeviceCommands",
        "createDeviceCommand",
        "cancelDeviceCommand",
        "acknowledgeDeviceCommand",
        "getSettings",
        "updateSettings",
        "createExpirationRule",
        "updateExpirationRule",
        "deleteExpirationRule",
        "listHistory",
        "listLibrary",
        "registerMediaItem",
        "getMediaItem",
        "updateMediaExpiration",
        "extendMediaExpiration",
        "keepMediaForever",
        "listCalendar",
        "getCalendarDate",
        "listOpenLifecycleReviews",
        "createCleanupBatch",
        "getCleanupBatch",
        "lookupAndroidCleanup",
        "confirmAndroidCleanup",
        "recordAndroidReceipt",
        "confirmCleanup",
        "skipCleanupItem",
        "restoreOperation",
        "permanentlyDeleteOperation",
        "pushSyncEvents",
        "pullSyncEvents",
        "createVaultUpload",
        "writeVaultCiphertext",
        "completeVaultUpload",
        "getVaultDownload",
        "listNotifications",
        "deleteVaultObject",
        "requestAccountExport",
        "requestAccountDeletion",
    ];
}
