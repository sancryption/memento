using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using Memento.App;
using Memento.App.Controls;
using Memento.App.Controls.Brand;
using Memento.App.Models;
using Memento.App.Services;
using Memento.App.ViewModels;
using Memento.Core.Abstractions;
using Memento.Core.Domain;
using Xunit;

namespace Memento.Tests;

public sealed class WindowsUiRegressionTests
{
    private static readonly object AppLock = new();
    private static Application? sharedApp;

    private static void RunInSta(Action<Application> action)
    {
        Exception? failure = null;
        var thread = new Thread(() =>
        {
            lock (AppLock)
            {
                try
                {
                    if (sharedApp is null)
                    {
                        sharedApp = new Application { ShutdownMode = ShutdownMode.OnExplicitShutdown };
                        LoadMementoResources(sharedApp);
                    }
                    action(sharedApp);
                }
                catch (Exception ex)
                {
                    failure = ex;
                }
            }
        });
        thread.SetApartmentState(ApartmentState.STA);
        thread.Start();
        thread.Join();

        if (failure is not null)
            System.Runtime.ExceptionServices.ExceptionDispatchInfo.Capture(failure).Throw();
    }

    [Fact]
    public void CaptureCardHasAccessibleChoicesAndDismissesOnlyOnSuccess()
    {
        RunInSta(app =>
        {
            var target = new Memento.Agent.CaptureTarget(Guid.NewGuid(), 1, "Local", "Synthetic.png");
            var toast = MainWindow.CaptureToast(target).GetToastContent().GetContent();
            Assert.Contains("Choose lifetime", toast);
            Assert.Contains($"{target.Id:N}.1", toast);
            Assert.DoesNotContain(target.Name, toast);
            var attempts = 0;
            var commit = new TaskCompletionSource();
            var card = new CapturePrompt(target, TimeZoneInfo.Utc, (key, _) =>
            {
                Assert.Equal("3_HOURS", key);
                if (++attempts == 1) throw new IOException();
                return commit.Task;
            });
            var closed = false;
            card.Closed += (_, _) => closed = true;
            card.Left = -5000;
            card.Show();
            SynchronizationContext.SetSynchronizationContext(new DispatcherSynchronizationContext());
            var choices = card.Choices.Children.Cast<Button>().ToArray();
            Assert.Equal(8, choices.Length);
            choices[0].Focus();
            Assert.True(choices[0].MoveFocus(new TraversalRequest(FocusNavigationDirection.Next)));
            foreach (var b in choices)
            {
                Assert.True(b.IsTabStop && b.Focusable);
                Assert.True(b.ActualHeight >= 44);
                Assert.NotNull(b.FocusVisualStyle);
                Assert.Equal(b.Content, new System.Windows.Automation.Peers.ButtonAutomationPeer(b).GetName());
            }
            void Press(Button button) => button.RaiseEvent(new RoutedEventArgs(Button.ClickEvent, button));
            Press(choices[6]);
            Assert.True(card.CustomPanel.IsVisible);
            Press(card.CustomPanel.Children.OfType<Button>().Last());
            Assert.True(card.Choices.IsVisible);
            Press(choices[1]);
            Assert.False(closed);
            Assert.True(card.Options.IsEnabled);
            Assert.NotEmpty(card.Feedback.Text);
            Press(choices[1]);
            Assert.False(card.Options.IsEnabled);
            Assert.Contains("Saving", card.Feedback.Text);
            Press(choices[1]);
            Assert.Equal(2, attempts);
            commit.SetResult();
            Pump(80);
            Assert.True(closed && card.Saved);
            var previous = app.Resources.MergedDictionaries[0];
            app.Resources.MergedDictionaries[0] = new ResourceDictionary
            {
                Source = new Uri("pack://application:,,,/Memento.App;component/Resources/ThemeDark.xaml")
            };
            var later = new CapturePrompt(target, TimeZoneInfo.Utc, (_, _) => throw new Exception());
            later.Left = -5000;
            ((FrameworkElement)later.Content).LayoutTransform = new ScaleTransform(2, 2);
            later.Show();
            // Application resource invalidation is dispatched asynchronously after a theme swap.
            Pump(50);
            Assert.Equal(Color.FromRgb(0x14, 0x14, 0x14), ((SolidColorBrush)later.Background).Color);
            Assert.False(later.HasAnimatedProperties);
            Assert.True(later.ActualHeight <= later.MaxHeight);
            app.Resources.MergedDictionaries[0] = previous;
            Press(later.Options.Children.OfType<Button>().Single());
            Assert.False(later.IsVisible || later.Saved);
        });
    }

