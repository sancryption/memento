using System.IO;
using System.Windows.Media.Imaging;
using CommunityToolkit.Mvvm.ComponentModel;
using Memento.App.Models;
using Memento.App.Services;
using Memento.Core.Abstractions;
using Memento.Core.Domain;

namespace Memento.App.ViewModels;

public sealed partial class MediaItemViewModel : ObservableObject
{
    private CancellationTokenSource? thumbnailCts;

    public MediaItemViewModel(
        Guid id,
        Guid rootId,
        string displayPath,
        MediaType type,
        long sizeBytes,
        DateTimeOffset createdAt,
        DateTimeOffset modifiedAt,
        DateTimeOffset lastObservedAt,
        LocationAvailability availability,
        LifecycleState lifecycle,
        int localVersion,
        DateTimeOffset? expiresAt,
        string decisionTimezone,
        bool isTallFrame, string? captureStatus = null)
    {
        CaptureStatus = captureStatus;
        Id = id;
        RootId = rootId;
        DisplayPath = displayPath;
        FileName = string.IsNullOrWhiteSpace(displayPath) ? id.ToString("N")[..8] : Path.GetFileName(displayPath);
        Extension = string.IsNullOrWhiteSpace(displayPath) ? "" : Path.GetExtension(displayPath).ToLowerInvariant();
        Type = type;
        SizeBytes = sizeBytes;
        CreatedAt = createdAt;
        ModifiedAt = modifiedAt;
        LastObservedAt = lastObservedAt;
        Availability = availability;
        Lifecycle = lifecycle;
        LocalVersion = localVersion;
        ExpiresAt = expiresAt;
        DecisionTimezone = decisionTimezone;
        IsTallFrame = isTallFrame;
        IsScreenshotHint = FileName.Contains("screenshot", StringComparison.OrdinalIgnoreCase)
            || FileName.Contains("capture", StringComparison.OrdinalIgnoreCase)
            || FileName.Contains("screen_", StringComparison.OrdinalIgnoreCase);

        SizeDisplay = ByteSizeFormatter.Format(sizeBytes);
        RefreshPresentation();
    }

    public string? CaptureStatus { get; }
    public bool CanSchedule => CaptureStatus == "Pending" && Availability == LocationAvailability.Available;
    public Guid Id { get; }
    public Guid RootId { get; }
    public string DisplayPath { get; }
    public string FileName { get; }
    public string Extension { get; }
    public MediaType Type { get; }
    public long SizeBytes { get; }
    public string SizeDisplay { get; }
    public DateTimeOffset CreatedAt { get; }
    public DateTimeOffset ModifiedAt { get; }
    public DateTimeOffset LastObservedAt { get; }
    public LocationAvailability Availability { get; }
    public int LocalVersion { get; }
    public bool IsTallFrame { get; }
    public bool IsScreenshotHint { get; }
    public bool IsVideo => Type == MediaType.Video;

    [ObservableProperty] private LifecycleState lifecycle;
    [ObservableProperty] private DateTimeOffset? expiresAt;
    [ObservableProperty] private string decisionTimezone;
    [ObservableProperty] private bool isSelected;
    [ObservableProperty] private bool isPrivacyBlurred;
    [ObservableProperty] private BitmapSource? thumbnail;
    [ObservableProperty] private bool isThumbnailUnavailable;
    [ObservableProperty] private bool isThumbnailLoading;
    [ObservableProperty] private MediaPreviewState previewState = MediaPreviewState.NoSelection;
    [ObservableProperty] private string statusLabel = "";
    [ObservableProperty] private string semanticKey = "Muted";
    [ObservableProperty] private bool showStatusDot;
    [ObservableProperty] private string expiryShortDisplay = "";
    [ObservableProperty] private string expiryUtcDisplay = "Not scheduled";
    [ObservableProperty] private bool isExpiringSoon;
    [ObservableProperty] private bool isReviewEligible;

    public string TypeLabel => Type switch
    {
        MediaType.Image => IsScreenshotHint ? "Screenshot" : "Photo",
        MediaType.Video => "Video",
        MediaType.Document => "Document",
        _ => "Media",
    };

    public string ObservedDisplay => LastObservedAt.ToLocalTime().ToString("yyyy-MM-dd HH:mm");
    public string CreatedDisplay => CreatedAt.ToLocalTime().ToString("yyyy-MM-dd HH:mm");
    public string ModifiedDisplay => ModifiedAt.ToLocalTime().ToString("yyyy-MM-dd HH:mm");
    public string ShortIdDisplay => Id.ToString("D")[..8];

    public bool IsKeptForever => Lifecycle == LifecycleState.KeptForever;

