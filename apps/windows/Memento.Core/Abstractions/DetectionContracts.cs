namespace Memento.Core.Abstractions;

public enum LocationAvailability
{
    Pending, Available, Missing, PermissionRequired, Unavailable, Excluded
}

public enum ObservationFailure
{
    Missing, PermissionDenied, Unavailable, Locked, UnsafePath, IdentityUnavailable, TimedOut,
    IdentityChanged, Unstable, Unsupported, DestinationOccupied
}

public sealed record FileObservation(string Identity, long Size, DateTimeOffset CreatedAt, DateTimeOffset ModifiedAt);

public interface ILocalSecretProtection
{
    byte[] Protect(string value);
    string Unprotect(byte[] value);
}

public sealed class ObservationException(ObservationFailure failure) : IOException(failure.ToString())
{
    public ObservationFailure Failure { get; } = failure;
}
