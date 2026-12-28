using System.Diagnostics;
using System.Security.AccessControl;
using System.Security.Principal;
using Memento.Agent;
using Memento.Core.Abstractions;
using Memento.Core.Domain;
using Memento.Data;
using Memento.Platform.Windows;
using Microsoft.EntityFrameworkCore;
using Xunit;

namespace Memento.Tests;

public sealed class WindowsDetectionTests : IAsyncLifetime
{
    private static readonly TimeSpan Window = TimeSpan.FromSeconds(2);
    private readonly string fixture = WindowsFixture.NewPath();
    private readonly TestClock clock = new();
    private readonly WindowsObservation windows = new();
    private string Root => Path.Combine(fixture, "selected");
    private DetectionStore store = null!;
    private static readonly CancellationToken Token = CancellationToken.None;

    public async Task InitializeAsync()
    {
        Directory.CreateDirectory(Root);
        store = new DetectionStore(Path.Combine(fixture, "test.db"), new WindowsLocalProtection());
        await store.InitializeAsync(Token);
    }

    public Task DisposeAsync()
    {
        Microsoft.Data.Sqlite.SqliteConnection.ClearAllPools();
        Directory.Delete(fixture, recursive: true);
        return Task.CompletedTask;
    }

    [Fact]
    public async Task ValidatesRootsAndRejectsDuplicateOverlapAndProtectedPaths()
    {
        Assert.Equal(ObservationFailure.UnsafePath, Assert.Throws<ObservationException>(() => windows.ValidateRoot("")).Failure);
        Assert.Equal(ObservationFailure.Missing,
            Assert.Throws<ObservationException>(() => windows.ValidateRoot(Path.Combine(Root, "absent"))).Failure);
        Assert.Equal(ObservationFailure.UnsafePath,
            Assert.Throws<ObservationException>(() => windows.ValidateRoot(Environment.GetFolderPath(Environment.SpecialFolder.Windows))).Failure);
        Assert.Equal(ObservationFailure.UnsafePath,
            Assert.Throws<ObservationException>(() => new WindowsObservation(fixture).ValidateRoot(Root)).Failure);
        var child = Directory.CreateDirectory(Path.Combine(Root, "child")).FullName;
        await SelectAsync(Root);
        await Assert.ThrowsAsync<InvalidOperationException>(() => SelectAsync(Root + "\\"));
        await Assert.ThrowsAsync<InvalidOperationException>(() => SelectAsync(child));
        await Assert.ThrowsAsync<InvalidOperationException>(() => SelectAsync(fixture));
    }

    [Fact]
    public async Task NativeJunctionAndPathPrefixCannotEscapeRoot()
    {
        var root = windows.ValidateRoot(Root);
        var sibling = Directory.CreateDirectory(Path.Combine(fixture, "selected-other")).FullName;
        var outside = Path.Combine(sibling, "secret.jpg");
        File.WriteAllText(outside, "test fixture");
        var junction = Path.Combine(Root, "junction");
        using var process = Process.Start(new ProcessStartInfo
        {
            FileName = Path.Combine(Environment.SystemDirectory, "cmd.exe"),
            Arguments = $"/d /c mklink /J \"{junction}\" \"{sibling}\"",
            UseShellExecute = false, CreateNoWindow = true
        })!;
        await process.WaitForExitAsync(Token);
        Assert.Equal(0, process.ExitCode);
        try
        {
            Assert.Empty(windows.Enumerate(Root, root.Identity, Root, Token));
            Assert.Equal(ObservationFailure.UnsafePath,
                Assert.Throws<ObservationException>(() => windows.Probe(Root, root.Identity, Path.Combine(junction, "secret.jpg"))).Failure);
            Assert.Equal(ObservationFailure.UnsafePath,
                Assert.Throws<ObservationException>(() => windows.Probe(Root, root.Identity, outside)).Failure);
        }
        finally { Directory.Delete(junction); }
    }

