using System.Globalization;
using System.Text.Json;
using Memento.Core.Abstractions;
using Memento.Data;
using Memento.Generated;
using Memento.Platform.Windows;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Memento.Agent;

internal static class WindowsCleanupStage
{
    public const string Claimed = "CLAIMED";
    public const string StagingPreparing = "STAGING_PREPARING";
    public const string Staged = "STAGED";
    public const string ShellStarting = "SHELL_STARTING";
    public const string RecycledVerified = "RECYCLED_VERIFIED";
    public const string UnlinkPreparing = "UNLINK_PREPARING";
    public const string UnlinkCompleted = "UNLINK_COMPLETED";
    public const string RestorePreparing = "RESTORE_PREPARING";
    public const string RestoreCompleted = "RESTORE_COMPLETED";
    public const string PermanentDeletePreparing = "PERMANENT_DELETE_PREPARING";
    public const string PermanentDeleteCompleted = "PERMANENT_DELETE_COMPLETED";
    public const string StagingCleaned = "STAGING_CLEANED";
    public const string ResultUncertain = "RESULT_UNCERTAIN";
    public const string Completed = "COMPLETED";
    public const string Failed = "FAILED";

    public static bool IsTerminalResult(string stage) =>
        stage is Completed or Failed or ResultUncertain or RestoreCompleted or PermanentDeleteCompleted;

    public static bool CanTransition(string current, string next) => (current, next) switch
    {
        (Claimed, StagingPreparing or RestorePreparing or PermanentDeletePreparing or ResultUncertain or Failed) => true,
        (StagingPreparing, Staged or StagingCleaned or ResultUncertain or Failed) => true,
        (Staged, ShellStarting or StagingCleaned or ResultUncertain or Failed) => true,
        (ShellStarting, RecycledVerified or StagingCleaned or ResultUncertain or Failed) => true,
        (RecycledVerified, UnlinkPreparing or ResultUncertain or Failed) => true,
        (UnlinkPreparing, UnlinkCompleted or ResultUncertain or Failed) => true,
        (UnlinkCompleted, StagingCleaned or RestorePreparing or Completed or ResultUncertain or Failed) => true,
        (StagingCleaned, RestorePreparing or Completed or ResultUncertain or Failed) => true,
        (Completed, RestorePreparing) => true,
        (RestorePreparing, RestoreCompleted or ResultUncertain or Failed) => true,
        (RestoreCompleted, StagingCleaned or Completed or ResultUncertain) => true,
        (PermanentDeletePreparing, PermanentDeleteCompleted or ResultUncertain or Failed) => true,
        (PermanentDeleteCompleted, Completed or ResultUncertain or Failed) => true,
        _ => false
    };
}

internal sealed record WindowsCleanupCheckpointEvidence(
    string? RootPath = null,
    string? RootIdentity = null,
    bool Recursive = false,
    string? OriginalPath = null,
    string? ExpectedIdentity = null,
    long? ExpectedSize = null,
    long? ExpectedCreatedTicks = null,
    long? ExpectedModifiedTicks = null,
    string? StagingDirectory = null,
    string? StagePath = null,
    string? RecyclePath = null,
    bool RecycleVerified = false,
    string? ReceiptId = null,
    string? FailureReason = null,
    bool PostDeleteInvoked = false,
    int? DeleteHResult = null)
{
    public WindowsCleanupTarget? ToTarget()
    {
        if (RootPath is null || RootIdentity is null || OriginalPath is null ||
            ExpectedIdentity is null || ExpectedSize is null ||
            ExpectedCreatedTicks is null || ExpectedModifiedTicks is null)
            return null;
        return new WindowsCleanupTarget(
            RootPath,
            RootIdentity,
            Recursive,
            OriginalPath,
            new FileObservation(
                ExpectedIdentity,
                ExpectedSize.Value,
                new DateTimeOffset(ExpectedCreatedTicks.Value, TimeSpan.Zero),
                new DateTimeOffset(ExpectedModifiedTicks.Value, TimeSpan.Zero)));
    }
}

