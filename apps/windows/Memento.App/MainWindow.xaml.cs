using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Threading;
using Memento.Agent;
using Microsoft.Toolkit.Uwp.Notifications;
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
        skipOpening = args is ["--capture", _] || args?.Any(a => string.Equals(a, "--skip-intro", StringComparison.OrdinalIgnoreCase)) == true;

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
                try
                {
                    ToastNotificationManagerCompat.OnActivated += OnCaptureActivated;
                    registered = true;
                }
                catch (Exception)
                {
                    viewModel.ToastMessage = "Windows notifications unavailable. Review captures in Library.";
                }
                if (args is ["--capture", var argument])
                    await OpenCaptureAsync(argument);
            }
        };

        refreshTimer.Tick += async (_, _) =>
        {
            await viewModel.RefreshLocalStateAsync();
            await PresentCaptureAsync(null);
        };
        SizeChanged += (_, _) => UpdateResponsiveHeader();
        Loaded += (_, _) => UpdateResponsiveHeader();
        Closing += (_, _) => SaveWindowBounds();
        Closed += (_, _) => Dispose();
    }

    private CapturePrompt? prompt;
    private long suppressThrough;
    private void OnCaptureActivated(ToastNotificationActivatedEventArgsCompat args) =>
        Dispatcher.InvokeAsync(() => OpenCaptureAsync(args.Argument));

    private async Task OpenCaptureAsync(string argument)
    {
        if (disposed || argument.Split('.') is not [var raw, var revision] ||
            !Guid.TryParseExact(raw, "N", out var id) || !int.TryParse(revision, out var version))
            return;
        if (WindowState == WindowState.Minimized)
            WindowState = WindowState.Normal;
        Activate();
        await PresentCaptureAsync(id, version);
    }

    private bool presenting;
    private bool registered;

    internal async Task PresentCaptureAsync(Guid? requested, int? version = null)
    {
        if (presenting || disposed || viewModel.Captures is not { } queue)
            return;
        presenting = true;
        try
        {
            if (viewModel.CaptureScope is not string scope)
                return;
            var target = await Task.Run(() => queue.ClaimAsync(scope, requested, CancellationToken.None));
            if (disposed || scope != viewModel.CaptureScope)
                return;
            if (target is null || (version.HasValue && target.Version != version))
            {
                if (requested.HasValue)
                    viewModel.ToastMessage = "Capture changed. Review the item in Library.";
                return;
            }
            if (prompt is not null || (requested is null && target.ReadyAt <= suppressThrough))
            {
                if (requested.HasValue)
                    viewModel.ToastMessage = "Finish the open lifetime choice first.";
                return;
            }
            if (requested is null && (!IsActive || WindowState == WindowState.Minimized))
            {
                Notify(target);
                return;
            }
            try
            {
                var zone = TimeZoneInfo.FindSystemTimeZoneById(viewModel.Settings.DefaultTimezone);
                var card = new CapturePrompt(target, zone, (choice, custom) =>
                {
                    if (viewModel.CaptureScope != target.Scope)
                        throw new InvalidOperationException();
                    return Task.Run(() => queue.SaveAsync(target, choice, zone, custom, CancellationToken.None));
                })
                { Owner = this };
                card.Closed += async (_, _) =>
                {
                    suppressThrough = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
                    prompt = null;
                    if (card.Saved && !disposed)
                        await viewModel.RefreshLocalStateAsync();
                };
                prompt = card;
                card.Show();
                if (requested.HasValue)
                    card.Activate();
            }
            catch
            {
                prompt = null;
                if (requested.HasValue) throw;
                Notify(target);
            }
        }
        catch (Exception)
        {
            viewModel.ToastMessage = "Capture unavailable. Review pending items in Library.";
        }
        finally { presenting = false; }
    }

    internal static ToastContentBuilder CaptureToast(CaptureTarget target)
    {
        var argument = $"{target.Id:N}.{target.Version}";
        return new ToastContentBuilder()
            .AddToastActivationInfo(argument, ToastActivationType.Foreground)
            .AddText("New media detected")
            .AddText("Choose how long to keep this item in Memento.")
            .AddButton(new ToastButton("Choose lifetime", argument));
    }

    private static void Notify(CaptureTarget target) =>
        CaptureToast(target).Show(toast =>
        {
            toast.Tag = target.Id.ToString("N")[..16];
            toast.Group = "memento";
            toast.ExpirationTime = DateTimeOffset.Now.AddHours(1);
        });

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
        if (registered)
            ToastNotificationManagerCompat.OnActivated -= OnCaptureActivated;
        refreshTimer.Stop();
        viewModel.Dispose();
        GC.SuppressFinalize(this);
    }
}