    [Fact]
    public async Task RealScanRespectsRecursionAndRepairsMissedRenameMoveReplaceAndDelete()
    {
        var rootId = await SelectAsync(Root);
        var nested = Directory.CreateDirectory(Path.Combine(Root, "nested")).FullName;
        var file = Path.Combine(Root, "photo.jpg");
        File.WriteAllText(file, "initial");
        File.WriteAllText(Path.Combine(Root, "memo.txt"), "unclassified");
        await SweepAsync(rootId);
        Assert.Equal(LocationAvailability.Pending, (await ItemsAsync()).Single().Availability);
        Assert.Empty(await OutboxAsync());
        clock.AdjustWallClock(TimeSpan.FromHours(1));
        await SweepAsync(rootId);
        Assert.Empty(await OutboxAsync());
        clock.Advance(Window);
        await SweepAsync(rootId);
        await SweepAsync(rootId);
        var first = (await ItemsAsync()).Single();
        Assert.Equal(LifecycleState.AwaitingDecision, first.Lifecycle);
        Assert.Single(await OutboxAsync());

        var renamed = Path.Combine(Root, "renamed.jpg");
        File.Move(file, renamed);
        await SweepAsync(rootId);
        clock.Advance(Window);
        await SweepAsync(rootId);
        Assert.Equal(first.Id, (await ItemsAsync()).Single().Id);
        Assert.Equal(renamed, store.RevealPath((await ItemsAsync()).Single().Path));

        var moved = Path.Combine(nested, "moved.jpg");
        File.Move(renamed, moved);
        await SweepAsync(rootId);
        clock.Advance(Window);
        await SweepAsync(rootId);
        Assert.Equal(first.Id, (await ItemsAsync()).Single().Id);
        Assert.Equal(moved, store.RevealPath((await ItemsAsync()).Single().Path));

        // Replace with a different object at the same path while the original still exists.
        var retired = Path.Combine(fixture, "retired.jpg");
        File.Move(moved, retired);
        File.WriteAllText(moved, "replacement");
        await SweepAsync(rootId);
        clock.Advance(Window);
        await SweepAsync(rootId);
        var after = await ItemsAsync();
        Assert.Equal(LocationAvailability.Missing, after.Single(row => row.Id == first.Id).Availability);
        var replacement = after.Single(row => row.Id != first.Id);
        Assert.Equal(LocationAvailability.Available, replacement.Availability);
        File.Delete(moved);
        await SweepAsync(rootId);
        Assert.Equal(LocationAvailability.Missing, (await ItemsAsync()).Single(row => row.Id == replacement.Id).Availability);

        await store.ConfigureRootAsync(rootId, true, false, Token, recursive: false);
        File.WriteAllText(Path.Combine(nested, "ignored.jpg"), "not under a recursive root");
        await SweepAsync(rootId);
        Assert.Equal(2, (await ItemsAsync()).Length);
    }

    [Fact]
    public async Task RealWritesLocksAndPermissionLossCannotBecomeReadyPrematurely()
    {
        var id = await SelectAsync(Root);
        var file = Path.Combine(Root, "recording.mp4");
        using (var open = new FileStream(file, FileMode.CreateNew, FileAccess.Write, FileShare.Read))
        {
            open.WriteByte(1);
            open.Flush();
            await SweepAsync(id);
            clock.Advance(Window);
            await SweepAsync(id);
            Assert.Empty(await OutboxAsync());
        }

        await SweepAsync(id);
        File.AppendAllText(file, "second chunk");
        clock.Advance(Window);
        await SweepAsync(id);
        Assert.Empty(await OutboxAsync());
        clock.Advance(Window);
        await SweepAsync(id);
        Assert.Single(await OutboxAsync());

        var info = new FileInfo(file);
        var original = info.GetAccessControl().GetSecurityDescriptorBinaryForm();
        var denied = info.GetAccessControl();
        using var identity = WindowsIdentity.GetCurrent();
        denied.AddAccessRule(new FileSystemAccessRule(identity.User!, FileSystemRights.ReadData, AccessControlType.Deny));
        info.SetAccessControl(denied);
        try
        {
            await SweepAsync(id);
            Assert.Equal(LocationAvailability.PermissionRequired, (await ItemsAsync()).Single().Availability);
        }
        finally
        {
            var restored = new FileSecurity();
            restored.SetSecurityDescriptorBinaryForm(original, AccessControlSections.Access);
            info.SetAccessControl(restored);
        }
        await SweepAsync(id);
        clock.Advance(Window);
        await SweepAsync(id);
        Assert.Equal(LocationAvailability.Available, (await ItemsAsync()).Single().Availability);
    }