internal interface IWindowsCleanupRecoveryProbe
{
    bool OriginalMatches(WindowsCleanupTarget target, uint expectedLinks);
    bool IsOriginalMissing(WindowsCleanupTarget target);
    bool RecycleMatches(WindowsCleanupTarget target, string recyclePath, uint expectedLinks);
    bool IsRecycleMissing(WindowsCleanupTarget target, string recyclePath);
    bool TryCleanupOrphanedStaging(string root, string rootIdentity, Guid operationId, WindowsCleanupTarget? target);
}

internal sealed class WindowsCleanupRecoveryProbe(WindowsObservation windows) : IWindowsCleanupRecoveryProbe
{
    public bool OriginalMatches(WindowsCleanupTarget target, uint expectedLinks)
    {
        try { return windows.OriginalMatches(target, expectedLinks); }
        catch (ObservationException) { return false; }
    }

    public bool IsOriginalMissing(WindowsCleanupTarget target)
    {
        try { return windows.IsOriginalMissing(target); }
        catch (ObservationException) { return false; }
    }

    public bool RecycleMatches(WindowsCleanupTarget target, string recyclePath, uint expectedLinks)
    {
        try
        {
            WindowsObservation.CheckRecycleEvidence(target, recyclePath, expectedLinks);
            return true;
        }
        catch (ObservationException) { return false; }
    }

    public bool IsRecycleMissing(WindowsCleanupTarget target, string recyclePath)
    {
        try { return WindowsObservation.IsRecycleMissing(target, recyclePath); }
        catch (ObservationException) { return false; }
    }

    public bool TryCleanupOrphanedStaging(string root, string rootIdentity, Guid operationId, WindowsCleanupTarget? target)
    {
        try { return windows.CleanupOrphanedStagingDirectory(root, rootIdentity, operationId, target); }
        catch (ObservationException) { return false; }
    }
}

internal sealed class WindowsCleanupJournal(DetectionStore store, ILocalSecretProtection protection)
{
    public async Task<bool> BeginAsync(string scope, VerifiedWindowsCleanupCommand verified,
        DateTimeOffset startedAt, CancellationToken cancellationToken)
    {
        if (startedAt >= verified.ExpiresAt)
            throw new IOException("CLEANUP_COMMAND_EXPIRED");
        var command = verified.Command;
        var id = Guid.ParseExact(command.commandId, "D");
        var hash = verified.Hash;
        var body = JsonSerializer.Serialize(command);
        var started = Timestamp(startedAt);
        await using var db = store.Open();
        var inserted = await db.Database.ExecuteSqlInterpolatedAsync($"""
            INSERT INTO "CleanupOperations" ("Scope","Id","CommandHash","Command","StartedAt","Acknowledged","Stage")
            VALUES ({scope},{id},{hash},{body},{started},0,{WindowsCleanupStage.Claimed}) ON CONFLICT ("Scope","Id") DO NOTHING
            """, cancellationToken);
        if (inserted != 0)
            return true;
        var existing = await db.CleanupOperations.SingleAsync(row => row.Scope == scope && row.Id == id, cancellationToken);
        if (existing.CommandHash != hash || existing.Command != body)
            throw new IOException("CLEANUP_COMMAND_CONFLICT");
        return false;
    }

    public async Task AdvanceCheckpointAsync(string scope, Guid commandId, string nextStage,
        WindowsCleanupCheckpointEvidence? evidence, DateTimeOffset at, CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        var row = await db.CleanupOperations.AsNoTracking()
            .SingleAsync(entry => entry.Scope == scope && entry.Id == commandId, cancellationToken);
        var checkpointAt = Timestamp(at);
        var bound = evidence is null ? null : JsonSerializer.Serialize(new { scope, id = commandId, stage = nextStage, evidence });
        if (row.Stage == nextStage)
        {
            var existingPlain = row.CheckpointEvidence is null ? null : protection.Unprotect(row.CheckpointEvidence);
            if (existingPlain == bound)
                return;
            throw new IOException("CLEANUP_CHECKPOINT_CONFLICT");
        }
        if (!WindowsCleanupStage.CanTransition(row.Stage, nextStage))
            throw new IOException($"INVALID_CLEANUP_CHECKPOINT_TRANSITION:{row.Stage}->{nextStage}");

        var ciphertext = bound is null ? null : protection.Protect(bound);
        var changed = await db.CleanupOperations
            .Where(entry => entry.Scope == scope && entry.Id == commandId && entry.Stage == row.Stage)
            .ExecuteUpdateAsync(update => update
                .SetProperty(entry => entry.Stage, nextStage)
                .SetProperty(entry => entry.CheckpointAt, checkpointAt)
                .SetProperty(entry => entry.CheckpointEvidence, ciphertext), cancellationToken);
        if (changed == 0)
            throw new IOException("CLEANUP_CHECKPOINT_CONFLICT");
    }

