using Memento.Core.Abstractions;
using Memento.Core.Domain;
using Memento.Data;

namespace Memento.Agent;

public sealed class Reconciliation(
    DetectionStore store, Platform.Windows.WindowsObservation windows,
    IReadOnlyDictionary<string, MediaType> extensions, TimeProvider time, TimeSpan stabilityWindow)
{
    public async Task<ReconcileResult> StepAsync(LocalWatchRoot root, CancellationToken cancellationToken)
    {
        var sweep = await store.StartSweepAsync(root, cancellationToken);
        if (sweep is null)
            return new(true, false, null);

        var rootPath = store.RevealPath(root.Path);
        var rootIdentity = store.RevealIdentity(root);
        var now = time.GetUtcNow();
        try
        {
            windows.ValidateRoot(rootPath, rootIdentity, cancellationToken);
        }
                    catch (ObservationException exception)
        {
            var finished = await MarkRootUnavailableAsync(root, sweep.Value, ToAvailability(exception.Failure, rootUnavailable: true),
                exception.Failure.ToString(), now, cancellationToken);
            if (finished)
                await store.FinishSweepAsync(root.Id, sweep.Value, now, exception.Failure.ToString(), cancellationToken);
            else
                await store.NoteSweepErrorAsync(root.Id, sweep.Value, exception.Failure.ToString(), cancellationToken);
            return new(finished, true, exception.Failure);
        }

        var directory = await store.NextDirectoryAsync(root.Id, cancellationToken);
        if (directory is not null)
        {
            var retry = false;
            var path = store.RevealPath(directory.Path);
            ObservationFailure? failure = null;
            try
            {
                var entries = 0;
                foreach (var entry in windows.Enumerate(rootPath, rootIdentity, path, cancellationToken))
                {
                    if (entries++ % 32 == 0 && !await store.IsSweepCurrentAsync(root.Id, sweep.Value, cancellationToken))
                        return new(true, false, null);
                    if (entry.IsDirectory)
                    {
                        if (root.Recursive)
                            await store.QueueDirectoryAsync(root, sweep.Value, entry.Path, cancellationToken);
                    }
                    else if (extensions.TryGetValue(Path.GetExtension(entry.Path), out var type))
                    {
                        try
                        {
                            var observation = windows.Probe(rootPath, rootIdentity, entry.Path, cancellationToken);
                            retry |= await store.ObserveAsync(root.Id, sweep.Value, entry.Path, type,
                                observation, time.GetUtcNow(), StabilitySample(), stabilityWindow, cancellationToken);
                        }
                        catch (ObservationException exception)
                        {
                            retry |= exception.Failure is ObservationFailure.Locked or ObservationFailure.Missing or ObservationFailure.TimedOut;
                        }
                    }
                }
            }
            catch (ObservationException exception)
            {
                failure = exception.Failure;
                await store.NoteSweepErrorAsync(root.Id, sweep.Value, exception.Failure.ToString(), cancellationToken);
            }

            await store.CompleteDirectoryAsync(sweep.Value, directory, cancellationToken);
            return new(false, retry, failure);
        }

        // Verify each omitted prior locator. An incomplete listing or denied folder is
        // never interpreted as evidence that all of its files vanished.
        var unseen = await store.UnseenAsync(root.Id, sweep.Value, cancellationToken);
        foreach (var item in unseen)
        {
            cancellationToken.ThrowIfCancellationRequested();
            var path = store.RevealPath(item.Path);
            if ((!root.Recursive && !string.Equals(Path.GetDirectoryName(path), rootPath, StringComparison.OrdinalIgnoreCase)) ||
                !extensions.TryGetValue(Path.GetExtension(path), out var type))
            {
                await store.MarkUnseenAsync(item.Id, root.Id, sweep.Value, LocationAvailability.Excluded,
                    "OUT_OF_SCOPE", time.GetUtcNow(), cancellationToken);
                continue;
            }
            try
            {
                var observation = windows.Probe(rootPath, rootIdentity, path, cancellationToken);
                if (!string.Equals(item.IdentityIndex, DetectionStore.IndexIdentity(observation.Identity), StringComparison.Ordinal))
                    await store.MarkUnseenAsync(item.Id, root.Id, sweep.Value, LocationAvailability.Missing,
                        "IDENTITY_CHANGED", time.GetUtcNow(), cancellationToken);
                await store.ObserveAsync(root.Id, sweep.Value, path, type, observation,
                    time.GetUtcNow(), StabilitySample(), stabilityWindow, cancellationToken);
            }
            catch (ObservationException exception)
            {
                await store.MarkUnseenAsync(item.Id, root.Id, sweep.Value, ToAvailability(exception.Failure),
                    exception.Failure.ToString(), time.GetUtcNow(), cancellationToken);
            }
        }

        if (unseen.Length != 0)
            return new(false, true, null);
        var partialFailure = Enum.TryParse<ObservationFailure>(root.LastError, out var error) ? error : (ObservationFailure?)null;
        await store.FinishSweepAsync(root.Id, sweep.Value, now, partialFailure?.ToString(), cancellationToken);
        return new(true, false, partialFailure);
    }

    private long StabilitySample() => time.GetElapsedTime(0, time.GetTimestamp()).Ticks / TimeSpan.TicksPerMillisecond;

    private async Task<bool> MarkRootUnavailableAsync(LocalWatchRoot root, Guid sweep, LocationAvailability availability,
        string reason, DateTimeOffset now, CancellationToken cancellationToken)
    {
        var items = await store.UnseenAsync(root.Id, sweep, cancellationToken, availability);
        foreach (var item in items)
            await store.MarkUnseenAsync(item.Id, root.Id, sweep, availability, reason, now,
                cancellationToken, rootUnavailable: true);
        return items.Length < 64;
    }

    private static LocationAvailability ToAvailability(ObservationFailure failure, bool rootUnavailable = false) =>
        failure switch
        {
            ObservationFailure.PermissionDenied => LocationAvailability.PermissionRequired,
            ObservationFailure.Missing when !rootUnavailable => LocationAvailability.Missing,
            ObservationFailure.Locked => LocationAvailability.Pending,
            ObservationFailure.UnsafePath => LocationAvailability.Excluded,
            _ => LocationAvailability.Unavailable
        };
}

public sealed record ReconcileResult(bool Complete, bool RetrySoon, ObservationFailure? Failure);
