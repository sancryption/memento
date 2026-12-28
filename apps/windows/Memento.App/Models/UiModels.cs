using Memento.Core.Abstractions;
using Memento.Core.Domain;

namespace Memento.App.Models;

public enum AppDestination
{
    Library,
    Timeline,
    Review,
    Devices,
    Settings,
}

public enum LibraryCollectionFilter
{
    All,
    ReviewQueue,
    ExpiringSoon,
    Temporary,
    KeptForever,
    Screenshots,
    Photos,
    Videos,
}

public enum LibrarySortMode
{
    NewestObserved,
    ExpirationSoonest,
    LargestFirst,
    NameAscending,
}

public enum ReviewSubTab
{
    Queue,
    Trash,
    History,
}

public enum SettingsSubTab
{
    General,
    Appearance,
    Privacy,
    Security,
    Accessibility,
    Storage,
}

public enum MediaPreviewState
{
    NoSelection,
    Loading,
    PreviewAvailable,
    PrivacyHidden,
    UnsupportedMedia,
    MissingFile,
    PermissionDenied,
    PreviewFailure,
}

public sealed record MediaLifecyclePresentation(
    string Label,
    string SemanticKey,
    bool IsWarningDotVisible);

public static class LifecyclePresentationHelper
{
    public static MediaLifecyclePresentation Describe(
        LifecycleState state,
        LocationAvailability availability,
        bool isExpiringSoon = false)
    {
        if (availability == LocationAvailability.Missing)
            return new("Missing on device", "Muted", false);
        if (availability == LocationAvailability.PermissionRequired)
            return new("Permission required", "Warning", true);
        if (availability == LocationAvailability.Unavailable)
            return new("Unavailable", "Muted", false);
        if (availability == LocationAvailability.Excluded)
            return new("Folder disabled", "Muted", false);
        if (availability == LocationAvailability.Pending)
            return new("Checking stability", "Muted", false);

        if (isExpiringSoon && state == LifecycleState.Active)
            return new("Expiring soon", "Warning", true);

        return state switch
        {
            LifecycleState.Expired or LifecycleState.AwaitingUserReview => new("Eligible for review", "Attention", true),
            LifecycleState.KeptForever => new("Kept Forever", "Protected", true),
            LifecycleState.Active => new("Scheduled", "Muted", false),
            LifecycleState.Trashed => new("In Recycle Bin", "Muted", false),
            LifecycleState.Restored => new("Restored", "Success", true),
            LifecycleState.Missing => new("Missing on device", "Muted", false),
            LifecycleState.Failed => new("Failed", "Danger", true),
            LifecycleState.UserConfirmed or LifecycleState.TrashPending => new("Pending execution", "Info", true),
            LifecycleState.AwaitingPlatformApproval => new("Awaiting approval", "Muted", false),
            LifecycleState.PermanentlyDeleted => new("Permanently deleted", "Danger", false),
            LifecycleState.DeviceRevoked => new("Device revoked", "Danger", true),
            _ => new("Awaiting decision", "Muted", false),
        };
    }
}

public sealed record CalendarDayCell(
    DateOnly Date,
    bool IsCurrentMonth,
    bool IsToday,
    bool IsSelected,
    int TotalCount,
    int ExpiringCount,
    int OverdueCount)
{
    public string CountLabel => TotalCount == 1 ? "1 item" : $"{TotalCount} items";
}

public sealed record WatchRootSummary(
    Guid Id,
    string DisplayPath,
    bool Enabled,
    bool Recursive,
    string Status,
    int ReadyCount,
    int PendingCount,
    string? LastError);

public sealed record LocalOperationHistoryRow(
    Guid Id,
    string Scope,
    string Stage,
    string StartedAt,
    string? CheckpointAt,
    bool Acknowledged,
    string StatusSummary);

public sealed record ConnectedDeviceRow(
    string DeviceId,
    string Name,
    string Platform,
    string PlatformVersion,
    string AppVersion,
    string Status,
    string Availability,
    string CapabilitiesSummary,
    string LastSeenSummary,
    bool IsCurrentDevice);

public sealed record ExpirationPresetOption(
    string Code,
    string Label,
    string Description);

public sealed record ReviewBatchRow(
    string BatchId,
    string DeviceId,
    string ReviewDate,
    int TotalCount,
    string KnownTotalBytesDisplay,
    int UnknownSizeCount,
    bool IsWindowsCleanupDisabled);