    public async Task<DeviceCommandAcknowledgement?> ReadResultAsync(
        string scope, Guid commandId, CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        var row = await db.CleanupOperations.AsNoTracking()
            .SingleOrDefaultAsync(entry => entry.Scope == scope && entry.Id == commandId, cancellationToken);
        if (row?.Result is null)
            return null;
        return JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(row.Result)
            ?? throw new IOException("INVALID_LOCAL_CLEANUP_RESULT");
    }

    public async Task UpdateShellRawReceiptAsync(string scope, Guid commandId,
        WindowsCleanupCheckpointEvidence evidence, DateTimeOffset at, CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        var row = await db.CleanupOperations.AsNoTracking()
            .SingleAsync(entry => entry.Scope == scope && entry.Id == commandId, cancellationToken);
        if (row.Stage != WindowsCleanupStage.ShellStarting || row.Result is not null)
            return;
        var checkpointAt = Timestamp(at);
        var bound = JsonSerializer.Serialize(new { scope, id = commandId, stage = row.Stage, evidence });
        var ciphertext = protection.Protect(bound);
        await db.CleanupOperations
            .Where(entry => entry.Scope == scope && entry.Id == commandId &&
                entry.Stage == WindowsCleanupStage.ShellStarting && entry.Result == null)
            .ExecuteUpdateAsync(update => update
                .SetProperty(entry => entry.CheckpointAt, checkpointAt)
                .SetProperty(entry => entry.CheckpointEvidence, ciphertext), cancellationToken);
    }

    // A terminated writer can leave Windows temporarily unable to reopen SQLite's WAL.
    // Retry only the initial snapshot on a fresh handle, never reconciliation or writes.
    private async Task<T> ReadRecoverySnapshotAsync<T>(
        Func<MementoLocalDbContext, Task<T>> read, CancellationToken cancellationToken)
    {
        for (var attempt = 0; ; attempt++)
        {
            cancellationToken.ThrowIfCancellationRequested();
            await using var db = store.Open();
            try
            {
                return await read(db);
            }
            catch (SqliteException error) when (error.SqliteErrorCode == 10 && attempt < 3)
            {
                SqliteConnection.ClearPool((SqliteConnection)db.Database.GetDbConnection());
            }

            await Task.Delay(TimeSpan.FromMilliseconds(50 << attempt), cancellationToken);
        }
    }

    public async Task<(string Stage, string? CheckpointAt, WindowsCleanupCheckpointEvidence? Evidence)> ReadCheckpointAsync(
        string scope, Guid commandId, CancellationToken cancellationToken)
    {
        var row = await ReadRecoverySnapshotAsync(db => db.CleanupOperations.AsNoTracking()
            .SingleAsync(entry => entry.Scope == scope && entry.Id == commandId, cancellationToken), cancellationToken);
        return (row.Stage, row.CheckpointAt, DecryptCheckpoint(scope, row));
    }

