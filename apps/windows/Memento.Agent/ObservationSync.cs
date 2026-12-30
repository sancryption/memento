using System.Globalization;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text.Json;
using Memento.Core.Abstractions;
using Memento.Data;
using Memento.Generated;
using Memento.Platform.Windows;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Memento.Agent;

public sealed class ObservationSync(DetectionStore store)
{
    private static readonly TimeSpan Idle = TimeSpan.FromSeconds(5);
    private AuthSessionDto? session;
    private string? recoveredCleanupScope;

    public async Task RunAsync(CancellationToken cancellationToken)
    {
        try
        {
            while (!cancellationToken.IsCancellationRequested)
            {
                TimeSpan delay;
                try { delay = await CycleAsync(cancellationToken); }
                catch (Exception exception) when (exception is IOException or SqliteException or DbUpdateException or
                    JsonException or ArgumentException or FormatException or CryptographicException or HttpRequestException)
                {
                    DetectionLog.Instance.Fault("SYNC_UNAVAILABLE");
                    delay = Idle;
                }
                await Task.Delay(delay, cancellationToken);
            }
        }
        catch (OperationCanceledException) when (cancellationToken.IsCancellationRequested) { }
    }

    private async Task<TimeSpan> CycleAsync(CancellationToken cancellationToken)
    {
        using var credentialLock = AgentControl.LockCredentials();
        var vault = PhaseFourClient.CredentialStore();
        var device = vault.Read<DeviceCredential>();
        if (device is null || device.Terminal is not null)
        {
            session = null;
            return Idle;
        }
        var storage = new ObservationSyncStore(store);
        var sessionScope = CaptureQueue.Scope(device);
        var checkpoint = await storage.LoadAsync(sessionScope, cancellationToken);
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        if (checkpoint.RetryAfter is { } retryAt && retryAt > now)
            return Idle;

        Guid? attemptedObservation = null;
        try
        {
            var cleanup = new WindowsCleanupJournal(store, new WindowsLocalProtection());
            if (recoveredCleanupScope != sessionScope)
            {
                await cleanup.RecoverInterruptedAsync(sessionScope, DateTimeOffset.UtcNow, cancellationToken);
                recoveredCleanupScope = sessionScope;
            }
            using var client = new PhaseFourClient(new Uri(device.Server), new Uri(device.Origin));
            if (session is null || session.userId != device.AccountId ||
                !DateTimeOffset.TryParse(session.expiresAt, CultureInfo.InvariantCulture, DateTimeStyles.None, out var expires) ||
                expires <= DateTimeOffset.UtcNow.AddSeconds(30))
                (device, session) = await client.RefreshAsync(device, cancellationToken);
            device = await client.CompleteEnrollmentAsync(device, session.accessToken, cancellationToken);
            var allowed = await storage.BindAsync(sessionScope, cancellationToken);
            if (!allowed)
            {
                await storage.RecordFailureAsync(sessionScope, "SYNC_IDENTITY_CHANGED", now, cancellationToken);
                return Idle;
            }

            try
            {
                await cleanup.SendPendingAsync(sessionScope,
                    (result, token) => client.SendCleanupResultAsync(device, session.accessToken, result, token), cancellationToken);
            }
            catch (DeviceResponseException exception) when (exception.Status >= 500 || exception.Status is 400 or 404 or 409)
            {
                // Preserve the result for reconnect and keep observation synchronization independent.
                DetectionLog.Instance.Fault("CLEANUP_ACK_UNAVAILABLE");
            }
            var page = await client.PullAsync(device, session.accessToken, checkpoint.Cursor, cancellationToken);
            await storage.ApplyPullAsync(sessionScope, page, cancellationToken);
            var sent = 0;
            while (sent < 10)
            {
                var pending = await storage.NextObservationAsync(cancellationToken);
                if (pending is null)
                    break;
                // A single immutable observation makes the request key and payload stable
                // across timeouts and the addition of newer outbox rows.
                await storage.RecordAttemptAsync(pending.Id, cancellationToken);
                attemptedObservation = pending.Id;
                var receipt = await client.PushObservationAsync(device, session.accessToken, ToEvent(pending), cancellationToken);
                await storage.ApplyReceiptAsync(pending.Id, receipt, cancellationToken);
                attemptedObservation = null;
                sent++;
            }
            await CaptureQueue.SendAsync(store, sessionScope,
                e => client.PushLifetimeAsync(device, session.accessToken, e, cancellationToken), cancellationToken);
            await storage.ResetBackoffAsync(sessionScope, cancellationToken);
            return page.hasMore || sent == 10 ? TimeSpan.FromMilliseconds(500) : Idle;
        }
        catch (DeviceResponseException exception) when (exception.Code == "SYNC_CURSOR_INVALID" && checkpoint.Cursor is not null)
        {
            await storage.ResetCursorAsync(sessionScope, cancellationToken);
            return TimeSpan.FromMilliseconds(500);
        }
        catch (DeviceResponseException exception) when (exception.Code is "DEVICE_REVOKED" or "REAUTHENTICATION_REQUIRED"
            or "ENROLLMENT_EXPIRED" or "DEVICE_REAUTH_UNAVAILABLE")
        {
            session = null;
            vault.Write(device with { Terminal = exception.Code });
            await storage.RecordFailureAsync(sessionScope, exception.Code, now, cancellationToken, attemptedObservation);
            return Idle;
        }
        catch (DeviceResponseException exception)
        {
            if (exception.Code == "INVALID_ACCESS_TOKEN")
                session = null;
            await storage.RecordFailureAsync(sessionScope, exception.Code, now, cancellationToken, attemptedObservation);
            return Idle;
        }
        catch (Exception exception) when (exception is HttpRequestException or IOException or JsonException ||
            exception is OperationCanceledException && !cancellationToken.IsCancellationRequested)
        {
            await storage.RecordFailureAsync(sessionScope, "SYNC_TRANSPORT_UNAVAILABLE", now, cancellationToken, attemptedObservation);
            return Idle;
        }
    }

