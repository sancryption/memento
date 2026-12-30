using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using Memento.Agent;
using Memento.App.Models;
using Memento.App.Services;
using Memento.Core.Abstractions;
using Memento.Core.Domain;
using Memento.Data;
using Memento.Platform.Windows;
using Microsoft.EntityFrameworkCore;

namespace Memento.App.ViewModels;

public sealed partial class MainViewModel : ObservableObject, IDisposable
{
    private readonly ThemeService themeService;
    private readonly ThumbnailCacheService thumbnailCache = new();
    private readonly LocalApiService apiService = new();
    private readonly CancellationTokenSource lifetime = new();
    private DetectionStore? store;
    private WindowsObservation? observer;

    public MainViewModel(ThemeService themeService)
    {
        this.themeService = themeService;
        Library = new LibraryViewModel(thumbnailCache) { IsPrivacyBlurAll = themeService.Preferences.PrivacyBlurDefault };
        Timeline = new TimelineViewModel();
        Review = new CleanupReviewViewModel();
        Devices = new DevicesViewModel();
        Settings = new SettingsViewModel(themeService);

        themeService.ThemeChanged += (_, _) =>
        {
            OnPropertyChanged(nameof(IsDarkTheme));
            OnPropertyChanged(nameof(ThemeToggleLabel));
        };
    }

    public ThemeService ThemeService => themeService;
    public ThumbnailCacheService ThumbnailCache => thumbnailCache;
    public LibraryViewModel Library { get; }
    public TimelineViewModel Timeline { get; }
    public CleanupReviewViewModel Review { get; }
    public DevicesViewModel Devices { get; }
    public SettingsViewModel Settings { get; }

    [ObservableProperty] private AppDestination activeDestination = AppDestination.Library;
    [ObservableProperty] private bool isDarkTheme;
    [ObservableProperty] private bool isAccountDrawerOpen;
    [ObservableProperty] private bool isSignedIn;
    [ObservableProperty] private string accountSummary = "Local only";
    [ObservableProperty] private string apiOriginInput = "http://localhost:3001";
    [ObservableProperty] private string webOriginInput = "http://localhost:3000";
    [ObservableProperty] private string emailInput = "";
    [ObservableProperty] private string? authFeedback;
    [ObservableProperty] private string? toastMessage;
    [ObservableProperty] private bool isBusy;

    public string ThemeToggleLabel => themeService.IsDarkActive ? "Light" : "Dark";

    public event EventHandler? RequestReplayOpening;

    private Task? syntheticWorker;
    public async Task InitializeAsync()
    {
        IsDarkTheme = themeService.IsDarkActive;
        Library.IsLoading = true;
        try
        {
            var database = AgentControl.OpenStore();
            if (!SyntheticSession.Active) await database.InitializeAsync(lifetime.Token);
            observer = AgentControl.CreateObserver();
            store = database;
            if (SyntheticSession.Active)
                syntheticWorker = SyntheticSession.DetectAsync(database, observer, lifetime.Token);
            await RefreshLocalStateAsync();
        }
        catch (OperationCanceledException) when (lifetime.IsCancellationRequested) { }
        catch (Exception)
        {
            Library.ErrorMessage = "Local detection storage is temporarily unavailable.";
        }
        finally
        {
            Library.IsLoading = false;
        }
    }

    internal string? CaptureScope => CaptureQueue.CurrentScope(apiService.UserId, apiService.ServerOrigin);
    internal CaptureQueue? Captures => store is null || observer is null ? null : new(store, observer);