    private static void LoadMementoResources(Application app)
    {
        app.Resources.MergedDictionaries.Clear();
        app.Resources.MergedDictionaries.Add(new ResourceDictionary { Source = new Uri("pack://application:,,,/Memento.App;component/Resources/ThemeLight.xaml") });
        app.Resources.MergedDictionaries.Add(new ResourceDictionary { Source = new Uri("pack://application:,,,/Memento.App;component/Resources/Tokens.xaml") });
        app.Resources.MergedDictionaries.Add(new ResourceDictionary { Source = new Uri("pack://application:,,,/Memento.App;component/Resources/Typography.xaml") });
        app.Resources.MergedDictionaries.Add(new ResourceDictionary { Source = new Uri("pack://application:,,,/Memento.App;component/Resources/Icons.xaml") });
        app.Resources.MergedDictionaries.Add(new ResourceDictionary { Source = new Uri("pack://application:,,,/Memento.App;component/Resources/Styles.xaml") });
        app.Resources["BoolToVisibility"] = new BoolToVisibilityConverter();
        app.Resources["BoolToVisibilityInvert"] = new BoolToVisibilityConverter { Invert = true };
        app.Resources["StringToVisibility"] = new StringToVisibilityConverter();
        app.Resources["NullToVisibility"] = new NullToVisibilityConverter();
        app.Resources["EqualityToBool"] = new EqualityToBoolConverter();
        app.Resources["EqualityToVisibility"] = new EqualityToVisibilityConverter();
    }

    private static MediaItemViewModel CreateSampleItem(
        string fileName = "sample.png",
        MediaType type = MediaType.Image,
        LocationAvailability availability = LocationAvailability.Available,
        LifecycleState lifecycle = LifecycleState.Active)
    {
        var now = DateTimeOffset.UtcNow;
        return new MediaItemViewModel(
            Guid.NewGuid(),
            Guid.NewGuid(),
            $@"C:\MementoFixtures\{fileName}",
            type,
            1_048_576,
            now.AddHours(-4),
            now.AddHours(-2),
            now.AddMinutes(-5),
            availability,
            lifecycle,
            1,
            now.AddDays(3),
            "UTC",
            false);
    }

