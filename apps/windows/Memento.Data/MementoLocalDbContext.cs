using Memento.Core.Abstractions;
using Memento.Core.Domain;
using Microsoft.EntityFrameworkCore;

namespace Memento.Data;

public sealed class MementoLocalDbContext(DbContextOptions<MementoLocalDbContext> options)
    : DbContext(options)
{
    public DbSet<LocalWatchRoot> WatchRoots => Set<LocalWatchRoot>();
    public DbSet<CaptureDecision> Captures => Set<CaptureDecision>();
    public DbSet<LocalMedia> Media => Set<LocalMedia>();
    public DbSet<ScanDirectory> ScanDirectories => Set<ScanDirectory>();
    public DbSet<ObservationOutbox> Outbox => Set<ObservationOutbox>();
    public DbSet<LocalSyncCheckpoint> SyncCheckpoints => Set<LocalSyncCheckpoint>();
    public DbSet<LocalSyncBinding> SyncBindings => Set<LocalSyncBinding>();
    public DbSet<LocalSyncEvent> Inbox => Set<LocalSyncEvent>();
    public DbSet<LocalCleanupOperation> CleanupOperations => Set<LocalCleanupOperation>();

    protected override void OnModelCreating(ModelBuilder model)
    {
        model.Entity<CaptureDecision>().HasIndex(x => new { x.Scope, x.Status });
        model.Entity<CaptureDecision>().HasOne<LocalMedia>().WithOne().HasForeignKey<CaptureDecision>(x => x.Id)
            .OnDelete(DeleteBehavior.Restrict);
        model.Entity<LocalMedia>().HasIndex(row => row.IdentityIndex).IsUnique();
        model.Entity<LocalMedia>().HasIndex(row => new { row.RootId, row.LastSweep, row.Id });
        model.Entity<LocalMedia>().HasOne<LocalWatchRoot>().WithMany().HasForeignKey(row => row.RootId)
            .OnDelete(DeleteBehavior.Restrict);
        model.Entity<ScanDirectory>().HasKey(row => new { row.RootId, row.DirectoryKey });
        model.Entity<ScanDirectory>().HasOne<LocalWatchRoot>().WithMany().HasForeignKey(row => row.RootId)
            .OnDelete(DeleteBehavior.Restrict);
        model.Entity<ObservationOutbox>().HasIndex(row => new { row.ItemId, row.LocalVersion }).IsUnique();
        model.Entity<ObservationOutbox>().HasOne<LocalMedia>().WithMany().HasForeignKey(row => row.ItemId)
            .OnDelete(DeleteBehavior.Restrict);
        model.Entity<LocalSyncCheckpoint>().HasKey(row => row.Scope);
        model.Entity<LocalSyncEvent>().HasKey(row => new { row.Scope, row.Id });
        model.Entity<LocalSyncEvent>().HasIndex(row => new { row.Scope, row.Sequence }).IsUnique();
        model.Entity<LocalCleanupOperation>().HasKey(row => new { row.Scope, row.Id });
        model.Entity<LocalCleanupOperation>().HasIndex(row => new { row.Scope, row.Acknowledged, row.StartedAt });
        model.Entity<LocalCleanupOperation>().Property(row => row.Stage).HasDefaultValue("CLAIMED");
    }
}

public sealed class LocalCleanupOperation
{
    public string Scope { get; set; } = "";
    public Guid Id { get; set; }
    public string CommandHash { get; set; } = "";
    public string Command { get; set; } = "";
    public string StartedAt { get; set; } = "";
    public byte[]? Evidence { get; set; }
    public string? Result { get; set; }
    public bool Acknowledged { get; set; }
    public string Stage { get; set; } = "CLAIMED";
    public string? CheckpointAt { get; set; }
    public byte[]? CheckpointEvidence { get; set; }
}

public sealed class LocalWatchRoot
{
    public Guid Id { get; set; }
    public byte[] Path { get; set; } = [];
    public byte[] Identity { get; set; } = [];
    public byte[] CheckpointKey { get; set; } = [];
    public bool Recursive { get; set; }
    public bool Enabled { get; set; }
    public bool Removed { get; set; }
    public Guid? Sweep { get; set; }
    public long? LastCompletedAt { get; set; }
    public string? LastError { get; set; }
    public int Attempts { get; set; }
}

public sealed class LocalMedia
{
    public Guid Id { get; set; }
    public Guid RootId { get; set; }
    public string IdentityIndex { get; set; } = "";
    public byte[] Identity { get; set; } = [];
    public byte[] Path { get; set; } = [];
    public MediaType Type { get; set; }
    public long Size { get; set; }
    public long CreatedTicks { get; set; }
    public long ModifiedTicks { get; set; }
    public long LastObservedAt { get; set; }
    public long? SampleSince { get; set; }
    public LocationAvailability Availability { get; set; }
    public LifecycleState Lifecycle { get; set; }
    public int Version { get; set; }
    public Guid LastSweep { get; set; }
    public string? LastError { get; set; }
}

public sealed class ScanDirectory
{
    public Guid RootId { get; set; }
    public string DirectoryKey { get; set; } = "";
    public byte[] Path { get; set; } = [];
}

public sealed class ObservationOutbox
{
    public Guid Id { get; set; }
    public Guid ItemId { get; set; }
    public int LocalVersion { get; set; }
    public MediaType Type { get; set; }
    public long Size { get; set; }
    public long CreatedTicks { get; set; }
    public long ModifiedTicks { get; set; }
    public long OccurredAt { get; set; }
    public LocationAvailability Availability { get; set; }
    public int Attempts { get; set; }
    public long? RetryAfter { get; set; }
    public string? LastError { get; set; }
    public string? AcceptedSequence { get; set; }
    public bool Terminal { get; set; }
}

public sealed class LocalSyncCheckpoint
{
    public string Scope { get; set; } = "";
    public string? Cursor { get; set; }
    public string? LastError { get; set; }
    public int Attempts { get; set; }
    public long? RetryAfter { get; set; }
}

public sealed class LocalSyncBinding
{
    public int Id { get; set; }
    public string Scope { get; set; } = "";
}

public sealed class LocalSyncEvent
{
    public string Scope { get; set; } = "";
    public Guid Id { get; set; }
    public long Sequence { get; set; }
    public string Metadata { get; set; } = "";
}
