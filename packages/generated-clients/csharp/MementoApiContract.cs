// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: a6da79d9f35410d8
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

public static class MementoApiContract
{
    public const string ContractHash = "a6da79d9f35410d8";
    public static readonly string[] Operations =
    [
        "getHealth",
        "getReadiness",
        "createAuthSession",
        "logoutSession",
        "refreshAuthSession",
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
        "completeVaultUpload",
        "getVaultDownload",
        "deleteVaultObject",
        "requestAccountExport",
        "requestAccountDeletion",
    ];
}