    [Fact]
    public async Task CleanupPreflightChecksThePersistedRevisionAndTheCurrentWindowsFile()
    {
        var rootId = await SelectAsync(Root);
        var path = Path.Combine(Root, "cleanup.jpg");
        File.WriteAllText(path, "observed");
        await SweepAsync(rootId);
        clock.Advance(Window);
        await SweepAsync(rootId);

        var item = (await ItemsAsync()).Single();
        var preflight = new WindowsCleanupPreflight(store, windows);
        Task<string?> CheckAsync() => preflight.CheckAsync(item.Id, item.Version, Token);
        Assert.Null(await CheckAsync());
        Assert.Equal("STALE_VERSION", await preflight.CheckAsync(item.Id, item.Version + 1, Token));
        Assert.Equal("PROTECTED", await new WindowsCleanupPreflight(store, new WindowsObservation(Root))
            .CheckAsync(item.Id, item.Version, Token));
        await using (var locked = new FileStream(path, FileMode.Open, FileAccess.ReadWrite, FileShare.None))
            Assert.Equal("LOCKED", await CheckAsync());

        var file = new FileInfo(path);
        var security = file.GetAccessControl();
        var original = security.GetSecurityDescriptorBinaryForm();
        using var identity = WindowsIdentity.GetCurrent();
        security.AddAccessRule(new FileSystemAccessRule(identity.User!, FileSystemRights.Delete, AccessControlType.Deny));
        // NTFS can also authorize deletion via DELETE_CHILD on the parent.
        // Deny both routes on this synthetic fixture regardless of inherited ACLs.
        var parent = file.Directory!;
        var directoryAcl = parent.GetAccessControl();
        var originalDirectory = directoryAcl.GetSecurityDescriptorBinaryForm();
        directoryAcl.AddAccessRule(new FileSystemAccessRule(identity.User!,
            FileSystemRights.DeleteSubdirectoriesAndFiles, AccessControlType.Deny));
        parent.SetAccessControl(directoryAcl);
        try
        {
            file.SetAccessControl(security);
            Assert.Equal("PERMISSION_DENIED", await CheckAsync());
        }
        finally
        {
            var restoredDirectory = new DirectorySecurity();
            restoredDirectory.SetSecurityDescriptorBinaryForm(originalDirectory, AccessControlSections.Access);
            parent.SetAccessControl(restoredDirectory);
            var restored = new FileSecurity();
            restored.SetSecurityDescriptorBinaryForm(original, AccessControlSections.Access);
            file.SetAccessControl(restored);
        }

        File.AppendAllText(path, "changed");
        Assert.Equal("UNSTABLE", await CheckAsync());
        File.Move(path, Path.Combine(fixture, "original.jpg"));
        Assert.Equal("MISSING", await CheckAsync());
        File.WriteAllText(path, "replacement");
        Assert.Equal("IDENTITY_CHANGED", await CheckAsync());
        Assert.Equal("replacement", File.ReadAllText(path));
    }

    [Fact]
    public async Task UnavailableRootRecoversWithoutAdoptingAReplacementDirectory()
    {
        var id = await SelectAsync(Root);
        File.WriteAllText(Path.Combine(Root, "original.jpg"), "initial");
        await SweepAsync(id);
        clock.Advance(Window);
        await SweepAsync(id);
        var original = (await ItemsAsync()).Single();

        var detached = Path.Combine(fixture, "detached");
        Directory.Move(Root, detached);
        await SweepAsync(id);
        Assert.Equal(LocationAvailability.Unavailable, (await ItemsAsync()).Single().Availability);
        Directory.CreateDirectory(Root);
        File.WriteAllText(Path.Combine(Root, "replacement.jpg"), "outside the selected identity");
        await SweepAsync(id);
        Assert.Equal(LocationAvailability.Excluded, (await ItemsAsync()).Single().Availability);

        Directory.Move(Root, Path.Combine(fixture, "replacement"));
        Directory.Move(detached, Root);
        await SweepAsync(id);
        clock.Advance(Window);
        await SweepAsync(id);
        var recovered = (await ItemsAsync()).Single();
        Assert.Equal(original.Id, recovered.Id);
        Assert.Equal(LocationAvailability.Available, recovered.Availability);
    }