    [Fact]
    public void PreviewLightboxStartsCollapsedAndClosesOnButtonAndEscape()
    {
        RunInSta(app =>
        {
            var prefsPath = Path.Combine(Path.GetTempPath(), $"memento-ui-reg-{Guid.NewGuid():N}.json");
            try
            {
                var theme = new ThemeService(prefsPath);
                var win = new MainWindow(theme, ["--skip-intro"], autoInitialize: false);
                win.Width = 1280;
                win.Height = 800;
                win.WindowStartupLocation = WindowStartupLocation.Manual;
                win.Left = -5000;
                win.Top = -5000;
                win.ShowInTaskbar = false;
                win.Show();
                Pump(100);

                var vm = (MainViewModel)win.DataContext;
                var lightbox = FindChild<MediaPreviewLightbox>(win);
                Assert.NotNull(lightbox);
                Assert.Null(vm.Library.PreviewItem);

                // Must NOT auto-open empty preview on launch
                Assert.Equal(Visibility.Collapsed, lightbox!.Visibility);
                Assert.False(lightbox.IsVisible);

                // Open valid item
                var item = CreateSampleItem("ticket_qr.png");
                vm.Library.ReplaceItems([item]);
                vm.Library.OpenPreview(item);
                Pump(100);
                Assert.Equal(Visibility.Visible, lightbox.Visibility);

                // Close via X button
                var closeBtn = FindChildren<Button>(lightbox)
                    .First(b => System.Windows.Automation.AutomationProperties.GetName(b) == "Close preview");
                closeBtn.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
                Pump(100);
                Assert.Null(vm.Library.PreviewItem);
                Assert.Equal(Visibility.Collapsed, lightbox.Visibility);
                Assert.False(lightbox.IsVisible);

                // Reopen and close via Escape
                vm.Library.OpenPreview(item);
                Pump(100);
                Assert.Equal(Visibility.Visible, lightbox.Visibility);
                var keyEvent = new KeyEventArgs(Keyboard.PrimaryDevice, PresentationSource.FromVisual(win)!, 0, Key.Escape)
                {
                    RoutedEvent = UIElement.PreviewKeyDownEvent,
                };
                win.RaiseEvent(keyEvent);
                Pump(100);
                Assert.Null(vm.Library.PreviewItem);
                Assert.Equal(Visibility.Collapsed, lightbox.Visibility);

                win.Close();
            }
            finally
            {
                if (File.Exists(prefsPath)) File.Delete(prefsPath);
            }
        });
    }

    [Fact]
    public void PreviewLightboxNeverOverlapsPrivacyAndUnavailableMessages()
    {
        RunInSta(app =>
        {
            var lightbox = new MediaPreviewLightbox { Width = 1000, Height = 640 };
            var win = new Window
            {
                Width = 1000,
                Height = 640,
                Content = lightbox,
                WindowStartupLocation = WindowStartupLocation.Manual,
                Left = -5000,
                Top = -5000,
                ShowInTaskbar = false,
            };
            win.Show();
            Pump(50);

            var privacyPanel = FindTextBlock(lightbox, "Preview hidden for privacy")?.Parent as UIElement;
            var unavailablePanel = FindTextBlock(lightbox, "Preview unavailable")?.Parent as UIElement;
            Assert.NotNull(privacyPanel);
            Assert.NotNull(unavailablePanel);
            Assert.Equal(Visibility.Collapsed, privacyPanel!.Visibility);
            Assert.Equal(Visibility.Collapsed, unavailablePanel!.Visibility);

            // Both blurred AND thumbnail unavailable: only ONE message panel may be visible
            var item = CreateSampleItem("clip.mp4", MediaType.Video);
            item.IsThumbnailUnavailable = true;
            item.IsPrivacyBlurred = true;
            lightbox.DataContext = item;
            Pump(50);

            var privacyVisible = privacyPanel.Visibility == Visibility.Visible;
            var unavailableVisible = unavailablePanel.Visibility == Visibility.Visible;
            Assert.False(privacyVisible && unavailableVisible,
                "Privacy hidden and preview unavailable messages must be mutually exclusive.");
            Assert.True(privacyVisible, "Privacy mask must take priority when privacy blur is active.");

            // Unblur: switches cleanly to UnsupportedMedia
            item.IsPrivacyBlurred = false;
            Pump(50);
            Assert.Equal(Visibility.Collapsed, privacyPanel.Visibility);
            Assert.Equal(Visibility.Visible, unavailablePanel.Visibility);
            win.Close();
        });
    }

