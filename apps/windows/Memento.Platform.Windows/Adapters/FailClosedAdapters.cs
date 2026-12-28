using Memento.Core.Abstractions;

namespace Memento.Platform.Windows.Adapters;

/// <summary>
/// Windows Shell cannot recycle the original path while the validated file is pinned.
/// This adapter must stay disabled until the recycle operation can use the validated identity.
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
            FailureCode: "RECYCLE_IDENTITY_BINDING_UNAVAILABLE"));
    }
}

/// <summary>
/// Restore requires verified Recycle Bin evidence and an identity-safe destination operation.
/// </summary>
public sealed class FailClosedRestoreAdapter : IRestoreAdapter
{
    public Task<RestoreResult> RestoreAsync(
        TrashReceipt receipt,
        CancellationToken cancellationToken)
    {
        return Task.FromResult(new RestoreResult(
            Succeeded: false,
            FailureCode: "RESTORE_UNAVAILABLE"));
    }
}
