using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;

namespace Memento.Data.Migrations;

[DbContext(typeof(MementoLocalDbContext))]
[Migration("20261230090000_CaptureDecisions")]
public sealed class CaptureDecisions : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder) => migrationBuilder.Sql("""
        CREATE TABLE Captures (
            Id TEXT PRIMARY KEY NOT NULL REFERENCES Media(Id) ON DELETE RESTRICT,
            ReadyAt INTEGER NOT NULL, Presented INTEGER NOT NULL,
            Scope TEXT, Status TEXT NOT NULL, EventId TEXT, DecidedAt INTEGER,
            ExpiresAt INTEGER, Zone TEXT, ObservationVersion INTEGER NOT NULL, Sequence TEXT
        );
        CREATE INDEX IX_Captures_Scope_Status ON Captures(Scope, Status);
        """);

    protected override void Down(MigrationBuilder migrationBuilder) => migrationBuilder.DropTable("Captures");
}