    public async Task RefreshLocalStateAsync()
    {
        if (store is null || lifetime.IsCancellationRequested)
            return;

        var token = lifetime.Token;
        try
        {
            var snapshot = await Task.Run(async () =>
            {
                var roots = await store.RootsAsync(token);
                await using var db = store.Open();
                var mediaRows = await db.Media
                    .AsNoTracking()
                    .OrderByDescending(m => m.LastObservedAt)
                    .Take(500)
                    .ToListAsync(token);

                var counts = await db.Media
                    .GroupBy(item => new { item.RootId, item.Availability })
                    .Select(group => new { group.Key.RootId, group.Key.Availability, Count = group.Count() })
                    .ToListAsync(token);

                var rootSummaries = roots.Select(root => new WatchRootSummary(
                    root.Id,
                    store.RevealPath(root.Path),
                    root.Enabled,
                    root.Recursive,
                    !root.Enabled ? "Disabled" : root.LastError ??
                        (root.Sweep is not null ? "Scanning" : root.LastCompletedAt is null ? "Pending scan" : "Scanned"),
                    counts.SingleOrDefault(c => c.RootId == root.Id && c.Availability == LocationAvailability.Available)?.Count ?? 0,
                    counts.SingleOrDefault(c => c.RootId == root.Id && c.Availability == LocationAvailability.Pending)?.Count ?? 0,
                    root.LastError)).ToArray();

                var ops = await db.CleanupOperations
                    .AsNoTracking()
                    .OrderByDescending(op => op.StartedAt)
                    .Take(100)
                    .ToListAsync(token);

                var historyRows = ops.Select(op => new LocalOperationHistoryRow(
                    op.Id,
                    op.Scope,
                    op.Stage,
                    op.StartedAt,
                    op.CheckpointAt,
                    op.Acknowledged,
                    op.Result ?? op.Stage)).ToArray();

                var pending = await db.Outbox.CountAsync(row => row.AcceptedSequence == null && !row.Terminal, token);
                var rejected = await db.Outbox.CountAsync(row => row.Terminal, token);
                var inbox = await db.Inbox.CountAsync(token);
                var syncError = await db.SyncCheckpoints
                    .Where(row => row.LastError != null)
                    .OrderByDescending(row => row.RetryAfter)
                    .Select(row => row.LastError)
                    .FirstOrDefaultAsync(token);

                var scope = CaptureScope;
                var bound = await db.SyncBindings.AsNoTracking().SingleOrDefaultAsync(token);
                if (scope is null || (bound is not null && bound.Scope != scope))
                {
                    mediaRows.Clear();
                    rootSummaries = [];
                    historyRows = [];
                }
                var ids = mediaRows.Select(m => m.Id).ToArray();
                var decisions = await db.Captures.AsNoTracking()
                    .Where(c => ids.Contains(c.Id) && (c.Scope == scope || c.Scope == null))
                    .ToDictionaryAsync(c => c.Id, token);
                var items = mediaRows.Select((m, idx) =>
                {
                    string path = "";
                    try { path = store.RevealPath(m.Path); } catch { }
                    decisions.TryGetValue(m.Id, out var capture);
                    return new MediaItemViewModel(
                        m.Id,
                        m.RootId,
                        path,
                        m.Type,
                        m.Size,
                        new DateTimeOffset(m.CreatedTicks, TimeSpan.Zero),
                        new DateTimeOffset(m.ModifiedTicks, TimeSpan.Zero),
                        DateTimeOffset.FromUnixTimeMilliseconds(m.LastObservedAt),
                        m.Availability,
                        capture is null && m.Lifecycle is LifecycleState.Active or LifecycleState.KeptForever
                            ? LifecycleState.AwaitingDecision : m.Lifecycle,
                        m.Version,
                        expiresAt: capture is { Status: not "Review", ExpiresAt: long ms }
                            ? DateTimeOffset.FromUnixTimeMilliseconds(ms) : null,
                        decisionTimezone: capture?.Zone ?? Settings.DefaultTimezone,
                        isTallFrame: idx % 5 == 1 || idx % 5 == 3,
                        captureStatus: capture?.Status);
                }).ToArray();

                return (rootSummaries, historyRows, pending, rejected, inbox, syncError, items,
                    running: SyntheticSession.Active ? syntheticWorker is { IsCompleted: false } : AgentControl.IsRunning());
            }, token);

            token.ThrowIfCancellationRequested();
            Library.ReplaceItems(snapshot.items);
            Timeline.UpdateItems(Library.AllItems);
            Review.UpdateLocalData(Library.AllItems, snapshot.historyRows);
            Devices.UpdateSnapshot(snapshot.running, snapshot.pending, snapshot.rejected, snapshot.inbox,
                snapshot.syncError, snapshot.rootSummaries);
            Settings.CachedThumbnailCount = thumbnailCache.CachedCount;

            // Load visible thumbnails asynchronously off the UI thread.
            if (!SyntheticSession.Active) _ = LoadThumbnailsAsync(snapshot.items.Take(48).ToArray(), token);
        }
        catch (OperationCanceledException) when (lifetime.IsCancellationRequested) { }
        catch (Exception)
        {
            ShowToast("Unable to refresh local detection database.");
        }
    }

    private async Task LoadThumbnailsAsync(IReadOnlyList<MediaItemViewModel> items, CancellationToken token)
    {
        foreach (var item in items)
        {
            if (token.IsCancellationRequested) break;
            await item.EnsureThumbnailAsync(thumbnailCache, decodeWidth: 360);
        }
        Library.UpdateCollectionCounts();
    }

