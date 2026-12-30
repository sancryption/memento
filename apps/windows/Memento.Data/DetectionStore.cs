using System.Security.Cryptography;
using System.Text;
using Memento.Core.Abstractions;
using Memento.Core.Domain;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Memento.Data;

public sealed class DetectionStore(string databasePath, ILocalSecretProtection protection)
{
    public MementoLocalDbContext Open()
    {
        var connection = new SqliteConnectionStringBuilder
        {
            DataSource = databasePath,
            DefaultTimeout = 3,
            ForeignKeys = true
        };
        return new MementoLocalDbContext(new DbContextOptionsBuilder<MementoLocalDbContext>()
            .UseSqlite(connection.ToString(), sqlite => sqlite.CommandTimeout(3)).Options);
    }

    public async Task InitializeAsync(CancellationToken cancellationToken)
    {
        await using var db = Open();
        await db.Database.MigrateAsync(cancellationToken);
    }

    public string RevealPath(byte[] ciphertext) => protection.Unprotect(ciphertext);
    public string RevealIdentity(LocalWatchRoot root) => protection.Unprotect(root.Identity);
    public string RevealIdentity(LocalMedia item) => protection.Unprotect(item.Identity);

    public async Task<Guid> AddRootAsync(string canonicalPath, string identity, bool recursive,
        Func<string, string, bool> contains, CancellationToken cancellationToken)
    {
        await using var db = Open();
        await using var transaction = await db.Database.BeginTransactionAsync(cancellationToken);
        var roots = await db.WatchRoots.Where(root => !root.Removed).ToListAsync(cancellationToken);
        foreach (var other in roots)
        {
            var path = RevealPath(other.Path);
            if (contains(path, canonicalPath) || contains(canonicalPath, path))
                throw new InvalidOperationException("ROOT_OVERLAP");
        }

        var root = new LocalWatchRoot
        {
            Id = Guid.NewGuid(),
            Path = protection.Protect(canonicalPath),
            Identity = protection.Protect(identity),
            CheckpointKey = protection.Protect(Convert.ToHexString(RandomNumberGenerator.GetBytes(32))),
            Recursive = recursive,
            Enabled = true
        };
        db.WatchRoots.Add(root);
        await db.SaveChangesAsync(cancellationToken);
        await transaction.CommitAsync(cancellationToken);
        return root.Id;
    }

    public async Task ConfigureRootAsync(Guid id, bool enabled, bool remove, CancellationToken cancellationToken,
        bool? recursive = null)
    {
        await using var db = Open();
        await using var transaction = await db.Database.BeginTransactionAsync(cancellationToken);
        var root = await db.WatchRoots.SingleAsync(row => row.Id == id && !row.Removed, cancellationToken);
        root.Enabled = enabled && !remove;
        root.Removed = remove;
        if (recursive is not null)
            root.Recursive = recursive.Value;
        root.Sweep = null;
        await db.ScanDirectories.Where(row => row.RootId == id).ExecuteDeleteAsync(cancellationToken);
        await db.SaveChangesAsync(cancellationToken);
        if (!root.Enabled)
        {
            var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
            db.ChangeTracker.Clear();
            while (true)
            {
                var items = await db.Media.Where(row => row.RootId == id && row.Availability != LocationAvailability.Excluded)
                    .OrderBy(row => row.Id).Take(64).ToArrayAsync(cancellationToken);
                if (items.Length == 0)
                    break;
                foreach (var item in items)
                {
                    item.Availability = LocationAvailability.Excluded;
                    item.LastError = "ROOT_DISABLED";
                    item.SampleSince = null;
                    if (item.Version > 0)
                        Record(db, item, now);
                }
                await db.SaveChangesAsync(cancellationToken);
                db.ChangeTracker.Clear();
            }
        }
        await transaction.CommitAsync(cancellationToken);
    }

    public async Task<LocalWatchRoot[]> RootsAsync(CancellationToken cancellationToken)
    {
        await using var db = Open();
        return await db.WatchRoots.AsNoTracking().Where(row => !row.Removed).OrderBy(row => row.Id)
            .ToArrayAsync(cancellationToken);
    }

    public async Task<Guid?> StartSweepAsync(LocalWatchRoot root, CancellationToken cancellationToken)
    {
        await using var db = Open();
        await using var transaction = await db.Database.BeginTransactionAsync(cancellationToken);
        var current = await db.WatchRoots.SingleAsync(row => row.Id == root.Id, cancellationToken);
        if (!current.Enabled)
            return null;

        if (current.Sweep is null)
        {
            current.Sweep = Guid.NewGuid();
            current.LastError = null;
            db.ScanDirectories.Add(NewDirectory(current, RevealPath(current.Path)));
            await db.SaveChangesAsync(cancellationToken);
        }
        await transaction.CommitAsync(cancellationToken);
        return current.Sweep;
    }

