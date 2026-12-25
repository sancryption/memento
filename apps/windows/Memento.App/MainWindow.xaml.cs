using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Threading;
using Memento.App.Models;
using Memento.App.Services;
using Memento.App.ViewModels;

namespace Memento.App;

public partial class MainWindow : Window, IDisposable
{
    private readonly ThemeService themeService;
    private readonly MainViewModel viewModel;
    private readonly DispatcherTimer refreshTimer = new() { Interval = TimeSpan.FromSeconds(4) };
    private readonly bool skipOpening;
    private IInputElement? focusBeforePreview;
    private bool disposed;

    public MainWindow(ThemeService themeService, string[]? args = null)
        : this(themeService, args, autoInitialize: true)
    {
    }

    internal MainWindow(ThemeService themeService, string[]? args, bool autoInitialize)
    {
        this.themeService = themeService;
        viewModel = new MainViewModel(themeService);
        skipOpening = args?.Any(a => string.Equals(a, "--skip-intro", StringComparison.OrdinalIgnoreCase)) == true;

        InitializeComponent();
        DataContext = viewModel;
        RestoreWindowBounds();
        UpdateNavActiveIndicators();

        viewModel.PropertyChanged += (_, e) =>
        {
            if (e.PropertyName == nameof(MainViewModel.ActiveDestination))
            {
                UpdateNavActiveIndicators();
                ContentScroller.ScrollToHome();
            }
        };
        viewModel.Library.PropertyChanged += (_, e) =>
        {
            if (e.PropertyName == nameof(LibraryViewModel.PreviewItem))
            {
                if (viewModel.Library.PreviewItem is not null && focusBeforePreview is null)
                    focusBeforePreview = Keyboard.FocusedElement;
                else if (viewModel.Library.PreviewItem is null && focusBeforePreview is not null)
                {
                    var target = focusBeforePreview;
                    focusBeforePreview = null;
                    Dispatcher.BeginInvoke(() =>
                    {
                        if (target is UIElement el && el.IsVisible && el.Focusable)
                            el.Focus();
                    });
                }
            }
        };
        themeService.ThemeChanged += (_, _) =>
        {
            OpeningOverlay.ReducedMotion = themeService.IsReducedMotion;
            PreviewLightbox.ReducedMotion = themeService.IsReducedMotion;
            LibraryScreen.ReducedMotion = themeService.IsReducedMotion;
            LibraryScreen.RefreshCollectionTheme();
        };
        viewModel.RequestReplayOpening += (_, _) => OpeningOverlay.Play(themeService.IsReducedMotion);

        Loaded += async (_, _) =>
        {
            if (!skipOpening && themeService.Preferences.ReplayOpeningOnLaunch)
                OpeningOverlay.Play(themeService.IsReducedMotion);
            if (autoInitialize)
            {
                await viewModel.InitializeAsync();
                refreshTimer.Start();
            }
        };

        refreshTimer.Tick += async (_, _) => await viewModel.RefreshLocalStateAsync();
        SizeChanged += (_, _) => UpdateResponsiveHeader();
        Loaded += (_, _) => UpdateResponsiveHeader();
        Closing += (_, _) => SaveWindowBounds();
        Closed += (_, _) => Dispose();
    }

    private void UpdateResponsiveHeader()
    {
        bool compact = ActualWidth < 980;
        HeaderWordmark.Visibility = compact ? Visibility.Collapsed : Visibility.Visible;
        var navMargin = compact ? new Thickness(0, 0, 16, 0) : new Thickness(0, 0, 24, 0);
        NavLibrary.Margin = navMargin;
        NavTimeline.Margin = navMargin;
        NavReview.Margin = navMargin;
        NavDevices.Margin = navMargin;
    }

    private void UpdateNavActiveIndicators()
    {
        SetNavState(NavLibrary, viewModel.ActiveDestination == AppDestination.Library);
        SetNavState(NavTimeline, viewModel.ActiveDestination == AppDestination.Timeline);
        SetNavState(NavReview, viewModel.ActiveDestination == AppDestination.Review);
        SetNavState(NavDevices, viewModel.ActiveDestination == AppDestination.Devices);
        SetNavState(NavSettings, viewModel.ActiveDestination == AppDestination.Settings);
    }

