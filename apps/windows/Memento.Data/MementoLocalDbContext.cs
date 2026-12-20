using Microsoft.EntityFrameworkCore;

namespace Memento.Data;

/// <summary>
/// Phase 1 local SQLite database boundary.
/// Complete local schema (outbox/inbox, reconciliation checkpoints, encrypted fields)
/// is implemented in Phase 5 (WIN-002 / DB-002).
/// </summary>
public sealed class MementoLocalDbContext(DbContextOptions<MementoLocalDbContext> options)
    : DbContext(options)
{
}
