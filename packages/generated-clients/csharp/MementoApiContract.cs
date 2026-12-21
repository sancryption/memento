// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: 9a4c48d411e02b27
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
    string availability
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
    public const string ContractHash = "9a4c48d411e02b27";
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
        "createDeviceCommand",
        "acknowledgeDeviceCommand",
        "getSettings",
        "updateSettings",
        "createExpirationRule",
        "updateExpirationRule",
        "deleteExpirationRule",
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
