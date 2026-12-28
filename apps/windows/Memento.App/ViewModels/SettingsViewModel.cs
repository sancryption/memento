using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using Memento.App.Models;
using Memento.App.Services;

namespace Memento.App.ViewModels;

public sealed partial class SettingsViewModel : ObservableObject
{
    private readonly ThemeService themeService;

    public SettingsViewModel(ThemeService themeService)
    {
        this.themeService = themeService;
        SelectedTheme = themeService.Preferences.Theme;
        ReducedMotionOverride = themeService.Preferences.ReducedMotionOverride;
        PrivacyBlurDefault = themeService.Preferences.PrivacyBlurDefault;
        ReplayOpeningOnLaunch = themeService.Preferences.ReplayOpeningOnLaunch;
        SelectedDensity = themeService.Preferences.Density;
        DefaultTimezone = themeService.Preferences.DefaultTimezone;
        DefaultExpirationPreset = themeService.Preferences.DefaultExpirationPreset;
        AvailableTimezones = TimeZoneInfo.GetSystemTimeZones().Select(tz => tz.Id).ToArray();
    }

    public IReadOnlyList<string> AvailableTimezones { get; }

    [ObservableProperty] private SettingsSubTab activeTab = SettingsSubTab.General;
    [ObservableProperty] private AppThemePreference selectedTheme;
    [ObservableProperty] private bool reducedMotionOverride;
    [ObservableProperty] private bool privacyBlurDefault;
    [ObservableProperty] private bool replayOpeningOnLaunch;
    [ObservableProperty] private AppGalleryDensity selectedDensity;
    [ObservableProperty] private string defaultTimezone;
    [ObservableProperty] private string defaultExpirationPreset;
    [ObservableProperty] private int cachedThumbnailCount;
    [ObservableProperty] private string? feedbackMessage;

    public bool IsHighContrastActive => themeService.IsHighContrastActive;
    public bool IsWindowsAnimationEnabled => System.Windows.SystemParameters.ClientAreaAnimation;
    public string VaultFeatureStatus => "Unavailable (Phase 11 · feature flag false)";
    public string CleanupFeatureStatus => "Disabled (Phase 6 fail-closed · no WINDOWS_CLEANUP_V1)";
    public string BrowserPushStatus => "Unavailable (feature flag false)";

    [RelayCommand]
    public void SwitchTab(SettingsSubTab tab) => ActiveTab = tab;

    partial void OnSelectedThemeChanged(AppThemePreference value)
    {
        themeService.ApplyTheme(value);
        FeedbackMessage = $"Theme updated to {value}.";
    }

    partial void OnReducedMotionOverrideChanged(bool value)
    {
        themeService.SetReducedMotionOverride(value);
        FeedbackMessage = value ? "Reduced motion enabled." : "Reduced motion follows Windows setting.";
    }

    partial void OnPrivacyBlurDefaultChanged(bool value)
    {
        themeService.Preferences.PrivacyBlurDefault = value;
        themeService.SavePreferences();
    }

    partial void OnReplayOpeningOnLaunchChanged(bool value)
    {
        themeService.Preferences.ReplayOpeningOnLaunch = value;
        themeService.SavePreferences();
    }

    partial void OnSelectedDensityChanged(AppGalleryDensity value)
    {
        themeService.Preferences.Density = value;
        themeService.SavePreferences();
    }

    partial void OnDefaultTimezoneChanged(string value)
    {
        themeService.Preferences.DefaultTimezone = value;
        themeService.SavePreferences();
    }

    partial void OnDefaultExpirationPresetChanged(string value)
    {
        themeService.Preferences.DefaultExpirationPreset = value;
        themeService.SavePreferences();
    }
}
