namespace Memento.Core.Abstractions;

/// <summary>
/// Exact C# Windows platform capability and repository interfaces from Section 16.
/// </summary>
public interface IMediaWatcher
{
    IAsyncEnumerable<RawFileEvent> ReadAsync(CancellationToken cancellationToken);
    Task ReconcileAsync(WatchRoot root, CancellationToken cancellationToken);
}

public interface IStabilityChecker
{
    Task<StableCheck> CheckAsync(PlatformLocator locator, CancellationToken cancellationToken);
}

public interface IFileIdentityResolver
{
    Task<FileIdentity> ResolveAsync(PlatformLocator locator, CancellationToken cancellationToken);
    bool Matches(FileIdentity expected, FileIdentity current);
}

public interface ITrashAdapter
{
    Task<TrashResult> MoveToRecoverableTrashAsync(
        ResolvedFile file,
        Guid operationId,
        CancellationToken cancellationToken);
}

public interface IRestoreAdapter
{
    Task<RestoreResult> RestoreAsync(TrashReceipt receipt, CancellationToken cancellationToken);
}

public interface ISyncService
{
    Task<PushResult> PushAsync(
        IReadOnlyList<OutboxEvent> events,
        CancellationToken cancellationToken);

    Task<PullResult> PullAsync(long cursor, CancellationToken cancellationToken);
}

public sealed record WatchRoot(Guid Id, string Label, bool Recursive, bool Enabled);
public sealed record PlatformLocator(string Value, string LocatorType);
public sealed record RawFileEvent(PlatformLocator Locator, string EventKind, DateTimeOffset ObservedAt);
public sealed record StableCheck(bool IsStable, string? ReasonCode);
public sealed record FileIdentity(string IdentityToken, long? ByteSize);
public sealed record ResolvedFile(Guid MediaItemId, int ExpectedVersion, PlatformLocator Locator, FileIdentity Identity);
public sealed record TrashReceipt(Guid OperationId, string PlatformReference, DateTimeOffset TrashedAt);
public sealed record TrashResult(bool Succeeded, TrashReceipt? Receipt, string? FailureCode);
public sealed record RestoreResult(bool Succeeded, string? FailureCode);
public sealed record OutboxEvent(Guid ClientEventId, string EventType, string PayloadCiphertext);
public sealed record PushResult(int AcceptedCount, int RejectedCount);
public sealed record PullResult(long NextCursor, int EventCount);