    public async Task<ScanDirectory?> NextDirectoryAsync(Guid rootId, CancellationToken cancellationToken)
    {
        await using var db = Open();
        return await db.ScanDirectories.AsNoTracking().Where(row => row.RootId == rootId)
            .OrderBy(row => row.DirectoryKey).FirstOrDefaultAsync(cancellationToken);
    }

    public async Task<bool> IsSweepCurrentAsync(Guid id, Guid sweep, CancellationToken cancellationToken)
    {
        await using var db = Open();
        return await IsCurrentAsync(db, id, sweep, cancellationToken);
    }

    public async Task NoteSweepErrorAsync(Guid id, Guid sweep, string failure, CancellationToken cancellationToken)
    {
        await using var db = Open();
        await db.WatchRoots.Where(root => root.Id == id && root.Sweep == sweep && root.Enabled)
            .ExecuteUpdateAsync(update => update.SetProperty(root => root.LastError, failure), cancellationToken);
    }

    public async Task QueueDirectoryAsync(LocalWatchRoot root, Guid sweep, string path,
        CancellationToken cancellationToken)
    {
        await using var db = Open();
        await using var transaction = await db.Database.BeginTransactionAsync(cancellationToken);
        if (!await IsCurrentAsync(db, root.Id, sweep, cancellationToken))
            return;

        var directory = NewDirectory(root, path);
        if (await db.ScanDirectories.FindAsync([root.Id, directory.DirectoryKey], cancellationToken) is null)
        {
            db.ScanDirectories.Add(directory);
            await db.SaveChangesAsync(cancellationToken);
        }
        await transaction.CommitAsync(cancellationToken);
    }

    public async Task CompleteDirectoryAsync(Guid sweep, ScanDirectory directory, CancellationToken cancellationToken)
    {
        await using var db = Open();
        await using var transaction = await db.Database.BeginTransactionAsync(cancellationToken);
        if (!await IsCurrentAsync(db, directory.RootId, sweep, cancellationToken))
            return;
        await db.ScanDirectories.Where(row => row.RootId == directory.RootId && row.DirectoryKey == directory.DirectoryKey)
            .ExecuteDeleteAsync(cancellationToken);
        await transaction.CommitAsync(cancellationToken);
    }

    public async Task ResetPendingSamplesAsync(CancellationToken cancellationToken)
    {
        await using var db = Open();
        await db.Media.Where(row => row.Availability == LocationAvailability.Pending && row.SampleSince != null)
            .ExecuteUpdateAsync(update => update.SetProperty(row => row.SampleSince, (long?)null), cancellationToken);
    }

    public async Task<bool> ObserveAsync(Guid rootId, Guid sweep, string path, MediaType type,
        FileObservation observation, DateTimeOffset now, long stabilitySample, TimeSpan window,
        CancellationToken cancellationToken)
    {
        await using var db = Open();
        await using var transaction = await db.Database.BeginTransactionAsync(cancellationToken);
        if (!await IsCurrentAsync(db, rootId, sweep, cancellationToken))
            return false;

        var index = IndexIdentity(observation.Identity);
        var item = await db.Media.SingleOrDefaultAsync(row => row.IdentityIndex == index, cancellationToken);
        var unchangedSample = item is not null && item.Size == observation.Size &&
            item.ModifiedTicks == observation.ModifiedAt.UtcTicks &&
            string.Equals(RevealPath(item.Path), path, StringComparison.Ordinal);
        var availability = item?.Availability;
        if (item is null)
        {
            item = new LocalMedia
            {
                Id = Guid.NewGuid(),
                Identity = protection.Protect(observation.Identity),
                IdentityIndex = index,
                Lifecycle = LifecycleState.StabilityCheck
            };
            db.Media.Add(item);
        }

        var currentTime = now.ToUnixTimeMilliseconds();
        var sampleSince = item.SampleSince;
        var resetSample = !unchangedSample || sampleSince is null || sampleSince > stabilitySample;
        if (resetSample)
            item.SampleSince = stabilitySample;

        item.RootId = rootId;
        if (!unchangedSample)
            item.Path = protection.Protect(path);
        item.Type = type;
        item.Size = observation.Size;
        item.CreatedTicks = observation.CreatedAt.UtcTicks;
        item.ModifiedTicks = observation.ModifiedAt.UtcTicks;
        item.LastObservedAt = currentTime;
        item.LastSweep = sweep;
        item.LastError = null;

        var ready = observation.Size > 0 && unchangedSample && (availability == LocationAvailability.Available ||
            (!resetSample && stabilitySample - sampleSince!.Value >= window.TotalMilliseconds));
        item.Availability = ready ? LocationAvailability.Available : LocationAvailability.Pending;
        if (ready && (item.Version == 0 || availability != LocationAvailability.Available))
        {
            if (item.Version == 0)
            {
                item.Lifecycle = LifecycleState.AwaitingDecision;
                db.Captures.Add(new CaptureDecision { Id = item.Id, ReadyAt = currentTime });
            }
            Record(db, item, currentTime);
        }

        await db.SaveChangesAsync(cancellationToken);
        await transaction.CommitAsync(cancellationToken);
        return !ready;
    }