    private static void SetNavState(Button button, bool active)
    {
        if (active)
        {
            button.SetResourceReference(Control.BorderBrushProperty, "InkBrush");
            button.SetResourceReference(Control.ForegroundProperty, "InkBrush");
        }
        else
        {
            button.BorderBrush = System.Windows.Media.Brushes.Transparent;
            button.SetResourceReference(Control.ForegroundProperty, "InkSecondaryBrush");
        }
    }

    private void OnContentScrollChanged(object sender, ScrollChangedEventArgs e)
    {
        HeaderChrome.BorderThickness = e.VerticalOffset > 12
            ? new Thickness(0, 0, 0, 1)
            : new Thickness(0);
    }

    private void OnNavLibrary(object sender, RoutedEventArgs e) => viewModel.Navigate(AppDestination.Library);
    private void OnNavTimeline(object sender, RoutedEventArgs e) => viewModel.Navigate(AppDestination.Timeline);
    private void OnNavReview(object sender, RoutedEventArgs e) => viewModel.Navigate(AppDestination.Review);
    private void OnNavDevices(object sender, RoutedEventArgs e) => viewModel.Navigate(AppDestination.Devices);
    private void OnNavSettings(object sender, RoutedEventArgs e) => viewModel.Navigate(AppDestination.Settings);
    private void OnChildNavigateRequested(object sender, AppDestination dest) => viewModel.Navigate(dest);
    private void OnReplayOpeningRequested(object sender, EventArgs e) => OpeningOverlay.Play(themeService.IsReducedMotion);
    private void OnClearCacheRequested(object sender, EventArgs e) => viewModel.ClearThumbnailCache();
    private void OnClosePreview(object sender, EventArgs e) => viewModel.Library.ClosePreview();
    private void OnNavigatePreview(object sender, int delta) => viewModel.Library.NavigatePreview(delta);
    private void OnDismissToast(object sender, RoutedEventArgs e) => viewModel.ToastMessage = null;
    private void OnOpeningCompleted(object sender, EventArgs e) => NavLibrary.Focus();

    private void OnWindowPreviewKeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Escape)
        {
            if (viewModel.Library.PreviewItem is not null)
            {
                e.Handled = true;
                viewModel.Library.ClosePreview();
            }
            else if (viewModel.IsAccountDrawerOpen)
            {
                e.Handled = true;
                viewModel.CloseAccountDrawer();
            }
            else if (viewModel.Review.IsPermanentDeletePromptOpen)
            {
                e.Handled = true;
                viewModel.Review.ClosePermanentDeleteAuthorization();
            }
        }
    }

    private void RestoreWindowBounds()
    {
        var p = themeService.Preferences;
        if (p.WindowWidth >= MinWidth) Width = p.WindowWidth;
        if (p.WindowHeight >= MinHeight) Height = p.WindowHeight;
        if (p.WindowLeft.HasValue && p.WindowTop.HasValue)
        {
            WindowStartupLocation = WindowStartupLocation.Manual;
            Left = p.WindowLeft.Value;
            Top = p.WindowTop.Value;
        }
        if (p.WindowMaximized)
            WindowState = WindowState.Maximized;
    }

    private void SaveWindowBounds()
    {
        var p = themeService.Preferences;
        p.WindowMaximized = WindowState == WindowState.Maximized;
        if (WindowState == WindowState.Normal)
        {
            p.WindowLeft = Left;
            p.WindowTop = Top;
            p.WindowWidth = Width;
            p.WindowHeight = Height;
        }
        themeService.SavePreferences();
    }

    public void Dispose()
    {
        if (disposed) return;
        disposed = true;
        refreshTimer.Stop();
        viewModel.Dispose();
        GC.SuppressFinalize(this);
    }
}
