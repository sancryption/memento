using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;

namespace Memento.Data.Migrations;

[DbContext(typeof(MementoLocalDbContext))]
[Migration("20261222041000_WindowsCleanupJournal")]
public sealed class WindowsCleanupJournal : Migration
{
    private static readonly string[] PendingIndexColumns = ["Scope", "Acknowledged", "StartedAt"];

    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.CreateTable(
            name: "CleanupOperations",
            columns: table => new
            {
                Scope = table.Column<string>(type: "TEXT", nullable: false),
                Id = table.Column<Guid>(type: "TEXT", nullable: false),
                CommandHash = table.Column<string>(type: "TEXT", nullable: false),
                Command = table.Column<string>(type: "TEXT", nullable: false),
                StartedAt = table.Column<string>(type: "TEXT", nullable: false),
                Evidence = table.Column<byte[]>(type: "BLOB", nullable: true),
                Result = table.Column<string>(type: "TEXT", nullable: true),
                Acknowledged = table.Column<bool>(type: "INTEGER", nullable: false)
            },
            constraints: table => table.PrimaryKey("PK_CleanupOperations", row => new { row.Scope, row.Id }));
        migrationBuilder.CreateIndex(
            name: "IX_CleanupOperations_Scope_Acknowledged_StartedAt",
            table: "CleanupOperations",
            columns: PendingIndexColumns);
    }

    protected override void Down(MigrationBuilder migrationBuilder) =>
        migrationBuilder.DropTable("CleanupOperations");
}
