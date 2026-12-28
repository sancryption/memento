using System.Windows;
using System.Windows.Controls;
using Memento.App.Models;
using Memento.App.Services;
using Memento.App.ViewModels;

namespace Memento.App.Views;

public partial class SettingsView : UserControl
{
    public event EventHandler? ReplayOpeningRequested;
    public event EventHandler? ClearCacheRequested;

    public SettingsView()
    {
        InitializeComponent();
    }

    private SettingsViewModel? ViewModel => DataContext as SettingsViewModel;

    private void OnGeneral(object sender, RoutedEventArgs e) => ViewModel?.SwitchTab(SettingsSubTab.General);
    private void OnAppearance(object sender, RoutedEventArgs e) => ViewModel?.SwitchTab(SettingsSubTab.Appearance);
    private void OnPrivacy(object sender, RoutedEventArgs e) => ViewModel?.SwitchTab(SettingsSubTab.Privacy);
    private void OnSecurity(object sender, RoutedEventArgs e) => ViewModel?.SwitchTab(SettingsSubTab.Security);
    private void OnAccessibility(object sender, RoutedEventArgs e) => ViewModel?.SwitchTab(SettingsSubTab.Accessibility);
    private void OnStorage(object sender, RoutedEventArgs e) => ViewModel?.SwitchTab(SettingsSubTab.Storage);
    private void OnLightTheme(object sender, RoutedEventArgs e) { if (ViewModel is { } vm) vm.SelectedTheme = AppThemePreference.Light; }
    private void OnDarkTheme(object sender, RoutedEventArgs e) { if (ViewModel is { } vm) vm.SelectedTheme = AppThemePreference.Dark; }
    private void OnSystemTheme(object sender, RoutedEventArgs e) { if (ViewModel is { } vm) vm.SelectedTheme = AppThemePreference.System; }
    private void OnReplayOpening(object sender, RoutedEventArgs e) => ReplayOpeningRequested?.Invoke(this, EventArgs.Empty);
    private void OnClearCache(object sender, RoutedEventArgs e) => ClearCacheRequested?.Invoke(this, EventArgs.Empty);
}