    public static DeviceObservationEvent ToEvent(ObservationOutbox pending) =>
        new(pending.Id.ToString(), pending.ItemId.ToString(), pending.LocalVersion - 1,
            DateTimeOffset.FromUnixTimeMilliseconds(pending.OccurredAt).ToString("O", CultureInfo.InvariantCulture),
            pending.Id.ToString(),
            new MediaObservation(
                pending.Type switch
                {
                    Core.Domain.MediaType.Image => "IMAGE",
                    Core.Domain.MediaType.Video => "VIDEO",
                    _ => throw new InvalidDataException("INVALID_MEDIA_TYPE")
                },
                pending.Size.ToString(CultureInfo.InvariantCulture),
                new DateTimeOffset(pending.CreatedTicks, TimeSpan.Zero).ToString("O", CultureInfo.InvariantCulture),
                new DateTimeOffset(pending.ModifiedTicks, TimeSpan.Zero).ToString("O", CultureInfo.InvariantCulture),
                pending.Availability switch
                {
                    LocationAvailability.Available => "AVAILABLE",
                    LocationAvailability.Pending => "PENDING",
                    LocationAvailability.Missing => "MISSING",
                    LocationAvailability.PermissionRequired => "PERMISSION_REQUIRED",
                    LocationAvailability.Excluded => "EXCLUDED",
                    LocationAvailability.Unavailable => "UNAVAILABLE",
                    _ => throw new InvalidDataException("INVALID_AVAILABILITY")
                }));
}

public sealed class ObservationSyncStore(DetectionStore store)
{
    public async Task<bool> BindAsync(string scope, CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        await using var transaction = await db.Database.BeginTransactionAsync(cancellationToken);
        var binding = await db.SyncBindings.SingleOrDefaultAsync(cancellationToken);
        if (binding is not null)
            return binding.Scope == scope;
        db.SyncBindings.Add(new LocalSyncBinding { Id = 1, Scope = scope });
        await db.SaveChangesAsync(cancellationToken);
        await transaction.CommitAsync(cancellationToken);
        return true;
    }

    public async Task<LocalSyncCheckpoint> LoadAsync(string scope, CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        return await db.SyncCheckpoints.FindAsync([scope], cancellationToken) ?? new LocalSyncCheckpoint { Scope = scope };
    }

    public async Task<ObservationOutbox?> NextObservationAsync(CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        return await db.Outbox.AsNoTracking().Where(row => row.AcceptedSequence == null && !row.Terminal &&
                !db.Outbox.Any(previous => previous.ItemId == row.ItemId &&
                    previous.LocalVersion < row.LocalVersion && previous.AcceptedSequence == null))
            .OrderBy(row => row.OccurredAt).ThenBy(row => row.Id).FirstOrDefaultAsync(cancellationToken);
    }

    public async Task ApplyReceiptAsync(Guid id, DeviceSyncPushResult receipt, CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        var item = await db.Outbox.SingleAsync(row => row.Id == id, cancellationToken);
        if (!string.Equals(receipt.clientEventId, id.ToString(), StringComparison.Ordinal))
            throw new IOException("INVALID_PUSH_RECEIPT");
        item.RetryAfter = null;
        if (receipt.status == "ACCEPTED")
        {
            item.AcceptedSequence = receipt.sequence ?? throw new IOException("INVALID_PUSH_RECEIPT");
            item.LastError = null;
        }
        else
        {
            item.Terminal = true;
            item.LastError = receipt.errorCode switch
            {
                "STALE_VERSION" => "STALE_VERSION",
                "ITEM_ID_UNAVAILABLE" => "ITEM_ID_UNAVAILABLE",
                "DUPLICATE_EVENT_CONFLICT" => "DUPLICATE_EVENT_CONFLICT",
                _ => "OBSERVATION_REJECTED"
            };
        }
        await db.SaveChangesAsync(cancellationToken);
    }