    [Fact]
    public void OpeningSequenceAnimatesTextAndRuleTransformsAndRespectsReducedMotion()
    {
        RunInSta(app =>
        {
            var overlay = new OpeningSequenceOverlay { Width = 1320, Height = 860 };
            var win = new Window
            {
                Width = 1320,
                Height = 860,
                Content = overlay,
                WindowStartupLocation = WindowStartupLocation.Manual,
                Left = -5000,
                Top = -5000,
                ShowInTaskbar = false,
            };
            win.Show();
            Pump(50);

            var eyebrow = (TextBlock)overlay.FindName("EyebrowText");
            var wordmark = (TextBlock)overlay.FindName("WordmarkText");
            var rule = (Border)overlay.FindName("DividerRule");
            var sub = (TextBlock)overlay.FindName("SubtitleText");
            var btn = (Button)overlay.FindName("EnterButton");
            var eyebrowShift = (TranslateTransform)overlay.FindName("EyebrowShift");
            var wordmarkShift = (TranslateTransform)overlay.FindName("WordmarkShift");
            var ruleScale = (ScaleTransform)overlay.FindName("RuleScale");

            // Play animated sequence
            overlay.Play(reducedMotion: false);
            Pump(60);

            // At t=60ms, subtitle and enter button MUST still be hidden (delays are 1220ms and 1420ms)
            Assert.Equal(0.0, sub.Opacity, 2);
            Assert.Equal(0.0, btn.Opacity, 2);

            // After choreography completes (~2000ms), every element must be visibly settled at final position
            Pump(2100);
            Assert.InRange(eyebrowShift.Y, -0.5, 0.5);
            Assert.InRange(wordmarkShift.Y, -0.5, 0.5);
            Assert.InRange(ruleScale.ScaleX, 0.99, 1.01);
            Assert.InRange(sub.Opacity, 0.99, 1.0);
            Assert.InRange(btn.Opacity, 0.99, 1.0);

            // Reduced motion jumps straight to settled final frame
            overlay.Play(reducedMotion: true);
            Pump(30);
            Assert.Equal(0.0, eyebrowShift.Y, 2);
            Assert.Equal(0.0, wordmarkShift.Y, 2);
            Assert.Equal(1.0, ruleScale.ScaleX, 2);
            Assert.Equal(1.0, sub.Opacity, 2);
            Assert.Equal(1.0, btn.Opacity, 2);

            // Interrupting with Dismiss hides cleanly and fires Completed
            bool completed = false;
            overlay.Completed += (_, _) => completed = true;
            overlay.Play(reducedMotion: false);
            Pump(100);
            overlay.Dismiss(reducedMotion: true);
            Pump(50);
            Assert.True(completed);
            Assert.Equal(Visibility.Collapsed, overlay.Visibility);

            win.Close();
        });
    }

    [Fact]
    public void PrimaryPillButtonUsesTrueCapsuleCornerRadius()
    {
        RunInSta(app =>
        {
            var btn = new Button
            {
                Content = "Enter Memento",
                Style = (Style)app.Resources["PrimaryPillButton"],
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center,
            };
            btn.Measure(new Size(400, 100));
            btn.Arrange(new Rect(0, 0, btn.DesiredSize.Width, btn.DesiredSize.Height));
            btn.ApplyTemplate();
            btn.UpdateLayout();

            var border = FindChild<Border>(btn);
            Assert.NotNull(border);
            // Half of 44px height = 22px stadium capsule (999 causes oval ellipse distortion in WPF)
            Assert.Equal(new CornerRadius(22), border!.CornerRadius);
        });
    }

    [Fact]
    public void ThemeServiceSwapsDictionariesOutsideEntryAssembly()
    {
        RunInSta(app =>
        {
            var prefsPath = Path.Combine(Path.GetTempPath(), $"memento-theme-reg-{Guid.NewGuid():N}.json");
            try
            {
                var svc = new ThemeService(prefsPath);
                var win = new MainWindow(svc, ["--skip-intro"], autoInitialize: false);
                win.Width = 1280;
                win.Height = 800;
                win.WindowStartupLocation = WindowStartupLocation.Manual;
                win.Left = -5000;
                win.Top = -5000;
                win.ShowInTaskbar = false;
                win.Show();
                Pump(80);

                var shell = (Grid)win.FindName("ShellGrid");
                svc.ApplyTheme(AppThemePreference.Dark, persist: false);
                Pump(50);
                Assert.True(svc.IsDarkActive);
                var darkBg = Assert.IsType<SolidColorBrush>(shell.Background);
                Assert.Equal(Color.FromRgb(0x14, 0x14, 0x14), darkBg.Color);

                svc.ApplyTheme(AppThemePreference.Light, persist: false);
                Pump(50);
                Assert.False(svc.IsDarkActive);
                var lightBg = Assert.IsType<SolidColorBrush>(shell.Background);
                Assert.Equal(Color.FromRgb(0xF7, 0xF5, 0xF3), lightBg.Color);

                // Active nav button must dynamically revert to Light-mode InkBrush (#0D0D0D)
                var navLib = (Button)win.FindName("NavLibrary");
                var navFg = Assert.IsType<SolidColorBrush>(navLib.Foreground);
                Assert.Equal(Color.FromRgb(0x0D, 0x0D, 0x0D), navFg.Color);

                win.Close();
            }
            finally
            {
                if (File.Exists(prefsPath)) File.Delete(prefsPath);
            }
        });
    }

