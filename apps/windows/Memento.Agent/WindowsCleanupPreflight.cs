using System.Security.Cryptography;
using Memento.Core.Abstractions;
using Memento.Data;
using Memento.Platform.Windows;
using Microsoft.EntityFrameworkCore;

namespace Memento.Agent;

public sealed class WindowsCleanupPreflight(DetectionStore store, WindowsObservation windows)
{
    // This preflight carries no authority to mutate a file. The command executor must
    // recheck the signed authorization and target immediately before platform execution.
    public async Task<string?> CheckAsync(Guid itemId, int expectedObservationVersion,
        CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        var target = await (from item in db.Media.AsNoTracking()
                            join root in db.WatchRoots.AsNoTracking() on item.RootId equals root.Id
                            where item.Id == itemId
                            select new { Item = item, Root = root }).SingleOrDefaultAsync(cancellationToken);
        if (target is null)
            return "MISSING";
        if (expectedObservationVersion < 1 || target.Item.Version != expectedObservationVersion)
            return "STALE_VERSION";
        if (!target.Root.Enabled || target.Root.Removed || target.Item.Availability == LocationAvailability.Excluded)
            return "PROTECTED";
        if (target.Item.Availability != LocationAvailability.Available)
            return target.Item.Availability switch
            {
                LocationAvailability.Missing => "MISSING",
                LocationAvailability.PermissionRequired => "PERMISSION_DENIED",
                LocationAvailability.Pending => "UNSTABLE",
                _ => "UNSUPPORTED"
            };
        try
        {
            var rootPath = store.RevealPath(target.Root.Path);
            var path = store.RevealPath(target.Item.Path);
            if (!target.Root.Recursive && !string.Equals(Path.GetDirectoryName(path), rootPath, StringComparison.OrdinalIgnoreCase))
                return "PROTECTED";
            var snapshot = new FileObservation(store.RevealIdentity(target.Item), target.Item.Size,
                new DateTimeOffset(target.Item.CreatedTicks, TimeSpan.Zero),
                new DateTimeOffset(target.Item.ModifiedTicks, TimeSpan.Zero));
            windows.ValidateCleanupTarget(rootPath, store.RevealIdentity(target.Root), path, snapshot, cancellationToken);
            return null;
        }
        catch (ObservationException exception)
        {
            return exception.Failure switch
            {
                ObservationFailure.Missing => "MISSING",
                ObservationFailure.Locked => "LOCKED",
                ObservationFailure.PermissionDenied => "PERMISSION_DENIED",
                ObservationFailure.UnsafePath => "PROTECTED",
                ObservationFailure.IdentityChanged => "IDENTITY_CHANGED",
                ObservationFailure.Unstable => "UNSTABLE",
                _ => "UNSUPPORTED"
            };
        }
        catch (Exception exception) when (exception is CryptographicException or ArgumentException)
        {
            return "UNSUPPORTED";
        }
    }
}
