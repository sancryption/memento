using System.Diagnostics;
using System.Text.Json;
using Memento.Agent;
using Memento.Core.Abstractions;
using Memento.Data;
using Memento.Generated;
using Memento.Platform.Windows;
using Microsoft.EntityFrameworkCore;
using Xunit;

namespace Memento.Tests;

/// <summary>
/// Real OS process-termination (TerminateProcess via Process.Kill) crash recovery tests.
/// Each test spawns an isolated Memento.CrashProbe child process operating strictly on
/// disposable synthetic fixtures under AppContext.BaseDirectory.
/// </summary>
public sealed class WindowsCrashRecoveryTests
{
    private const string Scope = "crash-probe-scope";
    private const string DeviceId = "11111111-1111-4111-8111-111111111111";
    private const string ItemId = "22222222-2222-4222-8222-222222222222";

    [Theory]
    [InlineData(WindowsCleanupStage.StagingPreparing, "FAILED", "STAGING_INTERRUPTED", true)]
    [InlineData(WindowsCleanupStage.Staged, "FAILED", "STAGING_INTERRUPTED", true)]
    [InlineData(WindowsCleanupStage.ShellStarting, "FAILED", "RESULT_UNCERTAIN", true)]
    [InlineData("RAW_RECEIPT_CAPTURED", "FAILED", "RESULT_UNCERTAIN", true)]
    [InlineData(WindowsCleanupStage.RecycledVerified, "FAILED", "RESULT_UNCERTAIN", true)]
    [InlineData(WindowsCleanupStage.UnlinkPreparing, "FAILED", "RESULT_UNCERTAIN", true)]
    [InlineData(WindowsCleanupStage.UnlinkCompleted, "SUCCEEDED", null, false)]
    [InlineData(WindowsCleanupStage.StagingCleaned, "SUCCEEDED", null, false)]
    public async Task RealProcessKillAtTrashBoundaryRecoversSafelyAndIdempotently(
        string boundary, string expectedStatus, string? expectedFailureReason, bool expectOriginalIntact)
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"crash-trash-{boundary}-{Guid.NewGuid():N}"));
        var root = Directory.CreateDirectory(Path.Combine(fixture.FullName, "root")).FullName;
        var dbPath = Path.Combine(fixture.FullName, "journal.sqlite");
        var original = Path.Combine(root, "synthetic.jpg");
        var windows = new WindowsObservation();
        var protection = new WindowsLocalProtection();
        var commandId = Guid.NewGuid().ToString("D");
        File.WriteAllText(original, $"crash-fixture-{boundary}");
        var selected = windows.ValidateRoot(root);
        var expected = windows.Probe(root, selected.Identity, original);
        var target = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
        string? capturedRecyclePath = null;
        try
        {
            var (exitCode, output) = await RunProbeAsync("trash", dbPath, root, original, Scope, commandId, boundary);
            Assert.NotEqual(0, exitCode);
            Assert.Contains($"CRASHING_AT:{boundary}", output, StringComparison.Ordinal);

            var store = new DetectionStore(dbPath, protection);
            var journal = new WindowsCleanupJournal(store, protection);
            var probe = new WindowsCleanupRecoveryProbe(windows);

            // Capture any synthetic $R path recorded before crash so finally can clean up strictly by identity.
            var preRecovery = await journal.ReadCheckpointAsync(Scope, Guid.ParseExact(commandId, "D"), default);
            capturedRecyclePath = preRecovery.Evidence?.RecyclePath;

            var now = DateTimeOffset.UtcNow;
            await journal.RecoverInterruptedAsync(Scope, now, probe, default);
            // Verify idempotency across repeated restarts!
            await journal.RecoverInterruptedAsync(Scope, now.AddSeconds(5), probe, default);
            await journal.RecoverInterruptedAsync(Scope, now.AddSeconds(10), probe, default);

            var result = await journal.ReadResultAsync(Scope, Guid.ParseExact(commandId, "D"), default);
            Assert.NotNull(result);
            Assert.Equal(expectedStatus, result.status);
            Assert.Equal(expectedFailureReason, result.failureReason);

            if (expectOriginalIntact)
            {
                Assert.True(File.Exists(original));
                Assert.Equal($"crash-fixture-{boundary}", File.ReadAllText(original));
            }
            else
            {
                Assert.False(File.Exists(original));
                Assert.True(result.restoreAvailable);
                Assert.NotNull(capturedRecyclePath);
                WindowsObservation.CheckRecycleEvidence(target, capturedRecyclePath, 1);
                Assert.False(Directory.Exists(WindowsObservation.CleanupStageDirectory(root, Guid.ParseExact(commandId, "D"))));
            }

            // Never leave an orphaned staging dir behind when original is intact.
            if (boundary is WindowsCleanupStage.StagingPreparing or WindowsCleanupStage.Staged)
            {
                Assert.False(Directory.Exists(WindowsObservation.CleanupStageDirectory(root, Guid.ParseExact(commandId, "D"))));
                Assert.True(windows.OriginalMatches(target, 1));
            }
        }
        finally
        {
            CleanupSyntheticState(windows, target, commandId, capturedRecyclePath, fixture);
        }
    }

    [Theory]
    [InlineData(WindowsCleanupStage.RestorePreparing, "FAILED", "RESULT_UNCERTAIN", false)]
    [InlineData(WindowsCleanupStage.RestoreCompleted, "SUCCEEDED", null, true)]
    public async Task RealProcessKillAtRestoreBoundaryRecoversSafely(
        string boundary, string expectedStatus, string? expectedFailureReason, bool expectRestored)
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"crash-restore-{boundary}-{Guid.NewGuid():N}"));
        var root = Directory.CreateDirectory(Path.Combine(fixture.FullName, "root")).FullName;
        var dbPath = Path.Combine(fixture.FullName, "journal.sqlite");
        var original = Path.Combine(root, "restore-target.jpg");
        var windows = new WindowsObservation();
        var protection = new WindowsLocalProtection();
        var trashId = Guid.NewGuid().ToString("D");
        var restoreId = Guid.NewGuid().ToString("D");
        File.WriteAllText(original, "restore-crash-fixture");
        var selected = windows.ValidateRoot(root);
        var expected = windows.Probe(root, selected.Identity, original);
        var target = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
        string? recyclePath = null;
        try
        {
            var (trashExit, trashOutput) = await RunProbeAsync("trash", dbPath, root, original, Scope, trashId, "");
            Assert.Equal(0, trashExit);
            Assert.Contains("DONE:SUCCEEDED:", trashOutput, StringComparison.Ordinal);

            var store = new DetectionStore(dbPath, protection);
            var journal = new WindowsCleanupJournal(store, protection);
            recyclePath = (await journal.ReadSucceededTrashEvidenceAsync(Scope, Guid.ParseExact(trashId, "D"), ItemId, DeviceId, default))?.RecyclePath;
            Assert.NotNull(recyclePath);

            var (restoreExit, restoreOutput) = await RunProbeAsync("restore", dbPath, root, original, Scope, restoreId, boundary, trashId);
            Assert.NotEqual(0, restoreExit);
            Assert.Contains($"CRASHING_AT:{boundary}", restoreOutput, StringComparison.Ordinal);

            var probe = new WindowsCleanupRecoveryProbe(windows);
            await journal.RecoverInterruptedAsync(Scope, DateTimeOffset.UtcNow, probe, default);
            await journal.RecoverInterruptedAsync(Scope, DateTimeOffset.UtcNow.AddSeconds(5), probe, default);

            var result = await journal.ReadResultAsync(Scope, Guid.ParseExact(restoreId, "D"), default);
            Assert.NotNull(result);
            Assert.Equal(expectedStatus, result.status);
            Assert.Equal(expectedFailureReason, result.failureReason);

            if (expectRestored)
            {
                Assert.True(File.Exists(original));
                Assert.Equal(expected, windows.Probe(root, selected.Identity, original));
                recyclePath = null;
            }
            else
            {
                Assert.False(File.Exists(original));
                WindowsObservation.CheckRecycleEvidence(target, recyclePath, 1);
            }
        }
        finally
        {
            CleanupSyntheticState(windows, target, trashId, recyclePath, fixture);
        }
    }

    [Theory]
    [InlineData(WindowsCleanupStage.PermanentDeletePreparing, "FAILED", "RESULT_UNCERTAIN", true)]
    [InlineData(WindowsCleanupStage.PermanentDeleteCompleted, "SUCCEEDED", null, false)]
    public async Task RealProcessKillAtPermanentDeleteBoundaryRecoversSafely(
        string boundary, string expectedStatus, string? expectedFailureReason, bool expectRecycleStillExists)
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"crash-permdel-{boundary}-{Guid.NewGuid():N}"));
        var root = Directory.CreateDirectory(Path.Combine(fixture.FullName, "root")).FullName;
        var dbPath = Path.Combine(fixture.FullName, "journal.sqlite");
        var original = Path.Combine(root, "permdel-target.jpg");
        var windows = new WindowsObservation();
        var protection = new WindowsLocalProtection();
        var trashId = Guid.NewGuid().ToString("D");
        var permDeleteId = Guid.NewGuid().ToString("D");
        File.WriteAllText(original, "permdel-crash-fixture");
        var selected = windows.ValidateRoot(root);
        var expected = windows.Probe(root, selected.Identity, original);
        var target = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
        string? recyclePath = null;
        try
        {
            var (trashExit, trashOutput) = await RunProbeAsync("trash", dbPath, root, original, Scope, trashId, "");
            Assert.Equal(0, trashExit);
            Assert.Contains("DONE:SUCCEEDED:", trashOutput, StringComparison.Ordinal);

            var store = new DetectionStore(dbPath, protection);
            var journal = new WindowsCleanupJournal(store, protection);
            recyclePath = (await journal.ReadSucceededTrashEvidenceAsync(Scope, Guid.ParseExact(trashId, "D"), ItemId, DeviceId, default))?.RecyclePath;
            Assert.NotNull(recyclePath);

            var (delExit, delOutput) = await RunProbeAsync("permdelete", dbPath, root, original, Scope, permDeleteId, boundary, trashId);
            Assert.NotEqual(0, delExit);
            Assert.Contains($"CRASHING_AT:{boundary}", delOutput, StringComparison.Ordinal);

            var probe = new WindowsCleanupRecoveryProbe(windows);
            await journal.RecoverInterruptedAsync(Scope, DateTimeOffset.UtcNow, probe, default);
            await journal.RecoverInterruptedAsync(Scope, DateTimeOffset.UtcNow.AddSeconds(5), probe, default);

            var result = await journal.ReadResultAsync(Scope, Guid.ParseExact(permDeleteId, "D"), default);
            Assert.NotNull(result);
            Assert.Equal(expectedStatus, result.status);
            Assert.Equal(expectedFailureReason, result.failureReason);

            if (expectRecycleStillExists)
            {
                WindowsObservation.CheckRecycleEvidence(target, recyclePath, 1);
            }
            else
            {
                Assert.True(WindowsObservation.IsRecycleMissing(target, recyclePath));
                recyclePath = null;
            }
        }
        finally
        {
            CleanupSyntheticState(windows, target, trashId, recyclePath, fixture);
        }
    }

    private static async Task<(int ExitCode, string Output)> RunProbeAsync(
        string mode, string dbPath, string root, string originalPath, string scope,
        string commandId, string boundary, string sourceOpId = "")
    {
        var probeExe = Path.Combine(AppContext.BaseDirectory, "Memento.CrashProbe.exe");
        Assert.True(File.Exists(probeExe), $"CrashProbe executable missing: {probeExe}");
        var start = new ProcessStartInfo(probeExe)
        {
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            CreateNoWindow = true
        };
        start.ArgumentList.Add(mode);
        start.ArgumentList.Add(dbPath);
        start.ArgumentList.Add(root);
        start.ArgumentList.Add(originalPath);
        start.ArgumentList.Add(scope);
        start.ArgumentList.Add(commandId);
        start.ArgumentList.Add(boundary);
        start.ArgumentList.Add(sourceOpId);

        using var process = Process.Start(start)!;
        var stdout = await process.StandardOutput.ReadToEndAsync();
        var stderr = await process.StandardError.ReadToEndAsync();
        await process.WaitForExitAsync().WaitAsync(TimeSpan.FromSeconds(30));
        return (process.ExitCode, stdout + "\n" + stderr);
    }

    private static void CleanupSyntheticState(
        WindowsObservation windows, WindowsCleanupTarget target, string trashCommandId,
        string? recyclePath, DirectoryInfo fixture)
    {
        try
        {
            Microsoft.Data.Sqlite.SqliteConnection.ClearAllPools();
            // First clean up any leftover linked staging directory safely (only if Links == 2).
            if (Guid.TryParseExact(trashCommandId, "D", out var cmdGuid))
                try { windows.CleanupOrphanedStagingDirectory(target.Root, target.RootIdentity, cmdGuid, target); } catch { }

            if (recyclePath is not null && File.Exists(recyclePath))
            {
                try
                {
                    if (File.Exists(target.OriginalPath))
                    {
                        // Still linked at original: unlink original with exact identity match, then delete $R.
                        try { windows.UnlinkOriginalWithRecycleEvidence(target, recyclePath); } catch { }
                    }
                    WindowsObservation.PermanentDeleteRecycleEvidence(target, recyclePath);
                }
                catch { }
            }
        }
        finally
        {
            try
            {
                if (fixture.Exists)
                    fixture.Delete(recursive: true);
            }
            catch { }
        }
    }
}
