using System.Windows;
using System.Windows.Threading;
using Memento.Agent;
using Memento.Core.Abstractions;
using Memento.Data;
using Memento.Platform.Windows;
using Microsoft.EntityFrameworkCore;

namespace Memento.App;

public partial class MainWindow : Window, IDisposable
{
    private readonly CancellationTokenSource lifetime = new();
    private readonly CancellationToken cancellation;
    private readonly DispatcherTimer refreshTimer = new() { Interval = TimeSpan.FromSeconds(2) };
    private DetectionStore? store;
    private WindowsObservation? observer;
    private bool working;

    public MainWindow()
    {
        cancellation = lifetime.Token;
        InitializeComponent();
        Loaded += async (_, _) => await RunAsync(async () =>
        {
            var database = AgentControl.OpenStore();
            await database.InitializeAsync(cancellation);
            observer = AgentControl.CreateObserver();
            store = database;
            refreshTimer.Start();
        });
        refreshTimer.Tick += async (_, _) => await RunAsync(() => Task.CompletedTask, clearFeedback: false);
        Closed += (_, _) => Dispose();
    }

    public void Dispose()
    {
        if (cancellation.IsCancellationRequested)
            return;
        refreshTimer.Stop();
        lifetime.Cancel();
        lifetime.Dispose();
        GC.SuppressFinalize(this);
    }

    private async void AddRoot(object sender, RoutedEventArgs e)
    {
        if (store is null || observer is null || working)
            return;

        var picker = new Microsoft.Win32.OpenFolderDialog { Title = "Choose a folder to watch" };
        if (picker.ShowDialog(this) != true)
            return;

        await RunAsync(async () =>
        {
            var root = observer.ValidateRoot(picker.FolderName);
            await store.AddRootAsync(root.Path, root.Identity, Recursive.IsChecked == true,
                WindowsObservation.Contains, cancellation);
        });
    }

    private async void EnableRoot(object sender, RoutedEventArgs e) => await ConfigureAsync(enabled: true, remove: false);
    private async void DisableRoot(object sender, RoutedEventArgs e) => await ConfigureAsync(enabled: false, remove: false);
    private async void RemoveRoot(object sender, RoutedEventArgs e) => await ConfigureAsync(enabled: false, remove: true);
    private async void ApplyRecursion(object sender, RoutedEventArgs e)
    {
        if (store is not null && Roots.SelectedItem is RootRow row)
            await RunAsync(() => store.ConfigureRootAsync(row.Id, row.Enabled, false, cancellation,
                recursive: Recursive.IsChecked == true));
    }
    private async void Start(object sender, RoutedEventArgs e) => await RunAsync(() => Task.Run(AgentControl.Start));
    private async void Stop(object sender, RoutedEventArgs e) => await RunAsync(() => Task.Run(AgentControl.Stop));

    private async void EnableStartup(object sender, RoutedEventArgs e) => await SetStartupAsync(true);
    private async void DisableStartup(object sender, RoutedEventArgs e) => await SetStartupAsync(false);

    private async void Connect(object sender, RoutedEventArgs e)
    {
        if (store is null || working)
            return;
        var password = Password.Password;
        Password.Clear();
        await RunAsync(async () =>
        {
            using var client = new PhaseFourClient(new Uri(ApiOrigin.Text), new Uri(WebOrigin.Text));
            await client.EnrollAsync(Email.Text.Trim(), password, cancellation);
            Feedback.Text = "Device registered. The detection agent will send pending metadata.";
        });
    }

    private async Task SetStartupAsync(bool enabled)
    {
        await RunAsync(async () =>
        {
            await Task.Run(() => AgentControl.SetStartAtSignIn(enabled));
            Feedback.Text = enabled ? "Detection is scheduled to start at sign-in." : "Start at sign-in is disabled.";
        });
    }

    private async Task ConfigureAsync(bool enabled, bool remove)
    {
        if (store is not null && Roots.SelectedItem is RootRow row)
            await RunAsync(() => store.ConfigureRootAsync(row.Id, enabled, remove, cancellation));
    }

    private async Task RunAsync(Func<Task> work, bool clearFeedback = true)
    {
        if (working || cancellation.IsCancellationRequested)
            return;
        working = true;
        if (clearFeedback)
            Feedback.Text = "";
        try
        {
            await work();
            await RefreshAsync();
        }
        catch (OperationCanceledException) when (cancellation.IsCancellationRequested) { }
        catch (ObservationException exception)
        {
            Feedback.Text = $"Folder was not added ({exception.Failure}).";
        }
        catch (InvalidOperationException exception) when (exception.Message == "ROOT_OVERLAP")
        {
            Feedback.Text = "This folder is already selected or overlaps another watch folder.";
        }
        catch (DeviceResponseException exception)
        {
            Feedback.Text = $"Device connection could not be completed ({exception.Code}).";
        }
        catch (InvalidOperationException exception) when (exception.Message == "DEVICE_ALREADY_CONFIGURED")
        {
            Feedback.Text = "A device connection is already configured. Start detection to resume synchronization.";
        }
        catch (InvalidOperationException exception) when (exception.Message is "DEVICE_REVOKED" or "SYNC_IDENTITY_CHANGED")
        {
            Feedback.Text = "The existing device or account binding cannot be reused. Pending observations are retained locally.";
        }
        catch (Exception)
        {
            Feedback.Text = "The detection settings or status are temporarily unavailable.";
        }
        finally { working = false; }
    }

    private async Task RefreshAsync()
    {
        if (store is null)
            return;
        var token = cancellation;
        var snapshot = await Task.Run(async () =>
        {
            var roots = await store.RootsAsync(token);
            await using var db = store.Open();
            var counts = await db.Media.GroupBy(item => new { item.RootId, item.Availability })
                .Select(group => new { group.Key.RootId, group.Key.Availability, Count = group.Count() })
                .ToListAsync(token);
            var rows = roots.Select(root => new RootRow(root.Id, store.RevealPath(root.Path), root.Enabled,
                root.Recursive, !root.Enabled ? "Disabled" : root.LastError ??
                    (root.Sweep is not null ? "Scanning" : root.LastCompletedAt is null ? "Pending scan" : "Scanned"),
                counts.SingleOrDefault(count => count.RootId == root.Id &&
                    count.Availability == LocationAvailability.Available)?.Count ?? 0,
                counts.SingleOrDefault(count => count.RootId == root.Id &&
                    count.Availability == LocationAvailability.Pending)?.Count ?? 0)).ToArray();
            var pending = await db.Outbox.CountAsync(row => row.AcceptedSequence == null && !row.Terminal, token);
            var conflicts = await db.Outbox.CountAsync(row => row.Terminal, token);
            var syncError = await db.SyncCheckpoints.Where(row => row.LastError != null)
                .OrderByDescending(row => row.RetryAfter).Select(row => row.LastError).FirstOrDefaultAsync(token);
            return (rows, pending, conflicts, syncError, running: AgentControl.IsRunning());
        }, token);

        token.ThrowIfCancellationRequested();
        Status.Text = $"{(snapshot.running ? "Detection agent running" : "Detection agent stopped")} · " +
            $"{snapshot.pending} awaiting sync · {snapshot.conflicts} rejected" +
            (snapshot.syncError is null ? "" : $" · {snapshot.syncError}");
        var selected = (Roots.SelectedItem as RootRow)?.Id;
        Roots.ItemsSource = snapshot.rows;
        Roots.SelectedItem = snapshot.rows.FirstOrDefault(row => row.Id == selected);
    }

    private sealed record RootRow(Guid Id, string Path, bool Enabled, bool Recursive, string Status, int Ready, int Pending);
}
