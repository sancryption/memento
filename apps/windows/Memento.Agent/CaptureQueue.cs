using System.Globalization;
using System.Security.Cryptography;
using System.Text;
using Memento.Core.Abstractions;
using Memento.Core.Domain;
using Memento.Data;
using Memento.Generated;
using LifecycleState = Memento.Core.Domain.LifecycleState;
using Memento.Platform.Windows;
using Microsoft.EntityFrameworkCore;

namespace Memento.Agent;

public sealed record CaptureTarget(Guid Id, int Version, string Scope, string Name, long ReadyAt = 0);

public sealed class CaptureQueue(DetectionStore store, WindowsObservation windows)
{
    public static string Scope(DeviceCredential device) => Convert.ToHexString(SHA256.HashData(
        Encoding.UTF8.GetBytes($"device\n{device.Server}\n{device.AccountId}\n{device.KeyId}")));

    public static string? CurrentScope(string? account, Uri? server)
    {
        if (SyntheticSession.Active) return "Local";
        var device = PhaseFourClient.CredentialStore().Read<DeviceCredential>();
        if (device is null)
            return account is null ? "Local" : null;
        if (!device.Enrolled || device.Terminal is not null ||
            (account is not null && (account != device.AccountId || server?.AbsoluteUri != device.Server)))
            return null;
        return Scope(device);
    }

    internal static async Task<bool> MatchesAsync(MementoLocalDbContext db, string scope, CancellationToken ct)
    {
        var binding = await db.SyncBindings.SingleOrDefaultAsync(ct);
        return binding is null ? scope == "Local" : binding.Scope == scope;
    }

    public async Task<CaptureTarget?> ClaimAsync(string scope, Guid? requested, CancellationToken ct)
    {
        await using var db = store.Open();
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        if (!await MatchesAsync(db, scope, ct))
            return null;
        var recent = DateTimeOffset.UtcNow.AddMinutes(-5);
        var since = recent.ToUnixTimeMilliseconds();
        var ticks = recent.UtcTicks;
        var rows = await (from c in db.Captures
                          join m in db.Media on c.Id equals m.Id
                          join r in db.WatchRoots on m.RootId equals r.Id
                          where c.Status == "Pending" && m.Availability == LocationAvailability.Available &&
                              m.Lifecycle == LifecycleState.AwaitingDecision && r.Enabled && !r.Removed &&
                              (requested != null ? c.Id == requested : !c.Presented && c.ReadyAt >= since && m.CreatedTicks >= ticks)
                          orderby c.ReadyAt descending
                          select new { Capture = c, Item = m }).ToListAsync(ct);
        if (rows.Count == 0)
            return null;
        // A burst has one attention signal. All other items stay available for manual review.
        foreach (var row in rows)
            row.Capture.Presented = true;
        var item = rows[0].Item;
        var name = Path.GetFileName(store.RevealPath(item.Path));
        await db.SaveChangesAsync(ct);
        await tx.CommitAsync(ct);
        return new(item.Id, item.Version, scope, name, rows[0].Capture.ReadyAt);
    }

    public async Task SaveAsync(CaptureTarget target, string choice, TimeZoneInfo zone, DateTime? custom,
        CancellationToken ct)
    {
        if (SyntheticSession.Active)
        {
            if (target.Scope != "Local") throw new InvalidOperationException();
            SyntheticSession.ValidateStorage();
            await SaveBoundAsync(target, choice, zone, custom, ct);
            return;
        }
        using var gate = await AcquireAsync(ct);
        if (CurrentScope(null, null) != target.Scope)
            throw new InvalidOperationException("ACCOUNT_CHANGED");
        await SaveBoundAsync(target, choice, zone, custom, ct);
    }

    private static async Task<FileStream> AcquireAsync(CancellationToken ct)
    {
        for (var attempt = 0; ; attempt++)
        {
            try { return AgentControl.LockCredentials(); }
            catch (IOException) when (attempt < 20) { await Task.Delay(100, ct); }
        }
    }