    public async Task<LocalMedia[]> UnseenAsync(Guid rootId, Guid sweep, CancellationToken cancellationToken,
        LocationAvailability? status = null)
    {
        await using var db = Open();
        return await db.Media.AsNoTracking().Where(row => row.RootId == rootId &&
            (status == null ? row.LastSweep != sweep : row.Availability != status))
            .OrderBy(row => row.Id).Take(64).ToArrayAsync(cancellationToken);
    }

    public async Task MarkUnseenAsync(Guid id, Guid rootId, Guid sweep, LocationAvailability availability,
        string reason, DateTimeOffset now, CancellationToken cancellationToken, bool rootUnavailable = false)
    {
        await using var db = Open();
        await using var transaction = await db.Database.BeginTransactionAsync(cancellationToken);
        if (!await IsCurrentAsync(db, rootId, sweep, cancellationToken))
            return;

        var item = await db.Media.SingleAsync(row => row.Id == id && row.RootId == rootId, cancellationToken);
        var previous = item.Availability;
        if (item.LastSweep != sweep || rootUnavailable)
        {
            item.LastSweep = sweep;
            item.LastError = reason;
            item.SampleSince = null;
            item.Availability = availability;
            if (item.Version > 0 && previous != availability)
                Record(db, item, now.ToUnixTimeMilliseconds());
            await db.SaveChangesAsync(cancellationToken);
        }
        await transaction.CommitAsync(cancellationToken);
    }

    public async Task FinishSweepAsync(Guid id, Guid sweep, DateTimeOffset now, string? failure,
        CancellationToken cancellationToken)
    {
        await using var db = Open();
        await using var transaction = await db.Database.BeginTransactionAsync(cancellationToken);
        var root = await db.WatchRoots.SingleAsync(row => row.Id == id, cancellationToken);
        if (!root.Enabled || root.Sweep != sweep)
            return;
        await db.ScanDirectories.Where(row => row.RootId == id).ExecuteDeleteAsync(cancellationToken);
        root.Sweep = null;
        root.LastError = failure;
        root.Attempts = failure is null ? 0 : Math.Min(root.Attempts + 1, 30);
        if (failure is null)
            root.LastCompletedAt = now.ToUnixTimeMilliseconds();
        await db.SaveChangesAsync(cancellationToken);
        await transaction.CommitAsync(cancellationToken);
    }

    public static string IndexIdentity(string identity) =>
        Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(identity)));

    private ScanDirectory NewDirectory(LocalWatchRoot root, string path)
    {
        var key = Convert.FromHexString(protection.Unprotect(root.CheckpointKey));
        try
        {
            var hash = HMACSHA256.HashData(key, Encoding.UTF8.GetBytes(path));
            return new ScanDirectory { RootId = root.Id, DirectoryKey = Convert.ToHexString(hash), Path = protection.Protect(path) };
        }
        finally { CryptographicOperations.ZeroMemory(key); }
    }

    private static Task<bool> IsCurrentAsync(MementoLocalDbContext db, Guid id, Guid sweep,
        CancellationToken cancellationToken) =>
        db.WatchRoots.AnyAsync(row => row.Id == id && row.Enabled && row.Sweep == sweep, cancellationToken);

    private static void Record(MementoLocalDbContext db, LocalMedia item, long now)
    {
        db.Outbox.Add(new ObservationOutbox
        {
            Id = Guid.NewGuid(),
            ItemId = item.Id,
            LocalVersion = ++item.Version,
            Size = item.Size,
            Type = item.Type,
            CreatedTicks = item.CreatedTicks,
            ModifiedTicks = item.ModifiedTicks,
            Availability = item.Availability,
            OccurredAt = now
        });
    }
}
