using System.Diagnostics;
using System.Diagnostics.Tracing;
using Memento.Core.Abstractions;
using Memento.Data;
using Memento.Platform.Windows;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Memento.Agent;

public sealed class DetectionWorker(DetectionStore store, WindowsObservation windows, Reconciliation reconciliation)
{
    private static readonly TimeSpan PollInterval = TimeSpan.FromMilliseconds(300);
    private static readonly TimeSpan PeriodicScan = TimeSpan.FromMinutes(15);
    private readonly Dictionary<Guid, RootWake> active = [];

    public async Task RunAsync(CancellationToken cancellationToken)
    {
        using var timer = new PeriodicTimer(PollInterval);
        try
        {
            do
            {
                try { await TickAsync(cancellationToken); }
                catch (Exception exception) when (exception is SqliteException or DbUpdateException)
                {
                    DetectionLog.Instance.Fault("DATABASE_UNAVAILABLE");
                    await Task.Delay(TimeSpan.FromSeconds(3), cancellationToken);
                }
            }
            while (await timer.WaitForNextTickAsync(cancellationToken));
        }
        catch (OperationCanceledException) when (cancellationToken.IsCancellationRequested) { }
        finally
        {
            foreach (var root in active.Values)
                root.Dispose();
            active.Clear();
        }
    }

    private async Task TickAsync(CancellationToken cancellationToken)
    {
        var enabled = (await store.RootsAsync(cancellationToken)).Where(root => root.Enabled).ToArray();
        if (SyntheticSession.Active) SyntheticSession.ValidateRoots(store, enabled);
        var enabledIds = enabled.Select(root => root.Id).ToHashSet();
        foreach (var inactive in active.Keys.Where(id => !enabledIds.Contains(id)).ToArray())
        {
            active[inactive].Dispose();
            active.Remove(inactive);
        }

        foreach (var root in enabled)
        {
            cancellationToken.ThrowIfCancellationRequested();
            if (!active.TryGetValue(root.Id, out var wake))
            {
                // Resuming the saved frontier can miss changes made before the watcher
                // started in directories the interrupted sweep already visited.
                wake = new RootWake { RetrySoon = root.Sweep is not null };
                active.Add(root.Id, wake);
            }

            var now = Stopwatch.GetTimestamp();
            if (wake.TakeFault() is { } watcherFault)
            {
                wake.DropWatcher();
                DetectionLog.Instance.Fault(watcherFault);
            }
            if (!wake.Scanning && !wake.ShouldScan(now))
                continue;

            if (!wake.Scanning)
            {
                wake.Scanning = true;
                var path = store.RevealPath(root.Path);
                try
                {
                    windows.ValidateRoot(path, store.RevealIdentity(root), cancellationToken);
                    wake.EnsureWatcher(path, root.Recursive);
                }
                catch (Exception exception) when (exception is ObservationException or IOException
                    or ArgumentException or UnauthorizedAccessException)
                {
                    wake.DropWatcher();
                    DetectionLog.Instance.Fault("WATCHER_UNAVAILABLE");
                }
            }

            var result = await reconciliation.StepAsync(root, cancellationToken);
            wake.RetrySoon |= result.RetrySoon;
            if (result.Failure is not null)
                DetectionLog.Instance.Fault(result.Failure.Value.ToString());
            if (!result.Complete)
                continue;

            wake.Scanning = false;
            if (result.Failure is not null)
            {
                wake.DropWatcher();
                wake.NextSweep = After(TimeSpan.FromSeconds(Math.Min(60, 3 * (root.Attempts + 1))));
            }
            else
            {
                wake.NextSweep = After(wake.RetrySoon ? TimeSpan.FromSeconds(3) : PeriodicScan);
            }
            wake.RetrySoon = false;
        }
    }

    private static long After(TimeSpan delay) => Stopwatch.GetTimestamp() + (long)(delay.TotalSeconds * Stopwatch.Frequency);

    internal sealed class RootWake : IDisposable
    {
        private readonly object gate = new();
        private FileSystemWatcher? watcher;
        private long firstEvent;
        private long lastEvent;
        private string? fault;

        public long NextSweep { get; set; }
        public bool Scanning { get; set; }
        public bool RetrySoon { get; set; }

        public string? TakeFault()
        {
            lock (gate)
            {
                var result = fault;
                fault = null;
                return result;
            }
        }

        public bool ShouldScan(long now)
        {
            lock (gate)
            {
                if (now < NextSweep && (firstEvent == 0 ||
                    (Stopwatch.GetElapsedTime(lastEvent, now) < TimeSpan.FromMilliseconds(300) &&
                     Stopwatch.GetElapsedTime(firstEvent, now) < TimeSpan.FromSeconds(3))))
                    return false;
                firstEvent = lastEvent = 0;
                return true;
            }
        }

        public void EnsureWatcher(string path, bool recursive)
        {
            if (watcher is not null)
                return;

            var candidate = new FileSystemWatcher(path)
            {
                IncludeSubdirectories = recursive,
                InternalBufferSize = 8192,
                NotifyFilter = NotifyFilters.FileName | NotifyFilters.DirectoryName |
                    NotifyFilters.LastWrite | NotifyFilters.Size | NotifyFilters.Security
            };
            candidate.Created += OnEvent;
            candidate.Changed += OnEvent;
            candidate.Deleted += OnEvent;
            candidate.Renamed += OnEvent;
            candidate.Error += OnError;
            try { candidate.EnableRaisingEvents = true; }
            catch { candidate.Dispose(); throw; }
            watcher = candidate;
        }

        public void DropWatcher()
        {
            watcher?.Dispose();
            watcher = null;
        }

        public void Dispose() => DropWatcher();

        private void OnEvent(object sender, FileSystemEventArgs args) => MarkChanged(Stopwatch.GetTimestamp());

        internal void MarkChanged(long now)
        {
            // The event path is deliberately discarded. A bounded signal requests verification
            // of the selected root, including ambiguous renames and changes inside bursts.
            lock (gate)
            {
                lastEvent = now;
                if (firstEvent == 0)
                    firstEvent = lastEvent;
            }
        }

        private void OnError(object sender, ErrorEventArgs args) => MarkFault(args.GetException());

        internal void MarkFault(Exception faultError)
        {
            lock (gate)
            {
                fault = faultError is InternalBufferOverflowException ? "WATCHER_OVERFLOW" : "WATCHER_RECONCILE";
                firstEvent = lastEvent = Stopwatch.GetTimestamp();
            }
        }
    }
}

[EventSource(Name = "Memento-Windows-Detection")]
internal sealed class DetectionLog : EventSource
{
    internal static readonly DetectionLog Instance = new();

    [Event(1, Level = EventLevel.Warning)]
    public void Fault(string failureCode) => WriteEvent(1, failureCode);
}