    [Fact]
    public async Task CheckpointRecoveryAndAtomicOutboxUseRealSqlite()
    {
        var id = await SelectAsync(Root);
        var child = Directory.CreateDirectory(Path.Combine(Root, "child"));
        File.WriteAllText(Path.Combine(child.FullName, "capture.jpg"), "test media");
        var scanner = Scanner(clock);
        var root = (await store.RootsAsync(Token)).Single();
        Assert.False((await scanner.StepAsync(root, Token)).Complete);
        var checkpoint = Assert.IsType<ScanDirectory>(await store.NextDirectoryAsync(id, Token));

        // Recreate the store and worker with a scan still in progress.
        store = new DetectionStore(Path.Combine(fixture, "test.db"), new WindowsLocalProtection());
        await store.InitializeAsync(Token);
        Assert.Equal(checkpoint.DirectoryKey, (await store.NextDirectoryAsync(id, Token))!.DirectoryKey);
        await SweepAsync(id);
        clock.Advance(Window);
        await using (var db = store.Open())
        {
            await db.Database.ExecuteSqlRawAsync("""
                CREATE TRIGGER fixture_fail_outbox BEFORE INSERT ON Outbox
                BEGIN SELECT RAISE(ABORT, 'fixture'); END;
                """, Token);
        }
        await Assert.ThrowsAsync<DbUpdateException>(() => SweepAsync(id));
        Assert.Empty(await OutboxAsync());
        Assert.Equal(LocationAvailability.Pending, (await ItemsAsync()).Single().Availability);
        await using (var db = store.Open())
            await db.Database.ExecuteSqlRawAsync("DROP TRIGGER fixture_fail_outbox", Token);
        await SweepAsync(id);
        Assert.Single(await OutboxAsync());
        var row = (await ItemsAsync()).Single();
        Assert.Equal(1, row.Version);
        Assert.Equal(LocationAvailability.Available, row.Availability);
        Assert.DoesNotContain(child.FullName, System.Text.Encoding.UTF8.GetString(row.Path), StringComparison.OrdinalIgnoreCase);
        await store.ConfigureRootAsync(id, false, false, Token);
        Assert.Equal(LocationAvailability.Excluded, (await ItemsAsync()).Single().Availability);
    }

    [Fact]
    public async Task NativeWatcherAcceleratesBurstAndRestartsAfterInterruption()
    {
        var rootId = await SelectAsync(Root);
        using var lifetime = new CancellationTokenSource(TimeSpan.FromSeconds(20));
        var worker = new DetectionWorker(store, windows, Scanner(TimeProvider.System, TimeSpan.FromMilliseconds(250)));
        var running = worker.RunAsync(lifetime.Token);
        try
        {
            await WaitForAsync(async () => (await store.RootsAsync(lifetime.Token)).Single().LastCompletedAt is not null,
                lifetime.Token);
            var image = Path.Combine(Root, "burst.jpg");
            for (var count = 0; count < 40; count++)
                File.AppendAllText(image, "change");
            await WaitForAsync(async () => (await OutboxAsync()).Length == 1, lifetime.Token);
            Assert.Single(await ItemsAsync());
        }
        finally { await lifetime.CancelAsync(); await running; }

        File.WriteAllText(Path.Combine(Root, "offline.jpg"), "missed event");
        await SweepAsync(rootId);
        clock.Advance(Window);
        await SweepAsync(rootId);
        Assert.Equal(2, (await ItemsAsync()).Length);
    }

    [Fact]
    public async Task StartupRescanFindsFilesInDirectoriesAlreadyVisitedBeforeInterruption()
    {
        var rootId = await SelectAsync(Root);
        Directory.CreateDirectory(Path.Combine(Root, "child"));
        using var lifetime = new CancellationTokenSource(TimeSpan.FromSeconds(15));
        var scanner = Scanner(TimeProvider.System, TimeSpan.FromMilliseconds(250));
        var root = (await store.RootsAsync(lifetime.Token)).Single();
        Assert.False((await scanner.StepAsync(root, lifetime.Token)).Complete);
        var remaining = Assert.IsType<ScanDirectory>(await store.NextDirectoryAsync(rootId, lifetime.Token));
        Assert.Equal(Path.Combine(Root, "child"), store.RevealPath(remaining.Path));

        File.WriteAllText(Path.Combine(Root, "written-while-stopped.jpg"), "test fixture");
        var running = new DetectionWorker(store, windows, scanner).RunAsync(lifetime.Token);
        try
        {
            await WaitForAsync(async () => (await OutboxAsync()).Length == 1, lifetime.Token);
            Assert.Equal(LocationAvailability.Available, (await ItemsAsync()).Single().Availability);
        }
        finally { await lifetime.CancelAsync(); await running; }
    }

