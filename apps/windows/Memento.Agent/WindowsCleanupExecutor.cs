using Memento.Core.Abstractions;
using Memento.Generated;
using Memento.Platform.Windows;

namespace Memento.Agent;

/// <summary>
/// Coordinates verified, checkpointed Windows cleanup, restore, and separately authorized
/// permanent-deletion execution. This class is NOT wired into default/production agent
/// startup and must only be activated under an explicitly authorized host configuration.
/// </summary>
internal sealed class WindowsCleanupExecutor(
    WindowsCleanupJournal journal,
    WindowsObservation windows,
    TimeProvider? clock = null)
{
    private readonly TimeProvider time = clock ?? TimeProvider.System;
    private static readonly TimeSpan PermanentDeleteRecentAuthMaxAge = TimeSpan.FromMinutes(15);

    public async Task<DeviceCommandAcknowledgement> ExecuteTrashAsync(
        string scope,
        VerifiedWindowsCleanupCommand verified,
        WindowsCleanupTarget target,
        Action<string>? onCheckpoint = null,
        CancellationToken cancellationToken = default)
    {
        if (verified.Command.type != "TRASH")
            throw new IOException("INVALID_CLEANUP_COMMAND_TYPE");

        var command = verified.Command;
        var commandId = Guid.ParseExact(command.commandId, "D");
        var startedAt = time.GetUtcNow();
        var claimed = await journal.BeginAsync(scope, verified, startedAt, cancellationToken);
        if (!claimed)
            return await ReadExistingResultOrThrowAsync(scope, commandId, cancellationToken);

        var receiptId = Guid.NewGuid().ToString("D");
        var evidence = BuildBaseEvidence(target, commandId, receiptId);
        var shellEntered = false;
        WindowsObservation.CleanupStageSession? session = null;

        try
        {
            await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.StagingPreparing,
                evidence, time.GetUtcNow(), cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.StagingPreparing);

            session = windows.StageCleanupLink(target, commandId, cancellationToken);
            evidence = evidence with
            {
                StagingDirectory = session.DirectoryPath,
                StagePath = session.StagePath
            };
            await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.Staged,
                evidence, time.GetUtcNow(), cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.Staged);

            if (time.GetUtcNow() >= verified.ExpiresAt)
            {
                session.Cleanup(target);
                return await FailAsync(scope, command, startedAt, "PLATFORM_CANCELLED", evidence.OriginalPath, cancellationToken);
            }

            shellEntered = true;
            await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.ShellStarting,
                evidence, time.GetUtcNow(), cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.ShellStarting);

            string? rawRecyclePath = null;
            string recycledPath;
            try
            {
                recycledPath = await WindowsShellRecycle.RecycleAsync(
                    session.StagePath,
                    () => windows.CheckStagedLink(target, commandId),
                    raw =>
                    {
                        rawRecyclePath = raw;
                        evidence = evidence with { RecyclePath = raw, PostDeleteInvoked = true };
                        // Durably record raw $R receipt path immediately inside PostDeleteItem
                        // before receipt validation so recovery preserves evidence on sudden crash.
                        journal.UpdateShellRawReceiptAsync(scope, commandId, evidence, time.GetUtcNow(), CancellationToken.None)
                            .GetAwaiter().GetResult();
                        onCheckpoint?.Invoke("RAW_RECEIPT_CAPTURED");
                    },
                    verifiedPath =>
                    {
                        WindowsObservation.CheckRecycleEvidence(target, verifiedPath, 2);
                        evidence = evidence with { RecyclePath = verifiedPath, RecycleVerified = true, PostDeleteInvoked = true };
                    },
                    cancellationToken);
            }
            catch (OperationCanceledException) when (cancellationToken.IsCancellationRequested)
            {
                return await HandleShellAbortOrUncertainAsync(scope, command, commandId, target, session, startedAt,
                    evidence, rawRecyclePath, postDeleteInvoked: rawRecyclePath is not null, deleteHResult: null,
                    "PLATFORM_CANCELLED", cancellationToken);
            }
            catch (ShellRecycleException exception)
            {
                evidence = evidence with
                {
                    RecyclePath = exception.RawReceiptPath ?? rawRecyclePath ?? evidence.RecyclePath,
                    PostDeleteInvoked = exception.PostDeleteInvoked,
                    DeleteHResult = exception.DeleteHResult
                };
                return await HandleShellAbortOrUncertainAsync(scope, command, commandId, target, session, startedAt,
                    evidence, exception.RawReceiptPath ?? rawRecyclePath, exception.PostDeleteInvoked,
                    exception.DeleteHResult, MapShellFailure(exception), cancellationToken);
            }

            evidence = evidence with { RecyclePath = recycledPath, RecycleVerified = true, PostDeleteInvoked = true, DeleteHResult = 0 };
            await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.RecycledVerified,
                evidence, time.GetUtcNow(), cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.RecycledVerified);

            session.ReleaseStagedFileHandle();

            await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.UnlinkPreparing,
                evidence, time.GetUtcNow(), cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.UnlinkPreparing);

            windows.UnlinkOriginalWithRecycleEvidence(target, recycledPath);
            await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.UnlinkCompleted,
                evidence, time.GetUtcNow(), cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.UnlinkCompleted);

            var stageRemoved = session.TryDeleteEmptyDirectory();
            if (!stageRemoved)
                DetectionLog.Instance.Fault("STAGING_CLEANUP_PENDING");
            onCheckpoint?.Invoke("STAGING_CLEANUP_AFTER_DELETE");

            await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.StagingCleaned,
                evidence, time.GetUtcNow(), cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.StagingCleaned);

            var result = new DeviceCommandAcknowledgement(
                command.commandId,
                command.deviceId,
                Guid.NewGuid().ToString("D"),
                "SUCCEEDED",
                WindowsCleanupJournal.Timestamp(time.GetUtcNow()),
                command.expectedVersion,
                receiptId: receiptId,
                executionStartedAt: WindowsCleanupJournal.Timestamp(startedAt),
                restoreAvailable: true);
            await journal.RecordResultAsync(scope, result, recycledPath, cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.Completed);
            return result;
        }
        catch (OperationCanceledException) when (!shellEntered && cancellationToken.IsCancellationRequested)
        {
            TryCleanupSessionSafely(session, target);
            return await FailAsync(scope, command, startedAt, "PLATFORM_CANCELLED", evidence.OriginalPath, cancellationToken);
        }
        catch (ObservationException exception) when (!shellEntered)
        {
            TryCleanupSessionSafely(session, target);
            return await FailAsync(scope, command, startedAt, MapFailureReason(exception.Failure), evidence.OriginalPath, cancellationToken);
        }
        catch (CleanupUnlinkPostCheckException)
        {
            return await FailAsync(scope, command, startedAt, "RESULT_UNCERTAIN", evidence.RecyclePath, cancellationToken);
        }
        catch (ObservationException) when (shellEntered)
        {
            return await FailAsync(scope, command, startedAt, "RESULT_UNCERTAIN", evidence.RecyclePath, cancellationToken);
        }
        catch (Exception) when (!shellEntered)
        {
            TryCleanupSessionSafely(session, target);
            return await FailAsync(scope, command, startedAt, "PLATFORM_ERROR", evidence.OriginalPath, cancellationToken);
        }
        catch (Exception) when (shellEntered)
        {
            return await FailAsync(scope, command, startedAt, "RESULT_UNCERTAIN", evidence.RecyclePath, cancellationToken);
        }
        finally
        {
            session?.Dispose();
        }
    }

    public async Task<DeviceCommandAcknowledgement> ExecuteRestoreAsync(
        string scope,
        VerifiedWindowsCleanupCommand verified,
        Action<string>? onCheckpoint = null,
        CancellationToken cancellationToken = default)
    {
        if (verified.Command.type != "RESTORE" || verified.Command.sourceOperationId is null)
            throw new IOException("INVALID_RESTORE_COMMAND_TYPE");

        var command = verified.Command;
        var commandId = Guid.ParseExact(command.commandId, "D");
        var sourceOperationId = Guid.ParseExact(command.sourceOperationId, "D");
        var startedAt = time.GetUtcNow();
        var claimed = await journal.BeginAsync(scope, verified, startedAt, cancellationToken);
        if (!claimed)
            return await ReadExistingResultOrThrowAsync(scope, commandId, cancellationToken);

        var trashEvidence = await journal.ReadSucceededTrashEvidenceAsync(
            scope, sourceOperationId, command.itemId, command.deviceId, cancellationToken);
        var target = trashEvidence?.ToTarget();
        if (trashEvidence?.RecyclePath is null || target is null)
            return await FailAsync(scope, command, startedAt, "MISSING", null, cancellationToken);

        var receiptId = Guid.NewGuid().ToString("D");
        var evidence = trashEvidence with { ReceiptId = receiptId };
        var restoreStarted = false;

        try
        {
            // Verify $R exists with exact expected identity and Links == 1 before recording RESTORE_PREPARING.
            WindowsObservation.CheckRecycleEvidence(target, trashEvidence.RecyclePath, 1);

            await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.RestorePreparing,
                evidence, time.GetUtcNow(), cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.RestorePreparing);

            restoreStarted = true;
            windows.RestoreRecycleEvidence(target, trashEvidence.RecyclePath);

            await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.RestoreCompleted,
                evidence, time.GetUtcNow(), cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.RestoreCompleted);

            var result = new DeviceCommandAcknowledgement(
                command.commandId,
                command.deviceId,
                Guid.NewGuid().ToString("D"),
                "SUCCEEDED",
                WindowsCleanupJournal.Timestamp(time.GetUtcNow()),
                command.expectedVersion,
                receiptId: receiptId,
                executionStartedAt: WindowsCleanupJournal.Timestamp(startedAt));
            await journal.RecordResultAsync(scope, result, target.OriginalPath, cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.Completed);
            return result;
        }
        catch (ObservationException exception)
        {
            // RestoreRecycleEvidence uses FileRenameInformationEx with ReplaceIfExists = FALSE,
            // so DestinationOccupied / Missing / IdentityChanged / PermissionDenied / Locked
            // leave the $R file untouched and are deterministic failures.
            var reason = restoreStarted && exception.Failure is ObservationFailure.Unavailable or ObservationFailure.TimedOut
                ? "RESULT_UNCERTAIN"
                : MapFailureReason(exception.Failure);
            return await FailAsync(scope, command, startedAt, reason, trashEvidence.RecyclePath, cancellationToken);
        }
        catch (Exception)
        {
            return await FailAsync(scope, command, startedAt,
                restoreStarted ? "RESULT_UNCERTAIN" : "PLATFORM_ERROR", trashEvidence.RecyclePath, cancellationToken);
        }
    }

    public async Task<DeviceCommandAcknowledgement> ExecutePermanentDeleteAsync(
        string scope,
        VerifiedWindowsCleanupCommand verified,
        Action<string>? onCheckpoint = null,
        CancellationToken cancellationToken = default)
    {
        if (verified.Command.type != "PERMANENT_DELETE" ||
            verified.Command.sourceOperationId is null ||
            verified.RecentAuthAt is null)
            throw new IOException("INVALID_PERMANENT_DELETE_COMMAND");

        var command = verified.Command;
        var commandId = Guid.ParseExact(command.commandId, "D");
        var sourceOperationId = Guid.ParseExact(command.sourceOperationId, "D");
        var startedAt = time.GetUtcNow();
        var claimed = await journal.BeginAsync(scope, verified, startedAt, cancellationToken);
        if (!claimed)
            return await ReadExistingResultOrThrowAsync(scope, commandId, cancellationToken);

        // Enforce recent authentication bound into the signed command envelope.
        var recentAge = startedAt - verified.RecentAuthAt.Value;
        if (recentAge < TimeSpan.FromMinutes(-5) || recentAge > PermanentDeleteRecentAuthMaxAge)
            return await FailAsync(scope, command, startedAt, "PLATFORM_CANCELLED", null, cancellationToken);

        var trashEvidence = await journal.ReadSucceededTrashEvidenceAsync(
            scope, sourceOperationId, command.itemId, command.deviceId, cancellationToken);
        var target = trashEvidence?.ToTarget();
        if (trashEvidence?.RecyclePath is null || target is null)
            return await FailAsync(scope, command, startedAt, "MISSING", null, cancellationToken);

        var receiptId = Guid.NewGuid().ToString("D");
        var evidence = trashEvidence with { ReceiptId = receiptId };
        var deleteStarted = false;

        try
        {
            // Verify the target is the exact verified $R entry from the prior recoverable trash.
            WindowsObservation.CheckRecycleEvidence(target, trashEvidence.RecyclePath, 1);

            await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.PermanentDeletePreparing,
                evidence, time.GetUtcNow(), cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.PermanentDeletePreparing);

            deleteStarted = true;
            WindowsObservation.PermanentDeleteRecycleEvidence(target, trashEvidence.RecyclePath);

            await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.PermanentDeleteCompleted,
                evidence, time.GetUtcNow(), cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.PermanentDeleteCompleted);

            var result = new DeviceCommandAcknowledgement(
                command.commandId,
                command.deviceId,
                Guid.NewGuid().ToString("D"),
                "SUCCEEDED",
                WindowsCleanupJournal.Timestamp(time.GetUtcNow()),
                command.expectedVersion,
                receiptId: receiptId,
                executionStartedAt: WindowsCleanupJournal.Timestamp(startedAt));
            await journal.RecordResultAsync(scope, result, trashEvidence.RecyclePath, cancellationToken);
            onCheckpoint?.Invoke(WindowsCleanupStage.Completed);
            return result;
        }
        catch (ObservationException exception)
        {
            var reason = deleteStarted && exception.Failure is ObservationFailure.Unavailable or ObservationFailure.TimedOut
                ? "RESULT_UNCERTAIN"
                : MapFailureReason(exception.Failure);
            return await FailAsync(scope, command, startedAt, reason, trashEvidence.RecyclePath, cancellationToken);
        }
        catch (Exception)
        {
            return await FailAsync(scope, command, startedAt,
                deleteStarted ? "RESULT_UNCERTAIN" : "PLATFORM_ERROR", trashEvidence.RecyclePath, cancellationToken);
        }
    }

    private async Task<DeviceCommandAcknowledgement> HandleShellAbortOrUncertainAsync(
        string scope,
        SignedDeviceCommandDto command,
        Guid commandId,
        WindowsCleanupTarget target,
        WindowsObservation.CleanupStageSession session,
        DateTimeOffset startedAt,
        WindowsCleanupCheckpointEvidence evidence,
        string? rawRecyclePath,
        bool postDeleteInvoked,
        int? deleteHResult,
        string failureReason,
        CancellationToken cancellationToken)
    {
        // If PostDeleteItem was never invoked AND the staged link still exists intact with links==2,
        // Shell did not move the file, so we can safely clean staging and return a deterministic failure.
        if (!postDeleteInvoked && rawRecyclePath is null && deleteHResult is null or unchecked((int)0x80004004))
        {
            var cleaned = TryCleanupSessionSafely(session, target);
            var originalIntact = SafeOriginalMatches(target, 1);
            if (cleaned && originalIntact)
            {
                await journal.AdvanceCheckpointAsync(scope, commandId, WindowsCleanupStage.StagingCleaned,
                    evidence with { FailureReason = failureReason }, time.GetUtcNow(), cancellationToken);
                return await FailAsync(scope, command, startedAt, failureReason, evidence.OriginalPath, cancellationToken);
            }
        }

        // Otherwise Shell may have moved the staged hard link or produced a Recycle Bin item.
        // Never retry Shell and never fall back to permanent deletion.
        return await FailAsync(scope, command, startedAt, "RESULT_UNCERTAIN",
            rawRecyclePath ?? evidence.RecyclePath, cancellationToken);
    }

    private async Task<DeviceCommandAcknowledgement> FailAsync(
        string scope,
        SignedDeviceCommandDto command,
        DateTimeOffset startedAt,
        string failureReason,
        string? evidence,
        CancellationToken cancellationToken)
    {
        var result = new DeviceCommandAcknowledgement(
            command.commandId,
            command.deviceId,
            Guid.NewGuid().ToString("D"),
            "FAILED",
            WindowsCleanupJournal.Timestamp(time.GetUtcNow()),
            command.expectedVersion,
            executionStartedAt: WindowsCleanupJournal.Timestamp(startedAt),
            failureReason: failureReason);
        await journal.RecordResultAsync(scope, result, evidence, cancellationToken);
        return result;
    }

    private async Task<DeviceCommandAcknowledgement> ReadExistingResultOrThrowAsync(
        string scope, Guid commandId, CancellationToken cancellationToken)
    {
        var result = await journal.ReadResultAsync(scope, commandId, cancellationToken);
        return result ?? throw new IOException("CLEANUP_OPERATION_IN_PROGRESS");
    }

    private bool SafeOriginalMatches(WindowsCleanupTarget target, uint expectedLinks)
    {
        try { return windows.OriginalMatches(target, expectedLinks); }
        catch (ObservationException) { return false; }
    }

    private static bool TryCleanupSessionSafely(WindowsObservation.CleanupStageSession? session, WindowsCleanupTarget target)
    {
        if (session is null)
            return true;
        try { return session.Cleanup(target); }
        catch (Exception) { return false; }
    }

    private static WindowsCleanupCheckpointEvidence BuildBaseEvidence(
        WindowsCleanupTarget target, Guid commandId, string receiptId) =>
        new(
            RootPath: target.Root,
            RootIdentity: target.RootIdentity,
            Recursive: target.Recursive,
            OriginalPath: target.OriginalPath,
            ExpectedIdentity: target.Expected.Identity,
            ExpectedSize: target.Expected.Size,
            ExpectedCreatedTicks: target.Expected.CreatedAt.UtcTicks,
            ExpectedModifiedTicks: target.Expected.ModifiedAt.UtcTicks,
            StagingDirectory: WindowsObservation.CleanupStageDirectory(target.Root, commandId),
            StagePath: WindowsObservation.CleanupStagePath(target.Root, commandId),
            ReceiptId: receiptId);

    internal static string MapFailureReason(ObservationFailure failure) => failure switch
    {
        ObservationFailure.Missing => "MISSING",
        ObservationFailure.PermissionDenied => "PERMISSION_DENIED",
        ObservationFailure.Locked => "LOCKED",
        ObservationFailure.IdentityChanged => "IDENTITY_CHANGED",
        ObservationFailure.UnsafePath => "PROTECTED",
        ObservationFailure.Unstable => "UNSTABLE",
        ObservationFailure.DestinationOccupied => "DESTINATION_OCCUPIED",
        ObservationFailure.Unsupported => "UNSUPPORTED",
        _ => "PLATFORM_ERROR"
    };

    private static string MapShellFailure(ShellRecycleException exception)
    {
        if (exception.InnerException is ObservationException observation)
            return MapFailureReason(observation.Failure);
        if (exception.InnerException is OperationCanceledException || exception.Aborted)
            return "PLATFORM_CANCELLED";
        return "UNSUPPORTED";
    }
}