    public async Task RecordResultAsync(string scope, DeviceCommandAcknowledgement result, string? evidence,
        CancellationToken cancellationToken)
    {
        var id = Guid.ParseExact(result.commandId, "D");
        await using var db = store.Open();
        var row = await db.CleanupOperations.AsNoTracking()
            .SingleAsync(entry => entry.Scope == scope && entry.Id == id, cancellationToken);
        var command = DecodeCommand(row);
        if (result.deviceId != command.deviceId || result.expectedVersion != command.expectedVersion ||
            result.executionStartedAt != row.StartedAt || !Guid.TryParseExact(result.resultEventId, "D", out _) ||
            (result.status == "SUCCEEDED"
                ? string.IsNullOrWhiteSpace(evidence) || !Guid.TryParseExact(result.receiptId, "D", out _) || result.failureReason is not null
                : result.status is not ("FAILED" or "CANCELLED") || result.receiptId is not null || result.restoreAvailable is not null || result.failureReason is null))
            throw new IOException("INVALID_LOCAL_CLEANUP_RESULT");

        var terminalStage = result.status == "SUCCEEDED"
            ? WindowsCleanupStage.Completed
            : result.failureReason == "RESULT_UNCERTAIN"
                ? WindowsCleanupStage.ResultUncertain
                : WindowsCleanupStage.Failed;
        var body = JsonSerializer.Serialize(result);
        var boundEvidence = evidence is null ? null : JsonSerializer.Serialize(new { scope, result, evidence });
        var ciphertext = boundEvidence is null ? null : protection.Protect(boundEvidence);
        var changed = await db.CleanupOperations.Where(entry => entry.Scope == scope && entry.Id == id && entry.Result == null)
            .ExecuteUpdateAsync(update => update
                .SetProperty(entry => entry.Result, body)
                .SetProperty(entry => entry.Evidence, ciphertext)
                .SetProperty(entry => entry.Stage, terminalStage)
                .SetProperty(entry => entry.CheckpointAt, result.clientOccurredAt), cancellationToken);
        if (changed == 0)
        {
            var prior = await db.CleanupOperations.AsNoTracking().SingleAsync(entry => entry.Scope == scope && entry.Id == id,
                cancellationToken);
            if (prior.Result != body || (prior.Evidence is null ? null : protection.Unprotect(prior.Evidence)) != boundEvidence)
                throw new IOException("CLEANUP_RESULT_CONFLICT");
        }
    }

    public Task RecoverInterruptedAsync(string scope, DateTimeOffset now, CancellationToken cancellationToken) =>
        RecoverInterruptedAsync(scope, now, probe: null, cancellationToken);

