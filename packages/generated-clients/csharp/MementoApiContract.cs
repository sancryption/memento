// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: fc1a57e3ae965a77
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

public static class MementoApiContract
{
    public const string ContractHash = "fc1a57e3ae965a77";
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