    [Fact]
    public void PreviewStateModelIsMutuallyExclusiveAndHandlesNavigationRules()
    {
        Assert.Equal(MediaPreviewState.PrivacyHidden,
            MediaItemViewModel.ComputePreviewState(isPrivacyBlurred: true, LocationAvailability.Missing, hasThumbnail: true, isLoading: true, isUnavailable: true));
        Assert.Equal(MediaPreviewState.MissingFile,
            MediaItemViewModel.ComputePreviewState(isPrivacyBlurred: false, LocationAvailability.Missing, hasThumbnail: true, isLoading: false, isUnavailable: false));
        Assert.Equal(MediaPreviewState.PermissionDenied,
            MediaItemViewModel.ComputePreviewState(isPrivacyBlurred: false, LocationAvailability.PermissionRequired, hasThumbnail: false, isLoading: false, isUnavailable: false));
        Assert.Equal(MediaPreviewState.PreviewAvailable,
            MediaItemViewModel.ComputePreviewState(isPrivacyBlurred: false, LocationAvailability.Available, hasThumbnail: true, isLoading: true, isUnavailable: false));
        Assert.Equal(MediaPreviewState.Loading,
            MediaItemViewModel.ComputePreviewState(isPrivacyBlurred: false, LocationAvailability.Available, hasThumbnail: false, isLoading: true, isUnavailable: false));
        Assert.Equal(MediaPreviewState.PreviewFailure,
            MediaItemViewModel.ComputePreviewState(isPrivacyBlurred: false, LocationAvailability.Unavailable, hasThumbnail: false, isLoading: false, isUnavailable: false));
        Assert.Equal(MediaPreviewState.UnsupportedMedia,
            MediaItemViewModel.ComputePreviewState(isPrivacyBlurred: false, LocationAvailability.Available, hasThumbnail: false, isLoading: false, isUnavailable: true));

        var vm = new LibraryViewModel(new ThumbnailCacheService());
        Assert.False(vm.IsPreviewOpen);
        Assert.False(vm.CanNavigatePreview);

        // Null item must never open preview
        vm.OpenPreview(null);
        Assert.False(vm.IsPreviewOpen);

        var a = CreateSampleItem("a.png");
        var b = CreateSampleItem("b.png");
        vm.ReplaceItems([a]);
        vm.OpenPreview(a);
        Assert.True(vm.IsPreviewOpen);
        Assert.False(vm.CanNavigatePreview);

        vm.ReplaceItems([a, b]);
        Assert.True(vm.CanNavigatePreview);
        vm.NavigatePreview(1);
        Assert.Equal(b.Id, vm.PreviewItem?.Id);
        vm.ClosePreview();
        Assert.False(vm.IsPreviewOpen);
        Assert.False(vm.CanNavigatePreview);
    }