    public async Task RecoverInterruptedAsync(string scope, DateTimeOffset now,
        IWindowsCleanupRecoveryProbe? probe, CancellationToken cancellationToken)
    {
        // Only the agent that owns the process-wide instance lock may run recovery.
        // Recovery never repeats an uncertain destructive operation. It deterministically
        // reconciles only states where disk evidence proves no destructive action is needed
        // (e.g. staging interrupted before Shell, or verified recycle with original already gone).
        var interrupted = await ReadRecoverySnapshotAsync(db => db.CleanupOperations.AsNoTracking()
            .Where(row => row.Scope == scope && (row.Result == null || row.Stage == WindowsCleanupStage.RestorePreparing))
            .ToArrayAsync(cancellationToken), cancellationToken);
        foreach (var row in interrupted)
        {
            var command = DecodeCommand(row);
            var evidence = DecryptCheckpoint(scope, row);
            var target = evidence?.ToTarget();

            if (row.Stage == WindowsCleanupStage.RestorePreparing)
            {
                if (probe is not null && target is not null && evidence?.RecyclePath is not null &&
                    probe.OriginalMatches(target, 1) && probe.IsRecycleMissing(target, evidence.RecyclePath))
                {
                    if (command.type == "RESTORE" && row.Result is null &&
                        evidence.ReceiptId is not null && Guid.TryParseExact(evidence.ReceiptId, "D", out _))
                    {
                        await RecordResultAsync(scope, new DeviceCommandAcknowledgement(command.commandId, command.deviceId,
                            Guid.NewGuid().ToString("D"), "SUCCEEDED", Timestamp(now), command.expectedVersion,
                            receiptId: evidence.ReceiptId, executionStartedAt: row.StartedAt),
                            evidence.OriginalPath ?? evidence.RecyclePath, cancellationToken);
                    }
                    else
                    {
                        await AdvanceCheckpointAsync(scope, row.Id, WindowsCleanupStage.RestoreCompleted, evidence, now, cancellationToken);
                    }
                }
                else
                {
                    if (command.type == "RESTORE" && row.Result is null)
                    {
                        await SettleUncertainAsync(scope, row, command, now, cancellationToken);
                    }
                    else
                    {
                        await AdvanceCheckpointAsync(scope, row.Id, WindowsCleanupStage.ResultUncertain,
                            (evidence ?? new WindowsCleanupCheckpointEvidence()) with
                            {
                                FailureReason = "RESTORE_INTERRUPTED_UNCERTAIN"
                            }, now, cancellationToken);
                    }
                }
                continue;
            }

            if (row.Stage == WindowsCleanupStage.PermanentDeletePreparing)
            {
                // Permanent deletion must NEVER be retried automatically during startup recovery.
                await SettleUncertainAsync(scope, row, command, now, cancellationToken);
                continue;
            }

            if (row.Stage == WindowsCleanupStage.PermanentDeleteCompleted)
            {
                if (probe is not null && target is not null &&
                    evidence?.RecyclePath is not null && evidence.ReceiptId is not null &&
                    Guid.TryParseExact(evidence.ReceiptId, "D", out _) &&
                    probe.IsRecycleMissing(target, evidence.RecyclePath))
                {
                    await RecordResultAsync(scope, new DeviceCommandAcknowledgement(command.commandId, command.deviceId,
                        Guid.NewGuid().ToString("D"), "SUCCEEDED", Timestamp(now), command.expectedVersion,
                        receiptId: evidence.ReceiptId, executionStartedAt: row.StartedAt),
                        evidence.RecyclePath, cancellationToken);
                    continue;
                }
                await SettleUncertainAsync(scope, row, command, now, cancellationToken);
                continue;
            }

            if (row.Stage == WindowsCleanupStage.RestoreCompleted && command.type == "RESTORE" && row.Result is null)
            {
                if (evidence?.ReceiptId is not null && Guid.TryParseExact(evidence.ReceiptId, "D", out _))
                {
                    await RecordResultAsync(scope, new DeviceCommandAcknowledgement(command.commandId, command.deviceId,
                        Guid.NewGuid().ToString("D"), "SUCCEEDED", Timestamp(now), command.expectedVersion,
                        receiptId: evidence.ReceiptId, executionStartedAt: row.StartedAt),
                        evidence.OriginalPath ?? evidence.RecyclePath ?? "restored", cancellationToken);
                    continue;
                }
                await SettleUncertainAsync(scope, row, command, now, cancellationToken);
                continue;
            }

            if (row.Stage is WindowsCleanupStage.StagingPreparing or WindowsCleanupStage.Staged)
            {
                // Shell was never initiated. Only settle as STAGING_INTERRUPTED if the original
                // file is proven intact and any linked staging artifact can be cleaned safely.
                if (probe is not null && target is not null)
                {
                    var cleaned = probe.TryCleanupOrphanedStaging(target.Root, target.RootIdentity, row.Id, target);
                    var originalIntact = probe.OriginalMatches(target, 1);
                    if (cleaned && originalIntact)
                    {
                        await RecordResultAsync(scope, new DeviceCommandAcknowledgement(command.commandId, command.deviceId,
                            Guid.NewGuid().ToString("D"), "FAILED", Timestamp(now), command.expectedVersion,
                            executionStartedAt: row.StartedAt, failureReason: "STAGING_INTERRUPTED"),
                            evidence?.OriginalPath, cancellationToken);
                        continue;
                    }
                }
                await SettleUncertainAsync(scope, row, command, now, cancellationToken);
                continue;
            }

            if (row.Stage is WindowsCleanupStage.RecycledVerified or WindowsCleanupStage.UnlinkPreparing
                or WindowsCleanupStage.UnlinkCompleted or WindowsCleanupStage.StagingCleaned)
            {
                // Deterministic completion only when the original file is ALREADY gone and the
                // verified Recycle Bin entry exists with link count 1. If the original still exists
                // (e.g. crash before unlink completed), fail closed as RESULT_UNCERTAIN rather
                // than executing a destructive unlink automatically during startup recovery.
                if (probe is not null && target is not null &&
                    evidence is { RecycleVerified: true, RecyclePath: not null, ReceiptId: not null } &&
                    Guid.TryParseExact(evidence.ReceiptId, "D", out _) &&
                    probe.IsOriginalMissing(target) &&
                    probe.RecycleMatches(target, evidence.RecyclePath, 1))
                {
                    var cleanedStaging = probe.TryCleanupOrphanedStaging(target.Root, target.RootIdentity, row.Id, target);
                    if (!cleanedStaging)
                        DetectionLog.Instance.Fault("STAGING_CLEANUP_PENDING");
                    await RecordResultAsync(scope, new DeviceCommandAcknowledgement(command.commandId, command.deviceId,
                        Guid.NewGuid().ToString("D"), "SUCCEEDED", Timestamp(now), command.expectedVersion,
                        receiptId: evidence.ReceiptId, executionStartedAt: row.StartedAt, restoreAvailable: true),
                        evidence.RecyclePath, cancellationToken);
                    continue;
                }
                await SettleUncertainAsync(scope, row, command, now, cancellationToken);
                continue;
            }

            // CLAIMED (legacy), SHELL_STARTING, or any unrecognized stage: NEVER retry Shell.
            await SettleUncertainAsync(scope, row, command, now, cancellationToken);
        }
    }