    public async Task RecordAttemptAsync(Guid id, CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        await db.Outbox.Where(row => row.Id == id && row.AcceptedSequence == null && !row.Terminal)
            .ExecuteUpdateAsync(row => row.SetProperty(item => item.Attempts,
                item => item.Attempts < int.MaxValue ? item.Attempts + 1 : int.MaxValue), cancellationToken);
    }

    public async Task ApplyPullAsync(string scope, DeviceSyncPullResult page, CancellationToken cancellationToken)
    {
        if (string.IsNullOrEmpty(page.nextCursor) || page.nextCursor.Length > 515 || page.events is null ||
            page.events.Length + (page.observations?.Length ?? 0) > 100)
            throw new IOException("INVALID_PULL_RESPONSE");
        if (page.events.Any(row => row is null) || (page.observations?.Any(row => row is null) ?? false))
            throw new IOException("INVALID_PULL_RESPONSE");
        var incoming = page.events.Select(row => (row.eventId, row.sequence, JsonSerializer.Serialize(row)))
            .Concat((page.observations ?? []).Select(row => (row.eventId, row.sequence, JsonSerializer.Serialize(row))));
        await using var db = store.Open();
        await using var transaction = await db.Database.BeginTransactionAsync(cancellationToken);
        foreach (var (eventId, sequence, metadata) in incoming)
        {
            if (!Guid.TryParse(eventId, out var id) ||
                !long.TryParse(sequence, NumberStyles.None, CultureInfo.InvariantCulture, out var number) || number < 1)
                throw new IOException("INVALID_PULL_RESPONSE");
            var existing = await db.Inbox.FindAsync([scope, id], cancellationToken);
            if (existing is null)
            {
                db.Inbox.Add(new LocalSyncEvent { Scope = scope, Id = id, Sequence = number, Metadata = metadata });
            }
            else if (existing.Sequence != number || existing.Metadata != metadata)
            {
                throw new IOException("INVALID_PULL_RESPONSE");
            }
        }
        var checkpoint = await GetOrAddAsync(db, scope, cancellationToken);
        checkpoint.Cursor = page.nextCursor;
        await db.SaveChangesAsync(cancellationToken);
        await transaction.CommitAsync(cancellationToken);
    }

    public async Task ResetCursorAsync(string scope, CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        var checkpoint = await GetOrAddAsync(db, scope, cancellationToken);
        checkpoint.Cursor = null;
        await db.SaveChangesAsync(cancellationToken);
    }

    public async Task RecordFailureAsync(string scope, string reason, long now, CancellationToken cancellationToken,
        Guid? attemptedObservation = null)
    {
        await using var db = store.Open();
        var checkpoint = await GetOrAddAsync(db, scope, cancellationToken);
        checkpoint.Attempts = Math.Min(checkpoint.Attempts + 1, 10);
        checkpoint.LastError = reason;
        var delay = Math.Min(300_000, 1000 * (1 << checkpoint.Attempts));
        checkpoint.RetryAfter = now + delay + Random.Shared.Next(1000);
        if (attemptedObservation is { } id)
        {
            var item = await db.Outbox.FindAsync([id], cancellationToken);
            if (item is { AcceptedSequence: null, Terminal: false })
            {
                item.LastError = reason;
                item.RetryAfter = checkpoint.RetryAfter;
            }
        }
        await db.SaveChangesAsync(cancellationToken);
    }

    public async Task ResetBackoffAsync(string scope, CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        await db.SyncCheckpoints.Where(row => row.Scope == scope && row.LastError != null)
            .ExecuteUpdateAsync(row => row.SetProperty(checkpoint => checkpoint.Attempts, 0)
                .SetProperty(checkpoint => checkpoint.LastError, (string?)null)
                .SetProperty(checkpoint => checkpoint.RetryAfter, (long?)null), cancellationToken);
    }

    private static async Task<LocalSyncCheckpoint> GetOrAddAsync(MementoLocalDbContext db, string scope,
        CancellationToken cancellationToken)
    {
        var checkpoint = await db.SyncCheckpoints.FindAsync([scope], cancellationToken);
        if (checkpoint is null)
        {
            checkpoint = new LocalSyncCheckpoint { Scope = scope };
            db.SyncCheckpoints.Add(checkpoint);
        }
        return checkpoint;
    }
}