    [RelayCommand]
    public void Navigate(AppDestination destination)
    {
        ActiveDestination = destination;
        if (destination == AppDestination.Review && IsSignedIn)
            _ = RefreshRemoteReviewsAsync();
        if (destination == AppDestination.Devices && IsSignedIn)
            _ = RefreshRemoteDevicesAsync();
    }

    [RelayCommand]
    public void ToggleTheme()
    {
        themeService.ToggleLightDark();
        IsDarkTheme = themeService.IsDarkActive;
        Settings.SelectedTheme = themeService.Preferences.Theme;
    }

    [RelayCommand]
    public void ReplayOpening() => RequestReplayOpening?.Invoke(this, EventArgs.Empty);

    [RelayCommand]
    public void OpenAccountDrawer() => IsAccountDrawerOpen = true;

    [RelayCommand]
    public void CloseAccountDrawer() => IsAccountDrawerOpen = false;

    [RelayCommand]
    public void ClearThumbnailCache()
    {
        thumbnailCache.Clear();
        Settings.CachedThumbnailCount = 0;
        ShowToast("Thumbnail cache cleared.");
    }

    [RelayCommand]
    public void StartAgent()
    {
        _ = RunDeviceActionAsync(() => Task.Run(AgentControl.Start), "Detection agent started.");
    }

    [RelayCommand]
    public void StopAgent()
    {
        _ = RunDeviceActionAsync(() => Task.Run(AgentControl.Stop), "Stop signal sent to detection agent.");
    }

    [RelayCommand]
    public void EnableStartAtSignIn()
    {
        _ = RunDeviceActionAsync(() => Task.Run(() => AgentControl.SetStartAtSignIn(true)),
            "Detection is scheduled to start at sign-in.");
    }

    [RelayCommand]
    public void DisableStartAtSignIn()
    {
        _ = RunDeviceActionAsync(() => Task.Run(() => AgentControl.SetStartAtSignIn(false)),
            "Start at sign-in is disabled.");
    }

    public async Task AddWatchRootAsync(string folderPath)
    {
        if (store is null || observer is null) return;
        await RunDeviceActionAsync(async () =>
        {
            var root = observer.ValidateRoot(folderPath);
            await store.AddRootAsync(root.Path, root.Identity, Devices.IncludeSubfolders,
                WindowsObservation.Contains, lifetime.Token);
        }, "Watch folder added.");
    }

    public async Task ConfigureSelectedRootAsync(bool enabled, bool remove, bool? recursive = null)
    {
        if (store is null || Devices.SelectedWatchRoot is not { } row) return;
        await RunDeviceActionAsync(
            () => store.ConfigureRootAsync(row.Id, enabled, remove, lifetime.Token, recursive),
            remove ? "Watch folder removed." : enabled ? "Watch folder enabled." : "Watch folder disabled.");
    }

    public async Task ConnectAndSignInAsync(string password)
    {
        if (SyntheticSession.Active) { AuthFeedback = "Local synthetic testing only."; return; }
        if (IsBusy) return;
        IsBusy = true;
        AuthFeedback = null;
        try
        {
            var server = new Uri(ApiOriginInput.Trim());
            var web = new Uri(WebOriginInput.Trim());
            apiService.Configure(server, web);
            var session = await apiService.SignInAsync(EmailInput, password, lifetime.Token);
            IsSignedIn = true;
            AccountSummary = session.userId[..8];
            AuthFeedback = "Signed in. Account metadata views are now available.";

            // Attempt device enrollment if not yet enrolled (preserving existing device bindings).
            try
            {
                using var deviceClient = new PhaseFourClient(server, web);
                await deviceClient.EnrollAsync(EmailInput.Trim(), password, lifetime.Token);
                AuthFeedback = "Signed in and device registered. Detection agent will sync metadata.";
            }
            catch (InvalidOperationException ex) when (ex.Message == "DEVICE_ALREADY_CONFIGURED")
            {
                AuthFeedback = "Signed in. Existing device identity preserved.";
            }
            catch (InvalidOperationException ex) when (ex.Message is "DEVICE_REVOKED" or "SYNC_IDENTITY_CHANGED")
            {
                AuthFeedback = "Signed in. Existing device binding cannot be reused; pending observations remain local.";
            }

            await RefreshRemoteDevicesAsync();
            await RefreshRemoteReviewsAsync();
        }
        catch (DeviceResponseException ex)
        {
            AuthFeedback = $"Sign-in could not be completed ({ex.Code}).";
        }
        catch (ArgumentException)
        {
            AuthFeedback = "Invalid server or web origin. Loopback HTTP or HTTPS is required.";
        }
        catch (Exception)
        {
            AuthFeedback = "Server is unreachable or returned an unexpected response.";
        }
        finally
        {
            IsBusy = false;
        }
    }