    private Task SettleUncertainAsync(string scope, LocalCleanupOperation row, SignedDeviceCommandDto command,
        DateTimeOffset now, CancellationToken cancellationToken) =>
        RecordResultAsync(scope, new DeviceCommandAcknowledgement(command.commandId, command.deviceId,
            Guid.NewGuid().ToString("D"), "FAILED", Timestamp(now), command.expectedVersion,
            executionStartedAt: row.StartedAt, failureReason: "RESULT_UNCERTAIN"), null, cancellationToken);

    private WindowsCleanupCheckpointEvidence? DecryptCheckpoint(string scope, LocalCleanupOperation row)
    {
        if (row.CheckpointEvidence is null)
            return null;
        var json = protection.Unprotect(row.CheckpointEvidence);
        using var document = JsonDocument.Parse(json);
        var root = document.RootElement;
        if (root.GetProperty("scope").GetString() != scope ||
            root.GetProperty("id").GetGuid() != row.Id)
            throw new IOException("CLEANUP_CHECKPOINT_BINDING_MISMATCH");
        return root.GetProperty("evidence").Deserialize<WindowsCleanupCheckpointEvidence>();
    }

    public async Task SendPendingAsync(string scope,
        Func<DeviceCommandAcknowledgement, CancellationToken, Task<DeviceCommandAcknowledgement>> send,
        CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        var pending = await db.CleanupOperations.AsNoTracking()
            .Where(row => row.Scope == scope && !row.Acknowledged && row.Result != null)
            .OrderBy(row => row.StartedAt).ThenBy(row => row.Id).Take(10).ToArrayAsync(cancellationToken);
        foreach (var row in pending)
        {
            var result = JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(row.Result!)
                ?? throw new IOException("INVALID_LOCAL_CLEANUP_RESULT");
            var acknowledged = await send(result, cancellationToken);
            if (acknowledged != result)
                throw new IOException("INVALID_CLEANUP_ACKNOWLEDGEMENT");
            await db.CleanupOperations.Where(entry => entry.Scope == scope && entry.Id == row.Id && entry.Result == row.Result)
                .ExecuteUpdateAsync(update => update.SetProperty(entry => entry.Acknowledged, true), cancellationToken);
        }
    }

    internal async Task<WindowsCleanupCheckpointEvidence?> ReadSucceededTrashEvidenceAsync(
        string scope, Guid sourceOperationId, string itemId, string deviceId, CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        var row = await db.CleanupOperations.AsNoTracking()
            .SingleOrDefaultAsync(entry => entry.Scope == scope && entry.Id == sourceOperationId, cancellationToken);
        if (row is null || row.Result is null)
            return null;
        var command = DecodeCommand(row);
        if (command.type != "TRASH" || command.itemId != itemId || command.deviceId != deviceId)
            return null;
        var result = JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(row.Result);
        if (result is not { status: "SUCCEEDED" })
            return null;
        return DecryptCheckpoint(scope, row);
    }

    internal static string Timestamp(DateTimeOffset instant) =>
        instant.ToUniversalTime().ToString("yyyy-MM-dd'T'HH:mm:ss.fff'Z'", CultureInfo.InvariantCulture);

    private static SignedDeviceCommandDto DecodeCommand(LocalCleanupOperation row) =>
        JsonSerializer.Deserialize<SignedDeviceCommandDto>(row.Command) ?? throw new IOException("INVALID_LOCAL_CLEANUP_COMMAND");
}