    internal async Task SaveBoundAsync(CaptureTarget target, string choice, TimeZoneInfo zone, DateTime? custom,
        CancellationToken ct)
    {
        await using var db = store.Open();
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        var item = await db.Media.SingleAsync(x => x.Id == target.Id, ct);
        var root = await db.WatchRoots.SingleAsync(x => x.Id == item.RootId, ct);
        var row = await db.Captures.SingleAsync(x => x.Id == target.Id, ct);
        if (!await MatchesAsync(db, target.Scope, ct) || row.Status != "Pending" ||
            item.Version != target.Version || item.Lifecycle != LifecycleState.AwaitingDecision ||
            item.Availability != LocationAvailability.Available || root.Removed || !root.Enabled ||
            await db.Outbox.AnyAsync(x => x.ItemId == target.Id && x.Terminal, ct))
            throw new InvalidOperationException("STALE_VERSION");

        // The signed pull inbox can already contain a newer decision from another device.
        var mediaId = target.Id.ToString();
        if (await db.Database.SqlQuery<int>($"""
            SELECT COUNT(*) AS Value FROM Inbox
            WHERE Scope = {target.Scope} AND json_extract(Metadata, '$.metadata.itemId') = {mediaId}
                AND json_extract(Metadata, '$.metadata.version') > 1
            """).SingleAsync(ct) != 0)
            throw new InvalidOperationException("STALE_VERSION");

        var folder = store.RevealPath(root.Path);
        var path = store.RevealPath(item.Path);
        if (!root.Recursive && !string.Equals(Path.GetDirectoryName(path), folder, StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("OUT_OF_SCOPE");
        windows.ValidateRoot(folder, store.RevealIdentity(root), ct);
        var current = windows.Probe(folder, store.RevealIdentity(root), path, ct);
        if (current.Identity != store.RevealIdentity(item) || current.Size != item.Size ||
            current.ModifiedAt.UtcTicks != item.ModifiedTicks || current.CreatedAt.UtcTicks != item.CreatedTicks ||
            Path.GetFileName(path) != target.Name)
            throw new InvalidOperationException("IDENTITY_CHANGED");

        var now = DateTimeOffset.UtcNow;
        var until = CaptureExpiration.Resolve(choice, now, zone, custom);
        row.Zone = zone.HasIanaId ? zone.Id : TimeZoneInfo.TryConvertWindowsIdToIanaId(zone.Id, out var iana)
            ? iana : throw new InvalidOperationException("INVALID_ZONE");
        row.Scope = target.Scope;
        row.ObservationVersion = item.Version;
        row.Status = target.Scope == "Local" ? "Local" : "Queued";
        row.EventId = Guid.NewGuid();
        row.DecidedAt = now.ToUnixTimeMilliseconds();
        row.ExpiresAt = until?.ToUnixTimeMilliseconds();
        item.Lifecycle = until.HasValue ? LifecycleState.Active : LifecycleState.KeptForever;
        await db.SaveChangesAsync(ct);
        await tx.CommitAsync(ct);
    }

    internal static async Task SendAsync(DetectionStore store, string scope,
        Func<DeviceLifecycleEvent, Task<DeviceSyncPushResult>> push, CancellationToken ct)
    {
        await using var db = store.Open();
        if (!await MatchesAsync(db, scope, ct))
            return;
        var rows = await db.Captures.Where(c => c.Scope == scope && c.Status == "Queued" &&
            db.Outbox.Any(o => o.ItemId == c.Id && (o.Terminal ||
                (o.LocalVersion == c.ObservationVersion && o.AcceptedSequence != null)))).OrderBy(c => c.DecidedAt).Take(10).ToListAsync(ct);
        foreach (var row in rows)
        {
            var item = await db.Media.SingleAsync(m => m.Id == row.Id, ct);
            if (item.Version == row.ObservationVersion && !await db.Outbox.AnyAsync(o => o.ItemId == row.Id && o.Terminal, ct))
            {
                var id = row.EventId!.Value.ToString();
                var decision = row.ExpiresAt is long ms ? new ExpirationDecisionRequest(1, "CUSTOM", row.Zone!,
                    expiresAt: Stamp(ms)) : null;
                // A newly observed item starts at lifecycle version 1 regardless of location revisions.
                var receipt = await push(new(id, row.Id.ToString(), 1, decision is null ? "KEEP_FOREVER" : "SCHEDULE",
                    Stamp(row.DecidedAt!.Value), row.Zone!, id, decision));
                if (receipt.clientEventId != id || receipt.status is not ("ACCEPTED" or "REJECTED"))
                    throw new IOException("INVALID_PUSH_RECEIPT");
                if (receipt.status == "ACCEPTED")
                {
                    row.Sequence = receipt.sequence ?? throw new IOException("INVALID_PUSH_RECEIPT");
                    row.Status = "Accepted";
                    await db.SaveChangesAsync(ct);
                    continue;
                }
            }
            row.Status = "Review";
            item.Lifecycle = LifecycleState.AwaitingDecision;
            await db.SaveChangesAsync(ct);
        }

        static string Stamp(long ms) => DateTimeOffset.FromUnixTimeMilliseconds(ms).ToString("O", CultureInfo.InvariantCulture);
    }
}
