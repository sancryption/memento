using System.IO;
using System.Text.Json;
using System.Windows;
using Microsoft.Win32;

namespace Memento.App.Services;

public enum AppThemePreference
{
    Light,
    Dark,
    System,
}

public enum AppGalleryDensity
{
    Compact,
    Comfortable,
    Spacious,
}

public sealed class UiPreferences
{
    public AppThemePreference Theme { get; set; } = AppThemePreference.Light;
    public bool ReducedMotionOverride { get; set; }
    public bool PrivacyBlurDefault { get; set; }
    public bool ReplayOpeningOnLaunch { get; set; } = true;
    public AppGalleryDensity Density { get; set; } = AppGalleryDensity.Comfortable;
    public string DefaultTimezone { get; set; } = TimeZoneInfo.Local.Id;
    public string DefaultExpirationPreset { get; set; } = "7_DAYS";
    public double? WindowLeft { get; set; }
    public double? WindowTop { get; set; }
    public double WindowWidth { get; set; } = 1320;
    public double WindowHeight { get; set; } = 860;
    public bool WindowMaximized { get; set; }
}

public sealed class ThemeService
{
    private const string LightUri = "pack://application:,,,/Memento.App;component/Resources/ThemeLight.xaml";
    private const string DarkUri = "pack://application:,,,/Memento.App;component/Resources/ThemeDark.xaml";
    private static readonly JsonSerializerOptions JsonOptions = new() { WriteIndented = true };

    private readonly string preferencesPath;
    private ResourceDictionary? activeThemeDictionary;

    public ThemeService()
        : this(Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "Memento",
            "ui-preferences.json"))
    {
    }

    public ThemeService(string preferencesPath)
    {
        this.preferencesPath = preferencesPath;
        Preferences = LoadPreferences();
    }

    public UiPreferences Preferences { get; private set; }
    public bool IsDarkActive { get; private set; }
    public bool IsHighContrastActive => SystemParameters.HighContrast;

    /// <summary>
    /// Returns true when the user enabled the in-app reduced-motion override or Windows animations are disabled.
    /// </summary>
    public bool IsReducedMotion =>
        Preferences.ReducedMotionOverride || !SystemParameters.ClientAreaAnimation;

    public event EventHandler? ThemeChanged;

    public void ApplyTheme(AppThemePreference preference, bool persist = true)
    {
        Preferences.Theme = preference;
        bool useDark = preference switch
        {
            AppThemePreference.Dark => true,
            AppThemePreference.Light => false,
            _ => DetectSystemDarkMode(),
        };

        IsDarkActive = useDark;
        SwapThemeDictionary(useDark ? DarkUri : LightUri);

        if (persist)
            SavePreferences();

        ThemeChanged?.Invoke(this, EventArgs.Empty);
    }

    public void ToggleLightDark()
    {
        ApplyTheme(IsDarkActive ? AppThemePreference.Light : AppThemePreference.Dark);
    }

    public void SetReducedMotionOverride(bool enabled)
    {
        Preferences.ReducedMotionOverride = enabled;
        SavePreferences();
        ThemeChanged?.Invoke(this, EventArgs.Empty);
    }

    public void SavePreferences()
    {
        try
        {
            var dir = Path.GetDirectoryName(preferencesPath);
            if (!string.IsNullOrEmpty(dir))
                Directory.CreateDirectory(dir);
            File.WriteAllText(preferencesPath, JsonSerializer.Serialize(Preferences, JsonOptions));
        }
        catch (IOException) { }
        catch (UnauthorizedAccessException) { }
    }

    private void SwapThemeDictionary(string relativeUri)
    {
        var app = Application.Current;
        if (app is null) return;

        var merged = app.Resources.MergedDictionaries;
        var next = new ResourceDictionary { Source = new Uri(relativeUri, UriKind.Absolute) };

        if (activeThemeDictionary is not null)
        {
            int idx = merged.IndexOf(activeThemeDictionary);
            if (idx >= 0)
            {
                merged[idx] = next;
                activeThemeDictionary = next;
                return;
            }
        }

        // Remove any existing ThemeLight/ThemeDark dictionary before inserting.
        for (int i = merged.Count - 1; i >= 0; i--)
        {
            var src = merged[i].Source?.OriginalString ?? "";
            if (src.Contains("ThemeLight.xaml", StringComparison.OrdinalIgnoreCase) ||
                src.Contains("ThemeDark.xaml", StringComparison.OrdinalIgnoreCase))
            {
                merged.RemoveAt(i);
            }
        }

        merged.Insert(0, next);
        activeThemeDictionary = next;
    }

    private UiPreferences LoadPreferences()
    {
        try
        {
            if (File.Exists(preferencesPath))
            {
                var parsed = JsonSerializer.Deserialize<UiPreferences>(File.ReadAllText(preferencesPath));
                if (parsed is not null)
                    return parsed;
            }
        }
        catch (IOException) { }
        catch (JsonException) { }

        return new UiPreferences();
    }

    private static bool DetectSystemDarkMode()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(
                @"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize");
            if (key?.GetValue("AppsUseLightTheme") is int value)
                return value == 0;
        }
        catch (Exception) { }

        return false;
    }
}
