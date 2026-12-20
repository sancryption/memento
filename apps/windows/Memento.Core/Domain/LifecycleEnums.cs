namespace Memento.Core.Domain;

/// <summary>
/// Canonical lifecycle states from Section 8.1 / Section 10 of the architecture specification.
/// EXPIRING_SOON is a derived display state and must not replace EXPIRED eligibility semantics.
/// </summary>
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

public enum MediaType
{
    Image,
    Video,
    Document,
    Other,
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
