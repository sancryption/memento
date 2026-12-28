using Memento.App.Controls.Brand;
using Memento.App.Models;
using Memento.App.Services;
using Memento.App.ViewModels;
using Memento.Core.Abstractions;
using Memento.Core.Domain;
using Xunit;

namespace Memento.Tests;

public sealed class WindowsUiTests
{
    [Fact]
    public void MotionTokensMatchApprovedOpeningChoreography()
    {
        Assert.Equal(1920, MotionTokens.TotalOpeningChoreographyMs);
        Assert.Equal(780, MotionTokens.OpeningExitCurtainMs);
        Assert.Equal(0, MotionTokens.LogoPrimaryDelayMs);
        Assert.Equal(1100, MotionTokens.LogoPrimaryDurationMs);
        Assert.Equal(380, MotionTokens.LogoSecondaryDelayMs);
        Assert.Equal(900, MotionTokens.LogoSecondaryDurationMs);
        Assert.Equal(520, MotionTokens.EyebrowDelayMs);
        Assert.Equal(760, MotionTokens.EyebrowDurationMs);
        Assert.Equal(680, MotionTokens.WordmarkDelayMs);
        Assert.Equal(880, MotionTokens.WordmarkDurationMs);
        Assert.Equal(980, MotionTokens.HairlineRuleDelayMs);
        Assert.Equal(720, MotionTokens.HairlineRuleDurationMs);
        Assert.Equal(1220, MotionTokens.SubtitleDelayMs);
        Assert.Equal(500, MotionTokens.SubtitleDurationMs);
        Assert.Equal(1420, MotionTokens.EnterButtonDelayMs);
        Assert.Equal(500, MotionTokens.EnterButtonDurationMs);
        Assert.Equal(12.0, MotionTokens.MaxOpticalBlurPx);
        Assert.Equal(4, MotionTokens.MaxSimultaneousBlurNodes);
    }

    [Fact]
    public void BrandLogoContractIs64x64TemporaryPlaceholder()
    {
        Assert.Equal(64.0, BrandLogoMark.ArtworkSize);
        Assert.True(BrandLogoMark.IsTemporaryPlaceholder);
    }

    [Fact]
    public void NativeCleanupRemainsDisabledEvenWhenConfirmationTyped()
    {
        var vm = new CleanupReviewViewModel();
        Assert.False(CleanupReviewViewModel.IsNativeCleanupExecutionEnabled);
        Assert.False(vm.IsExecutionEnabled);

        vm.OpenPermanentDeleteAuthorization();
        Assert.True(vm.IsPermanentDeletePromptOpen);
        Assert.False(vm.CanExecutePermanentDelete);

        vm.PermanentDeleteConfirmationText = "PERMANENTLY_DELETE";
        vm.IsRecentAuthVerified = true;
        Assert.False(vm.CanExecutePermanentDelete);
    }