    partial void OnIsPrivacyBlurredChanged(bool value) => UpdatePreviewState();
    partial void OnThumbnailChanged(BitmapSource? value) => UpdatePreviewState();
    partial void OnIsThumbnailUnavailableChanged(bool value) => UpdatePreviewState();
    partial void OnIsThumbnailLoadingChanged(bool value) => UpdatePreviewState();

    public void UpdatePreviewState()
    {
        PreviewState = ComputePreviewState(IsPrivacyBlurred, Availability, Thumbnail is not null, IsThumbnailLoading, IsThumbnailUnavailable);
    }

    public static MediaPreviewState ComputePreviewState(
        bool isPrivacyBlurred,
        LocationAvailability availability,
        bool hasThumbnail,
        bool isLoading,
        bool isUnavailable)
    {
        if (isPrivacyBlurred) return MediaPreviewState.PrivacyHidden;
        if (availability == LocationAvailability.Missing) return MediaPreviewState.MissingFile;
        if (availability == LocationAvailability.PermissionRequired) return MediaPreviewState.PermissionDenied;
        if (hasThumbnail) return MediaPreviewState.PreviewAvailable;
        if (isLoading) return MediaPreviewState.Loading;
        if (availability == LocationAvailability.Unavailable) return MediaPreviewState.PreviewFailure;
        if (isUnavailable) return MediaPreviewState.UnsupportedMedia;
        return MediaPreviewState.UnsupportedMedia;
    }

    public void RefreshPresentation()
    {
        var now = DateTimeOffset.UtcNow;
        IsExpiringSoon = Lifecycle == LifecycleState.Active
            && !IsKeptForever
            && ExpiresAt.HasValue
            && ExpiresAt.Value > now
            && (ExpiresAt.Value - now) <= TimeSpan.FromHours(24);

        IsReviewEligible = Lifecycle is LifecycleState.Expired or LifecycleState.AwaitingUserReview
            || (!IsKeptForever && ExpiresAt.HasValue && ExpiresAt.Value <= now && Lifecycle == LifecycleState.Active);

        var pres = LifecyclePresentationHelper.Describe(Lifecycle, Availability, IsExpiringSoon);
        StatusLabel = CaptureStatus switch
        {
            "Queued" => "Queued for sync",
            "Review" => "Changed · Review required",
            "Local" => pres.Label + " · Local only",
            _ => pres.Label
        };
        SemanticKey = pres.SemanticKey;
        ShowStatusDot = pres.IsWarningDotVisible;

        if (IsKeptForever)
        {
            ExpiryShortDisplay = "Kept Forever";
            ExpiryUtcDisplay = "Protected — no expiration";
        }
        else if (ExpiresAt.HasValue)
        {
            var local = ExpiresAt.Value.ToLocalTime();
            var delta = ExpiresAt.Value - now;
            ExpiryShortDisplay = delta <= TimeSpan.Zero
                ? "Due · Review"
                : delta.TotalHours < 1
                    ? $"{Math.Max(1, (int)delta.TotalMinutes)}m left"
                    : delta.TotalHours < 24
                        ? $"{(int)delta.TotalHours}h left"
                        : local.ToString("MMM d");
            ExpiryUtcDisplay = $"{ExpiresAt.Value:yyyy-MM-dd HH:mm} UTC";
        }
        else
        {
            ExpiryShortDisplay = Availability == LocationAvailability.Available
                ? "No expiry"
                : pres.Label;
            ExpiryUtcDisplay = "Not scheduled";
        }
        if (CaptureStatus is "Queued" or "Review" or "Local")
            ExpiryShortDisplay += CaptureStatus == "Queued" ? " · Queued" :
                CaptureStatus == "Review" ? " · Review" : " · Local";

        UpdatePreviewState();
    }

    public async Task EnsureThumbnailAsync(ThumbnailCacheService cache, int decodeWidth = 360)
    {
        if (Thumbnail is not null || IsThumbnailUnavailable || Availability == LocationAvailability.Missing)
        {
            UpdatePreviewState();
            return;
        }

        if (IsVideo)
        {
            IsThumbnailUnavailable = true;
            return;
        }

        thumbnailCts?.Cancel();
        thumbnailCts?.Dispose();
        thumbnailCts = new CancellationTokenSource();
        var token = thumbnailCts.Token;
        IsThumbnailLoading = true;

        try
        {
            var img = await cache.LoadAsync(DisplayPath, decodeWidth, token);
            if (!token.IsCancellationRequested)
            {
                Thumbnail = img;
                IsThumbnailUnavailable = img is null;
            }
        }
        catch (OperationCanceledException) { }
        finally
        {
            if (!token.IsCancellationRequested)
                IsThumbnailLoading = false;
        }
    }

    public void CancelThumbnailLoad()
    {
        thumbnailCts?.Cancel();
        thumbnailCts?.Dispose();
        thumbnailCts = null;
    }
}
