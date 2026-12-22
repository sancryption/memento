using System.Globalization;
using System.Text.Json;
using Memento.Core.Abstractions;
using Memento.Data;
using Memento.Generated;
using Microsoft.EntityFrameworkCore;

namespace Memento.Agent;

internal sealed class WindowsCleanupJournal(DetectionStore store, ILocalSecretProtection protection)
{
    public async Task<bool> BeginAsync(string scope, VerifiedWindowsCleanupCommand verified,
        DateTimeOffset startedAt, CancellationToken cancellationToken)
    {
        if (startedAt >= verified.ExpiresAt)
            throw new IOException("CLEANUP_COMMAND_EXPIRED");
        var command = verified.Command;
        var id = Guid.ParseExact(command.commandId, "D");
        var hash = verified.Hash;
        var body = JsonSerializer.Serialize(command);
        var started = Timestamp(startedAt);
        await using var db = store.Open();
        var inserted = await db.Database.ExecuteSqlInterpolatedAsync($"""
            INSERT INTO "CleanupOperations" ("Scope","Id","CommandHash","Command","StartedAt","Acknowledged")
            VALUES ({scope},{id},{hash},{body},{started},0) ON CONFLICT ("Scope","Id") DO NOTHING
            """, cancellationToken);
        if (inserted != 0)
            return true;
        var existing = await db.CleanupOperations.SingleAsync(row => row.Scope == scope && row.Id == id, cancellationToken);
        if (existing.CommandHash != hash || existing.Command != body)
            throw new IOException("CLEANUP_COMMAND_CONFLICT");
        return false;
    }

    public async Task RecordResultAsync(string scope, DeviceCommandAcknowledgement result, string? evidence,
        CancellationToken cancellationToken)
    {
        var id = Guid.ParseExact(result.commandId, "D");
        await using var db = store.Open();
        var row = await db.CleanupOperations.AsNoTracking()
            .SingleAsync(entry => entry.Scope == scope && entry.Id == id, cancellationToken);
        var command = DecodeCommand(row);
        if (result.deviceId != command.deviceId || result.expectedVersion != command.expectedVersion ||
            result.executionStartedAt != row.StartedAt || !Guid.TryParseExact(result.resultEventId, "D", out _) ||
            (result.status == "SUCCEEDED"
                ? string.IsNullOrWhiteSpace(evidence) || !Guid.TryParseExact(result.receiptId, "D", out _) || result.failureReason is not null
                : result.status is not ("FAILED" or "CANCELLED") || result.receiptId is not null || result.failureReason is null))
            throw new IOException("INVALID_LOCAL_CLEANUP_RESULT");

        var body = JsonSerializer.Serialize(result);
        var boundEvidence = evidence is null ? null : JsonSerializer.Serialize(new { scope, result, evidence });
        var ciphertext = boundEvidence is null ? null : protection.Protect(boundEvidence);
        var changed = await db.CleanupOperations.Where(entry => entry.Scope == scope && entry.Id == id && entry.Result == null)
            .ExecuteUpdateAsync(update => update.SetProperty(entry => entry.Result, body)
                .SetProperty(entry => entry.Evidence, ciphertext), cancellationToken);
        if (changed == 0)
        {
            var prior = await db.CleanupOperations.AsNoTracking().SingleAsync(entry => entry.Scope == scope && entry.Id == id,
                cancellationToken);
            if (prior.Result != body || (prior.Evidence is null ? null : protection.Unprotect(prior.Evidence)) != boundEvidence)
                throw new IOException("CLEANUP_RESULT_CONFLICT");
        }
    }

    public async Task RecoverInterruptedAsync(string scope, DateTimeOffset now, CancellationToken cancellationToken)
    {
        // Only the agent that owns the process-wide instance lock may run recovery.
        await using var db = store.Open();
        var interrupted = await db.CleanupOperations.AsNoTracking()
            .Where(row => row.Scope == scope && row.Result == null).ToArrayAsync(cancellationToken);
        foreach (var row in interrupted)
        {
            var command = DecodeCommand(row);
            await RecordResultAsync(scope, new DeviceCommandAcknowledgement(command.commandId, command.deviceId,
                Guid.NewGuid().ToString("D"), "FAILED", Timestamp(now), command.expectedVersion,
                executionStartedAt: row.StartedAt, failureReason: "RESULT_UNCERTAIN"), null, cancellationToken);
        }
    }

    public async Task SendPendingAsync(string scope,
        Func<DeviceCommandAcknowledgement, CancellationToken, Task<DeviceCommandAcknowledgement>> send,
        CancellationToken cancellationToken)
    {
        await using var db = store.Open();
        var pending = await db.CleanupOperations.AsNoTracking()
            .Where(row => row.Scope == scope && !row.Acknowledged && row.Result != null)
            .OrderBy(row => row.StartedAt).ThenBy(row => row.Id).Take(10).ToArrayAsync(cancellationToken);
        foreach (var row in pending)
        {
            var result = JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(row.Result!)
                ?? throw new IOException("INVALID_LOCAL_CLEANUP_RESULT");
            var acknowledged = await send(result, cancellationToken);
            if (acknowledged != result)
                throw new IOException("INVALID_CLEANUP_ACKNOWLEDGEMENT");
            await db.CleanupOperations.Where(entry => entry.Scope == scope && entry.Id == row.Id && entry.Result == row.Result)
                .ExecuteUpdateAsync(update => update.SetProperty(entry => entry.Acknowledged, true), cancellationToken);
        }
    }

    internal static string Timestamp(DateTimeOffset instant) =>
        instant.ToUniversalTime().ToString("yyyy-MM-dd'T'HH:mm:ss.fff'Z'", CultureInfo.InvariantCulture);

    private static SignedDeviceCommandDto DecodeCommand(LocalCleanupOperation row) =>
        JsonSerializer.Deserialize<SignedDeviceCommandDto>(row.Command) ?? throw new IOException("INVALID_LOCAL_CLEANUP_COMMAND");
}