    [Fact]
    public async Task NativeWatcherReportsOverflowAndScannerRepairsIt()
    {
        var root = await SelectAsync(Root);
        using var watcher = new FileSystemWatcher(Root)
        {
            InternalBufferSize = 4096,
            NotifyFilter = NotifyFilters.FileName
        };
        var entered = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        var error = new TaskCompletionSource<Exception>(TaskCreationOptions.RunContinuationsAsynchronously);
        using var release = new ManualResetEventSlim();
        watcher.Created += (_, _) =>
        {
            entered.TrySetResult();
            release.Wait(TimeSpan.FromSeconds(10));
        };
        watcher.Error += (_, args) => error.TrySetResult(args.GetException());
        watcher.EnableRaisingEvents = true;
        try
        {
            File.WriteAllText(Path.Combine(Root, "start.fixture"), "fixture");
            await entered.Task.WaitAsync(TimeSpan.FromSeconds(5));
            var prefix = new string('a', 96);
            for (var index = 0; index < 700; index++)
                File.WriteAllText(Path.Combine(Root, $"{prefix}{index}.fixture"), "fixture");
            File.WriteAllText(Path.Combine(Root, "overflow.jpg"), "fixture");
        }
        finally { release.Set(); }
        using var acceleration = new DetectionWorker.RootWake();
        acceleration.MarkFault(await error.Task.WaitAsync(TimeSpan.FromSeconds(5)));
        Assert.Equal("WATCHER_OVERFLOW", acceleration.TakeFault());
        await SweepAsync(root);
        clock.Advance(Window);
        await SweepAsync(root);
        Assert.Single(await OutboxAsync());
    }

    [Fact]
    public async Task CancellationStopsNativeEnumeration()
    {
        await SelectAsync(Root);
        File.WriteAllText(Path.Combine(Root, "first.jpg"), "test");
        var selected = windows.ValidateRoot(Root);
        using var expired = new CancellationTokenSource(TimeSpan.FromMilliseconds(1));
        await Task.Delay(20);
        Assert.Throws<OperationCanceledException>(() => windows.Enumerate(Root, selected.Identity, Root, expired.Token).ToArray());
    }

    private static async Task WaitForAsync(Func<Task<bool>> ready, CancellationToken token)
    {
        while (!await ready())
            await Task.Delay(60, token);
    }

    private async Task<Guid> SelectAsync(string root)
    {
        var selected = windows.ValidateRoot(root);
        return await store.AddRootAsync(selected.Path, selected.Identity, true, WindowsObservation.Contains, Token);
    }

    private Reconciliation Scanner(TimeProvider time, TimeSpan? window = null) =>
        new(store, windows, new Dictionary<string, MediaType>(StringComparer.OrdinalIgnoreCase)
            { [".jpg"] = MediaType.Image, [".mp4"] = MediaType.Video }, time, window ?? Window);

    private async Task SweepAsync(Guid id)
    {
        var scanner = Scanner(clock);
        for (var step = 0; step < 100; step++)
        {
            var root = (await store.RootsAsync(Token)).Single(row => row.Id == id);
            if ((await scanner.StepAsync(root, Token)).Complete)
                return;
        }
        Assert.Fail("Reconciliation did not complete.");
    }

    private async Task<LocalMedia[]> ItemsAsync()
    {
        await using var db = store.Open();
        return await db.Media.AsNoTracking().ToArrayAsync(Token);
    }

    private async Task<ObservationOutbox[]> OutboxAsync()
    {
        await using var db = store.Open();
        return await db.Outbox.AsNoTracking().ToArrayAsync(Token);
    }

    private sealed class TestClock : TimeProvider
    {
        private DateTimeOffset now = DateTimeOffset.UtcNow.AddMinutes(1);
        private long stamp;
        public override long TimestampFrequency => TimeSpan.TicksPerSecond;
        public override long GetTimestamp() => stamp;
        public override DateTimeOffset GetUtcNow() => now;
        public void AdjustWallClock(TimeSpan duration) => now += duration;
        public void Advance(TimeSpan duration)
        {
            now += duration;
            stamp += duration.Ticks;
        }
    }
}
