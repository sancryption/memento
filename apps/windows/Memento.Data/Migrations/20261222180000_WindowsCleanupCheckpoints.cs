using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;

namespace Memento.Data.Migrations;

[DbContext(typeof(MementoLocalDbContext))]
[Migration("20261222180000_WindowsCleanupCheckpoints")]
public sealed class WindowsCleanupCheckpoints : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.AddColumn<string>(
            name: "Stage",
            table: "CleanupOperations",
            type: "TEXT",
            nullable: false,
            defaultValue: "CLAIMED");
        migrationBuilder.AddColumn<string>(
            name: "CheckpointAt",
            table: "CleanupOperations",
            type: "TEXT",
            nullable: true);
        migrationBuilder.AddColumn<byte[]>(
            name: "CheckpointEvidence",
            table: "CleanupOperations",
            type: "BLOB",
            nullable: true);
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropColumn(name: "CheckpointEvidence", table: "CleanupOperations");
        migrationBuilder.DropColumn(name: "CheckpointAt", table: "CleanupOperations");
        migrationBuilder.DropColumn(name: "Stage", table: "CleanupOperations");
    }
}