    public async Task RegisterAccountAsync(string password)
    {
        if (SyntheticSession.Active) { AuthFeedback = "Local synthetic testing only."; return; }
        if (IsBusy) return;
        IsBusy = true;
        AuthFeedback = null;
        try
        {
            apiService.Configure(new Uri(ApiOriginInput.Trim()), new Uri(WebOriginInput.Trim()));
            await apiService.RegisterAsync(EmailInput, password, lifetime.Token);
            AuthFeedback = "Account registration requested. Check the local development adapter for verification.";
        }
        catch (DeviceResponseException ex)
        {
            AuthFeedback = $"Registration could not be completed ({ex.Code}).";
        }
        catch (Exception)
        {
            AuthFeedback = "Unable to reach the configured server.";
        }
        finally
        {
            IsBusy = false;
        }
    }

    [RelayCommand]
    public void SignOut()
    {
        apiService.SignOutLocal();
        IsSignedIn = false;
        AccountSummary = "Local only";
        Devices.ConnectedDevices.Clear();
        Review.ReviewBatches.Clear();
        ShowToast("Signed out of account session. Local detection continues independently.");
    }

    public async Task RefreshRemoteDevicesAsync()
    {
        if (!apiService.IsSignedIn) return;
        try
        {
            var devices = await apiService.ListDevicesAsync(lifetime.Token);
            var rows = devices.Select(d => new ConnectedDeviceRow(
                d.deviceId,
                d.name,
                d.platform,
                d.platformVersion,
                d.appVersion,
                d.status,
                d.availability,
                d.capabilities.Length == 0 ? "none" : string.Join(", ", d.capabilities),
                d.lastSeenAt ?? "Never synced",
                false)).ToArray();
            Devices.UpdateConnectedDevices(rows);
        }
        catch (Exception)
        {
            Devices.StatusFeedback = "Connected devices could not be retrieved right now.";
        }
    }

    public async Task RefreshRemoteReviewsAsync()
    {
        if (!apiService.IsSignedIn) return;
        Review.IsLoading = true;
        try
        {
            var list = await apiService.ListReviewsAsync(lifetime.Token);
            var batches = new List<ReviewBatchRow>();
            foreach (var r in list.items.Take(20))
            {
                var detail = await apiService.GetReviewAsync(r.batchId, lifetime.Token);
                if (detail is null) continue;
                var totalDisplay = long.TryParse(detail.knownTotalBytes, out var bytes)
                    ? ByteSizeFormatter.Format(bytes)
                    : $"{detail.knownTotalBytes} B";
                batches.Add(new ReviewBatchRow(
                    detail.batchId,
                    detail.deviceId,
                    detail.reviewDate,
                    detail.totalCount,
                    totalDisplay,
                    detail.unknownSizeCount,
                    IsWindowsCleanupDisabled: true));
            }
            Review.UpdateRemoteBatches(batches);
            Review.StatusMessage = batches.Count == 0 ? "No open review batches from backend." : null;
        }
        catch (Exception)
        {
            Review.StatusMessage = "Review batches could not be retrieved right now.";
        }
        finally
        {
            Review.IsLoading = false;
        }
    }

    private async Task RunDeviceActionAsync(Func<Task> action, string successToast)
    {
        if (SyntheticSession.Active) { Devices.StatusFeedback = "Synthetic capture folders are fixed."; return; }
        if (IsBusy) return;
        IsBusy = true;
        Devices.StatusFeedback = null;
        try
        {
            await action();
            await RefreshLocalStateAsync();
            ShowToast(successToast);
        }
        catch (ObservationException ex)
        {
            Devices.StatusFeedback = $"Folder was not added ({ex.Failure}).";
        }
        catch (InvalidOperationException ex) when (ex.Message == "ROOT_OVERLAP")
        {
            Devices.StatusFeedback = "This folder is already selected or overlaps another watch folder.";
        }
        catch (Exception)
        {
            Devices.StatusFeedback = "The requested operation could not be completed.";
        }
        finally
        {
            IsBusy = false;
        }
    }

    public void ShowToast(string message)
    {
        ToastMessage = message;
    }

    public void Dispose()
    {
        lifetime.Cancel();
        lifetime.Dispose();
        apiService.Dispose();
        foreach (var item in Library.AllItems)
            item.CancelThumbnailLoad();
    }
}