    [Fact]
    public void CollectionIndexHoverAnimatesThumbnailAndTextWithoutChangingSelection()
    {
        RunInSta(app =>
        {
            var prefsPath = Path.Combine(Path.GetTempPath(), $"memento-index-hover-{Guid.NewGuid():N}.json");
            try
            {
                var theme = new ThemeService(prefsPath);
                var win = new MainWindow(theme, ["--skip-intro"], autoInitialize: false);
                win.Width = 1280;
                win.Height = 800;
                win.WindowStartupLocation = WindowStartupLocation.Manual;
                win.Left = -5000;
                win.Top = -5000;
                win.ShowInTaskbar = false;
                win.Show();
                Pump(100);

                var vm = (MainViewModel)win.DataContext;
                var libraryView = (Memento.App.Views.LibraryView)win.FindName("LibraryScreen");
                var testLibraryVm = new LibraryViewModel(vm.ThumbnailCache);
                var itemAll = CreateSampleItem("kept.jpg", MediaType.Image, LocationAvailability.Available, LifecycleState.KeptForever);
                var itemReview = CreateSampleItem("expired.png", MediaType.Image, LocationAvailability.Available, LifecycleState.Expired);
                testLibraryVm.ReplaceItems([itemAll, itemReview]);
                libraryView.DataContext = testLibraryVm;
                libraryView.ReducedMotion = false;
                Pump(80);

                var indexControl = (ItemsControl)libraryView.FindName("CollectionIndexControl");
                var rows = FindChildren<Button>(indexControl)
                    .Where(b => b.DataContext is CollectionIndexRowViewModel)
                    .ToDictionary(b => ((CollectionIndexRowViewModel)b.DataContext).Filter);

                Assert.Equal(5, rows.Count);
                Assert.Equal(LibraryCollectionFilter.All, testLibraryVm.ActiveFilter);
                Assert.Equal(2, testLibraryVm.VisibleItems.Count);

                var allBtn = rows[LibraryCollectionFilter.All];
                var reviewBtn = rows[LibraryCollectionFilter.ReviewQueue];
                var soonBtn = rows[LibraryCollectionFilter.ExpiringSoon];

                var allThumb = FindNamedChild<Border>(allBtn, "ThumbWrap")!;
                var reviewThumb = FindNamedChild<Border>(reviewBtn, "ThumbWrap")!;
                var soonThumb = FindNamedChild<Border>(soonBtn, "ThumbWrap")!;
                var allLabel = FindNamedChild<TextBlock>(allBtn, "LabelText")!;
                var reviewLabel = FindNamedChild<TextBlock>(reviewBtn, "LabelText")!;

                // Initial settled state: All expanded, others collapsed & faded.
                Assert.Equal(280, MotionTokens.IndexThumbExpandMs);
                Assert.Equal(220, MotionTokens.IndexThumbOpacityMs);
                Assert.Equal(200, MotionTokens.IndexRowColorMs);
                Assert.Equal(56.0, allThumb.Width, 1);
                Assert.Equal(1.0, allThumb.Opacity, 2);
                Assert.Equal(18.0, allThumb.Margin.Right, 1);
                AssertColorRgb(0x0D, 0x0D, 0x0D, allLabel.Foreground);

                Assert.Equal(0.0, reviewThumb.Width, 1);
                Assert.Equal(0.0, reviewThumb.Opacity, 2);
                Assert.Equal(0.0, reviewThumb.Margin.Right, 1);
                AssertColorRgb(0xD0, 0xCD, 0xCB, reviewLabel.Foreground);

                // Hover Review Queue WITHOUT clicking.
                reviewBtn.RaiseEvent(new MouseEventArgs(Mouse.PrimaryDevice, 0) { RoutedEvent = UIElement.MouseEnterEvent });
                if (SystemParameters.ClientAreaAnimation)
                {
                    Pump(32);
                    // Mid-flight animation: Review Queue should have started expanding without instantly snapping to 56px.
                    Assert.InRange(reviewThumb.Width, 0.0, 56.0);
                }
                WaitUntil(() => reviewThumb.Width >= 55.5 && allThumb.Width <= 0.5 && IsColorRgb(0x0D, 0x0D, 0x0D, reviewLabel.Foreground));

                // Settled hover state: Review Queue expanded & emphasized; All dimmed & collapsed; selection UNCHANGED.
                Assert.InRange(reviewThumb.Width, 55.0, 56.5);
                Assert.InRange(reviewThumb.Opacity, 0.98, 1.0);
                Assert.InRange(reviewThumb.Margin.Right, 17.5, 18.5);
                AssertColorRgb(0x0D, 0x0D, 0x0D, reviewLabel.Foreground);

                Assert.InRange(allThumb.Width, 0.0, 1.0);
                Assert.InRange(allThumb.Opacity, 0.0, 0.05);
                AssertColorRgb(0x5C, 0x58, 0x57, allLabel.Foreground);

                Assert.Equal(LibraryCollectionFilter.All, testLibraryVm.ActiveFilter);
                Assert.Equal(2, testLibraryVm.VisibleItems.Count);

                // Smoothly move hover to Expiring Soon.
                reviewBtn.RaiseEvent(new MouseEventArgs(Mouse.PrimaryDevice, 0) { RoutedEvent = UIElement.MouseLeaveEvent });
                soonBtn.RaiseEvent(new MouseEventArgs(Mouse.PrimaryDevice, 0) { RoutedEvent = UIElement.MouseEnterEvent });
                WaitUntil(() => soonThumb.Width >= 55.5 && reviewThumb.Width <= 0.5);
                Assert.InRange(soonThumb.Width, 55.0, 56.5);
                Assert.InRange(reviewThumb.Width, 0.0, 1.0);
                Assert.Equal(LibraryCollectionFilter.All, testLibraryVm.ActiveFilter);

                // Mouse leaves index completely -> selected collection (All) re-expands.
                soonBtn.RaiseEvent(new MouseEventArgs(Mouse.PrimaryDevice, 0) { RoutedEvent = UIElement.MouseLeaveEvent });
                indexControl.RaiseEvent(new MouseEventArgs(Mouse.PrimaryDevice, 0) { RoutedEvent = UIElement.MouseLeaveEvent });
                WaitUntil(() => allThumb.Width >= 55.5 && soonThumb.Width <= 0.5 && IsColorRgb(0x0D, 0x0D, 0x0D, allLabel.Foreground));
                Assert.InRange(allThumb.Width, 55.0, 56.5);
                Assert.InRange(soonThumb.Width, 0.0, 1.0);
                AssertColorRgb(0x0D, 0x0D, 0x0D, allLabel.Foreground);

                // Keyboard focus preview matches hover without changing selection.
                var gotFocus = new KeyboardFocusChangedEventArgs(Keyboard.PrimaryDevice, 0, allBtn, reviewBtn)
                {
                    RoutedEvent = Keyboard.GotKeyboardFocusEvent,
                };
                reviewBtn.RaiseEvent(gotFocus);
                WaitUntil(() => reviewThumb.Width >= 55.5 && allThumb.Width <= 0.5);
                Assert.InRange(reviewThumb.Width, 55.0, 56.5);
                Assert.InRange(allThumb.Width, 0.0, 1.0);
                Assert.Equal(LibraryCollectionFilter.All, testLibraryVm.ActiveFilter);

                var lostFocus = new KeyboardFocusChangedEventArgs(Keyboard.PrimaryDevice, 0, reviewBtn, allBtn)
                {
                    RoutedEvent = Keyboard.LostKeyboardFocusEvent,
                };
                reviewBtn.RaiseEvent(lostFocus);
                WaitUntil(() => allThumb.Width >= 55.5 && reviewThumb.Width <= 0.5);
                Assert.InRange(allThumb.Width, 55.0, 56.5);

                // Click commits actual collection selection.
                reviewBtn.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
                WaitUntil(() => reviewThumb.Width >= 55.5 && IsColorRgb(0xD0, 0xCD, 0xCB, allLabel.Foreground));
                Assert.Equal(LibraryCollectionFilter.ReviewQueue, testLibraryVm.ActiveFilter);
                Assert.Single(testLibraryVm.VisibleItems);
                Assert.InRange(reviewThumb.Width, 55.0, 56.5);
                AssertColorRgb(0xD0, 0xCD, 0xCB, allLabel.Foreground);

                // Reduced motion via ThemeService snaps instantaneously.
                theme.SetReducedMotionOverride(true);
                Pump(20);
                soonBtn.RaiseEvent(new MouseEventArgs(Mouse.PrimaryDevice, 0) { RoutedEvent = UIElement.MouseEnterEvent });
                Assert.Equal(56.0, soonThumb.Width, 2);
                Assert.Equal(1.0, soonThumb.Opacity, 2);
                Assert.Equal(18.0, soonThumb.Margin.Right, 2);
                Assert.Equal(0.0, reviewThumb.Width, 2);
                soonBtn.RaiseEvent(new MouseEventArgs(Mouse.PrimaryDevice, 0) { RoutedEvent = UIElement.MouseLeaveEvent });
                Assert.Equal(56.0, reviewThumb.Width, 2);
                Assert.Equal(0.0, soonThumb.Width, 2);

                // Theme switch updates row brushes cleanly to Quiet Obsidian.
                theme.ApplyTheme(AppThemePreference.Dark, persist: false);
                Pump(20);
                AssertColorRgb(0xF5, 0xF3, 0xF0, reviewLabel.Foreground);
                AssertColorRgb(0x3A, 0x38, 0x37, allLabel.Foreground);

                // Animated theme switch back to Warm Paper settles cleanly.
                theme.SetReducedMotionOverride(false);
                theme.ApplyTheme(AppThemePreference.Light, persist: false);
                WaitUntil(() => IsColorRgb(0x0D, 0x0D, 0x0D, reviewLabel.Foreground) && IsColorRgb(0xD0, 0xCD, 0xCB, allLabel.Foreground));
                AssertColorRgb(0x0D, 0x0D, 0x0D, reviewLabel.Foreground);
                AssertColorRgb(0xD0, 0xCD, 0xCB, allLabel.Foreground);

                win.Close();
            }
            finally
            {
                if (File.Exists(prefsPath)) File.Delete(prefsPath);
            }
        });
    }

