using Memento.Core.Abstractions;

namespace Memento.Platform.Windows.Adapters;

/// <summary>
/// Fail-closed Phase 1 placeholder for Shell IFileOperation recoverable trash.
/// Real implementation belongs to Phase 6 (WIN-012) and requires identity, locator,
/// version, permission, stability, and protection revalidation immediately before execution.
/// </summary>
public sealed class FailClosedTrashAdapter : ITrashAdapter
{
    public Task<TrashResult> MoveToRecoverableTrashAsync(
        ResolvedFile file,
        Guid operationId,
        CancellationToken cancellationToken)
    {
        return Task.FromResult(new TrashResult(
            Succeeded: false,
            Receipt: null,
            FailureCode: "TRASH_ADAPTER_NOT_IMPLEMENTED_PHASE_1"));
    }
}

/// <summary>
/// Fail-closed Phase 1 placeholder for Recycle Bin restore.
/// Real implementation belongs to Phase 6 (WIN-013).
/// </summary>
public sealed class FailClosedRestoreAdapter : IRestoreAdapter
{
    public Task<RestoreResult> RestoreAsync(
        TrashReceipt receipt,
        CancellationToken cancellationToken)
    {
        return Task.FromResult(new RestoreResult(
            Succeeded: false,
            FailureCode: "RESTORE_ADAPTER_NOT_IMPLEMENTED_PHASE_1"));
    }
}