    [Fact]
    public void LibraryViewModelFiltersSortsAndSummarizesSelection()
    {
        var cache = new ThumbnailCacheService();
        var vm = new LibraryViewModel(cache);
        var now = DateTimeOffset.UtcNow;

        var screenshot = new MediaItemViewModel(
            Guid.NewGuid(), Guid.NewGuid(), @"C:\Media\screenshot_01.png",
            MediaType.Image, 1024 * 1024, now.AddHours(-3), now.AddHours(-3), now.AddMinutes(-10),
            LocationAvailability.Available, LifecycleState.Active, 1, now.AddHours(6), "UTC", false);

        var video = new MediaItemViewModel(
            Guid.NewGuid(), Guid.NewGuid(), @"C:\Media\clip.mp4",
            MediaType.Video, 5 * 1024 * 1024, now.AddDays(-2), now.AddDays(-2), now.AddMinutes(-5),
            LocationAvailability.Available, LifecycleState.Expired, 2, now.AddHours(-1), "UTC", true);

        var kept = new MediaItemViewModel(
            Guid.NewGuid(), Guid.NewGuid(), @"C:\Media\family_photo.jpg",
            MediaType.Image, 2 * 1024 * 1024, now.AddDays(-10), now.AddDays(-10), now.AddMinutes(-20),
            LocationAvailability.Available, LifecycleState.KeptForever, 1, null, "UTC", false);

        vm.ReplaceItems([screenshot, video, kept]);
        Assert.Equal(3, vm.TotalCount);
        Assert.Equal(1, vm.ReviewEligibleCount);

        vm.SelectCollection(LibraryCollectionFilter.KeptForever);
        Assert.Single(vm.VisibleItems);
        Assert.Equal("family_photo.jpg", vm.VisibleItems[0].FileName);

        vm.SelectCollection(LibraryCollectionFilter.All);
        vm.SearchQuery = "clip";
        Assert.Single(vm.VisibleItems);
        Assert.Equal("clip.mp4", vm.VisibleItems[0].FileName);

        vm.SearchQuery = "";
        vm.ToggleSelectItem(video);
        vm.ToggleSelectItem(kept);
        Assert.Equal(2, vm.SelectedCount);
        Assert.Equal("7.0 MB", vm.SelectedSizeDisplay);

        vm.ClearSelection();
        Assert.Equal(0, vm.SelectedCount);
    }

    [Fact]
    public void CustomExpirationResolverRejectsPastAndBeyond365Days()
    {
        var now = new DateTimeOffset(2026, 12, 25, 12, 0, 0, TimeSpan.Zero);
        var (okPast, _, _) = TimelineViewModel.ResolveLocalDateTime("2026-12-25", "11:00", TimeZoneInfo.Utc, now);
        Assert.False(okPast);

        var (okFar, _, _) = TimelineViewModel.ResolveLocalDateTime("2028-01-15", "12:00", TimeZoneInfo.Utc, now);
        Assert.False(okFar);

        var (okValid, utc, preview) = TimelineViewModel.ResolveLocalDateTime("2026-12-30", "23:59", TimeZoneInfo.Utc, now);
        Assert.True(okValid);
        Assert.NotNull(utc);
        Assert.Contains("UTC", preview, StringComparison.Ordinal);
    }

    [Fact]
    public void LifecyclePresentationNeverLabelsExpirationAsDeletion()
    {
        var expired = LifecyclePresentationHelper.Describe(LifecycleState.Expired, LocationAvailability.Available);
        Assert.Equal("Eligible for review", expired.Label);
        Assert.DoesNotContain("delete", expired.Label, StringComparison.OrdinalIgnoreCase);

        var expiring = LifecyclePresentationHelper.Describe(LifecycleState.Active, LocationAvailability.Available, isExpiringSoon: true);
        Assert.Equal("Expiring soon", expiring.Label);

        var missing = LifecyclePresentationHelper.Describe(LifecycleState.Active, LocationAvailability.Missing);
        Assert.Equal("Missing on device", missing.Label);
    }

    [Fact]
    public void ThemeServicePersistsPreferencesAndToggles()
    {
        var tempPath = Path.Combine(Path.GetTempPath(), $"memento-ui-prefs-{Guid.NewGuid():N}.json");
        try
        {
            var svc = new ThemeService(tempPath);
            svc.ApplyTheme(AppThemePreference.Dark);
            Assert.True(svc.IsDarkActive);

            var reloaded = new ThemeService(tempPath);
            Assert.Equal(AppThemePreference.Dark, reloaded.Preferences.Theme);
        }
        finally
        {
            if (File.Exists(tempPath)) File.Delete(tempPath);
        }
    }

    [Fact]
    public void ByteSizeFormatterFormatsHumanReadableValues()
    {
        Assert.Equal("Unknown", ByteSizeFormatter.Format(-1));
        Assert.Equal("512 B", ByteSizeFormatter.Format(512));
        Assert.Equal("2 KB", ByteSizeFormatter.Format(2048));
        Assert.Equal("1.5 MB", ByteSizeFormatter.Format((long)(1.5 * 1024 * 1024)));
    }
}