    private static void WaitUntil(Func<bool> condition, int timeoutMs = 1500)
    {
        var end = Environment.TickCount64 + timeoutMs;
        while (!condition() && Environment.TickCount64 < end)
            Pump(20);
    }

    private static bool IsColorRgb(byte r, byte g, byte b, Brush brush) =>
        brush is SolidColorBrush scb && scb.Color.R == r && scb.Color.G == g && scb.Color.B == b;

    private static void AssertColorRgb(byte r, byte g, byte b, Brush brush)
    {
        var color = Assert.IsType<SolidColorBrush>(brush).Color;
        Assert.Equal(r, color.R);
        Assert.Equal(g, color.G);
        Assert.Equal(b, color.B);
    }

    private static void Pump(int ms)
    {
        var end = Environment.TickCount64 + ms;
        while (Environment.TickCount64 < end)
        {
            var frame = new DispatcherFrame();
            var timer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(16) };
            timer.Tick += (_, _) => { timer.Stop(); frame.Continue = false; };
            timer.Start();
            Dispatcher.PushFrame(frame);
        }
    }

    private static TextBlock? FindTextBlock(DependencyObject root, string contains) =>
        FindChildren<TextBlock>(root).FirstOrDefault(t => t.Text.Contains(contains, StringComparison.OrdinalIgnoreCase));

    private static T? FindNamedChild<T>(DependencyObject root, string name) where T : FrameworkElement =>
        FindChildren<T>(root).FirstOrDefault(e => e.Name == name);

    private static T? FindChild<T>(DependencyObject parent) where T : DependencyObject =>
        FindChildren<T>(parent).FirstOrDefault();

    private static IEnumerable<T> FindChildren<T>(DependencyObject parent) where T : DependencyObject
    {
        int count = VisualTreeHelper.GetChildrenCount(parent);
        for (int i = 0; i < count; i++)
        {
            var child = VisualTreeHelper.GetChild(parent, i);
            if (child is T match) yield return match;
            foreach (var sub in FindChildren<T>(child)) yield return sub;
        }
    }
}
