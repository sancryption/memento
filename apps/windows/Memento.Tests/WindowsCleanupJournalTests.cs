using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using Memento.Agent;
using Memento.Data;
using Memento.Generated;
using Memento.Platform.Windows;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;
using Org.BouncyCastle.Crypto.Parameters;
using Xunit;

namespace Memento.Tests;

public sealed class WindowsCleanupJournalTests
{
    [Fact]
    public async Task InterruptedClaimCannotRunAgainAndRetriesTheSameSignedResult()
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"cleanup-journal-{Guid.NewGuid():N}"));
        var cancellation = CancellationToken.None;
        try
        {
            var path = Path.Combine(fixture.FullName, "cleanup.sqlite");
            var protection = new WindowsLocalProtection();
            var store = new DetectionStore(path, protection);
            await using (var original = store.Open())
                await original.GetService<IMigrator>().MigrateAsync("20261222040922_WindowsDetection", cancellation);
            await store.InitializeAsync(cancellation);
            var journal = new WindowsCleanupJournal(store, protection);
            var deviceId = Guid.NewGuid().ToString("D");
            var id = Guid.NewGuid().ToString("D");
            var now = DateTimeOffset.UtcNow;
            var command = NewCommand(id, deviceId, now);
            var key = new Ed25519PrivateKeyParameters(RandomNumberGenerator.GetBytes(32), 0);
            SignedDeviceCommandDto signed = Sign(command, key);
            var verified = Verify(signed, deviceId, key);
            Assert.Throws<IOException>(() => Verify(signed with { expectedObservationVersion = 6 }, deviceId, key));
            Assert.Throws<IOException>(() => VerifiedWindowsCleanupCommand.Verify(signed, Guid.NewGuid().ToString("D"),
                command.keyId, key.GeneratePublicKey()));
            await Assert.ThrowsAsync<IOException>(() => journal.BeginAsync("scope", verified, now.AddMinutes(16), cancellation));
            Assert.True(await journal.BeginAsync("scope", verified, now, cancellation));

            var restarted = new WindowsCleanupJournal(new DetectionStore(path, protection), protection);
            Assert.False(await restarted.BeginAsync("scope", verified, now, cancellation));
            await Assert.ThrowsAsync<IOException>(() =>
                restarted.BeginAsync("scope", Verify(Sign(command with { expectedVersion = 6 }, key), deviceId, key), now, cancellation));
            await restarted.RecoverInterruptedAsync("scope", now.AddSeconds(1), cancellation);
            await restarted.RecoverInterruptedAsync("scope", now.AddSeconds(2), cancellation);

            var origin = new Uri("https://example.invalid");
            var device = new DeviceCredential(origin.AbsoluteUri, origin.AbsoluteUri, Guid.NewGuid().ToString("D"),
                "fixture-device-key", PhaseFourSigning.Encode(RandomNumberGenerator.GetBytes(32)), "fixture-refresh",
                Guid.NewGuid().ToString("D"), DeviceId: deviceId);
            byte[]? firstBody = null;
            string? firstNonce = null;
            var attempts = 0;
            using var handler = new ResultHandler(async (request, token) =>
            {
                var body = await request.Content!.ReadAsByteArrayAsync(token);
                var nonce = request.Headers.GetValues("X-Memento-Nonce").Single();
                var result = JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(body)!;
                Assert.Equal("RESULT_UNCERTAIN", result.failureReason);
                Assert.Equal(WindowsCleanupJournal.Timestamp(now), result.executionStartedAt);
                Assert.Equal(result.resultEventId, request.Headers.GetValues("Idempotency-Key").Single());
                Assert.Equal($"/v1/devices/{deviceId}/commands/{id}/ack", request.RequestUri!.AbsolutePath);
                Assert.NotEmpty(request.Headers.GetValues("X-Memento-Signature"));
                if (++attempts == 1)
                {
                    firstBody = body;
                    firstNonce = nonce;
                    throw new HttpRequestException("offline test fixture");
                }
                Assert.Equal(firstBody, body);
                Assert.NotEqual(firstNonce, nonce);
                return new HttpResponseMessage(HttpStatusCode.OK)
                {
                    Content = new StringContent(JsonSerializer.Serialize(new { data = result }), Encoding.UTF8, "application/json")
                };
            });
            using var client = new PhaseFourClient(origin, origin, handler);
            Task SendAsync(string scope) => restarted.SendPendingAsync(scope,
                (result, token) => client.SendCleanupResultAsync(device, "fixture", result, token), cancellation);
            await SendAsync("another-scope");
            await Assert.ThrowsAsync<HttpRequestException>(() => SendAsync("scope"));
            await SendAsync("scope");
            await SendAsync("scope");
            Assert.Equal(2, attempts);

            var diagnostic = Sign(command with { commandId = Guid.NewGuid().ToString("D") }, key);
            Assert.True(await restarted.BeginAsync("scope", Verify(diagnostic, deviceId, key), now, cancellation));
            var diagnosticResult = new DeviceCommandAcknowledgement(diagnostic.commandId, deviceId,
                Guid.NewGuid().ToString("D"), "FAILED", WindowsCleanupJournal.Timestamp(now.AddSeconds(1)), 4,
                executionStartedAt: WindowsCleanupJournal.Timestamp(now), failureReason: "PLATFORM_ERROR");
            const string evidence = @"C:\synthetic\private-fixture.jpg";
            await restarted.RecordResultAsync("scope", diagnosticResult, evidence, cancellation);
            await restarted.RecordResultAsync("scope", diagnosticResult, evidence, cancellation);
            await Assert.ThrowsAsync<IOException>(() =>
                restarted.RecordResultAsync("scope", diagnosticResult, "changed evidence", cancellation));
            await using var db = store.Open();
            var stored = await db.CleanupOperations.SingleAsync(row => row.Id == Guid.Parse(diagnostic.commandId), cancellation);
            Assert.DoesNotContain("private-fixture.jpg", Encoding.UTF8.GetString(stored.Evidence!));
            using var decrypted = JsonDocument.Parse(protection.Unprotect(stored.Evidence!));
            Assert.Equal(evidence, decrypted.RootElement.GetProperty("evidence").GetString());
            Assert.Equal("scope", decrypted.RootElement.GetProperty("scope").GetString());
        }
        finally
        {
            Microsoft.Data.Sqlite.SqliteConnection.ClearAllPools();
            fixture.Delete(recursive: true);
        }
    }

    [Fact]
    public async Task UpgradesFromPreviousJournalMigrationAndRecoversEveryBoundarySafely()
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"cleanup-checkpoints-{Guid.NewGuid():N}"));
        var cancellation = CancellationToken.None;
        try
        {
            var path = Path.Combine(fixture.FullName, "checkpoints.sqlite");
            var protection = new WindowsLocalProtection();
            var store = new DetectionStore(path, protection);
            var deviceId = Guid.NewGuid().ToString("D");
            var now = DateTimeOffset.UtcNow;
            var key = new Ed25519PrivateKeyParameters(RandomNumberGenerator.GetBytes(32), 0);

            // Seed a legacy row at 20261222041000_WindowsCleanupJournal (no checkpoint columns yet).
            var legacyId = Guid.NewGuid();
            var legacyCommand = Sign(NewCommand(legacyId.ToString("D"), deviceId, now), key);
            await using (var prev = store.Open())
            {
                await prev.GetService<IMigrator>().MigrateAsync("20261222041000_WindowsCleanupJournal", cancellation);
                await prev.Database.ExecuteSqlInterpolatedAsync($"""
                    INSERT INTO "CleanupOperations" ("Scope","Id","CommandHash","Command","StartedAt","Acknowledged")
                    VALUES ({"scope"},{legacyId},{"legacy-hash"},{JsonSerializer.Serialize(legacyCommand)},{WindowsCleanupJournal.Timestamp(now)},0)
                    """, cancellation);
            }

            await store.InitializeAsync(cancellation);
            var journal = new WindowsCleanupJournal(store, protection);

            // Verify legacy row migrated cleanly with default Stage = CLAIMED.
            var legacyCheckpoint = await journal.ReadCheckpointAsync("scope", legacyId, cancellation);
            Assert.Equal(WindowsCleanupStage.Claimed, legacyCheckpoint.Stage);
            Assert.Null(legacyCheckpoint.CheckpointAt);
            Assert.Null(legacyCheckpoint.Evidence);

            var evidence = new WindowsCleanupCheckpointEvidence(
                RootPath: @"C:\synthetic\root",
                RootIdentity: "01:02:03",
                Recursive: true,
                OriginalPath: @"C:\synthetic\root\secret-photo.jpg",
                ExpectedIdentity: "01:02:04",
                ExpectedSize: 42,
                ExpectedCreatedTicks: now.UtcTicks,
                ExpectedModifiedTicks: now.UtcTicks,
                StagingDirectory: @"C:\synthetic\root\.memento-cleanup-stage",
                StagePath: @"C:\synthetic\root\.memento-cleanup-stage\payload",
                RecyclePath: @"C:\$Recycle.Bin\S-1-5-21-0\$RABCDEF.jpg",
                RecycleVerified: true,
                ReceiptId: Guid.NewGuid().ToString("D"));

            // 1. Transition enforcement + idempotency + DPAPI encryption of sensitive checkpoint evidence.
            var stagingOkId = Guid.NewGuid();
            await journal.BeginAsync("scope", Verify(Sign(NewCommand(stagingOkId.ToString("D"), deviceId, now), key), deviceId, key), now, cancellation);
            await Assert.ThrowsAsync<IOException>(() =>
                journal.AdvanceCheckpointAsync("scope", stagingOkId, WindowsCleanupStage.UnlinkCompleted, evidence, now, cancellation));
            await journal.AdvanceCheckpointAsync("scope", stagingOkId, WindowsCleanupStage.StagingPreparing, evidence, now, cancellation);
            await journal.AdvanceCheckpointAsync("scope", stagingOkId, WindowsCleanupStage.StagingPreparing, evidence, now, cancellation);
            await Assert.ThrowsAsync<IOException>(() =>
                journal.AdvanceCheckpointAsync("scope", stagingOkId, WindowsCleanupStage.StagingPreparing,
                    evidence with { OriginalPath = @"C:\synthetic\other.jpg" }, now, cancellation));
            await using (var db = store.Open())
            {
                var row = await db.CleanupOperations.SingleAsync(r => r.Id == stagingOkId, cancellation);
                Assert.DoesNotContain("secret-photo.jpg", Encoding.UTF8.GetString(row.CheckpointEvidence!));
            }

            // 2. STAGED with intact original + cleanable staging -> STAGING_INTERRUPTED.
            var stagedId = Guid.NewGuid();
            await journal.BeginAsync("scope", Verify(Sign(NewCommand(stagedId.ToString("D"), deviceId, now), key), deviceId, key), now, cancellation);
            await journal.AdvanceCheckpointAsync("scope", stagedId, WindowsCleanupStage.StagingPreparing, evidence, now, cancellation);
            await journal.AdvanceCheckpointAsync("scope", stagedId, WindowsCleanupStage.Staged, evidence, now, cancellation);

            // 3. SHELL_STARTING -> NEVER retry, always RESULT_UNCERTAIN.
            var shellId = Guid.NewGuid();
            await journal.BeginAsync("scope", Verify(Sign(NewCommand(shellId.ToString("D"), deviceId, now), key), deviceId, key), now, cancellation);
            await journal.AdvanceCheckpointAsync("scope", shellId, WindowsCleanupStage.StagingPreparing, evidence, now, cancellation);
            await journal.AdvanceCheckpointAsync("scope", shellId, WindowsCleanupStage.Staged, evidence, now, cancellation);
            await journal.AdvanceCheckpointAsync("scope", shellId, WindowsCleanupStage.ShellStarting, evidence, now, cancellation);

            // 4. RECYCLED_VERIFIED with original ALREADY missing and recycle verified (links==1) -> deterministic SUCCEEDED.
            var completedRecycleId = Guid.NewGuid();
            await journal.BeginAsync("done-recycle", Verify(Sign(NewCommand(completedRecycleId.ToString("D"), deviceId, now), key), deviceId, key), now, cancellation);
            await journal.AdvanceCheckpointAsync("done-recycle", completedRecycleId, WindowsCleanupStage.StagingPreparing, evidence, now, cancellation);
            await journal.AdvanceCheckpointAsync("done-recycle", completedRecycleId, WindowsCleanupStage.Staged, evidence, now, cancellation);
            await journal.AdvanceCheckpointAsync("done-recycle", completedRecycleId, WindowsCleanupStage.ShellStarting, evidence, now, cancellation);
            await journal.AdvanceCheckpointAsync("done-recycle", completedRecycleId, WindowsCleanupStage.RecycledVerified, evidence, now, cancellation);

            // 5. UNLINK_PREPARING while original STILL exists (links==2) -> fail closed RESULT_UNCERTAIN (never auto-unlink!).
            var pendingUnlinkId = Guid.NewGuid();
            await journal.BeginAsync("pending-unlink", Verify(Sign(NewCommand(pendingUnlinkId.ToString("D"), deviceId, now), key), deviceId, key), now, cancellation);
            await journal.AdvanceCheckpointAsync("pending-unlink", pendingUnlinkId, WindowsCleanupStage.StagingPreparing, evidence, now, cancellation);
            await journal.AdvanceCheckpointAsync("pending-unlink", pendingUnlinkId, WindowsCleanupStage.Staged, evidence, now, cancellation);
            await journal.AdvanceCheckpointAsync("pending-unlink", pendingUnlinkId, WindowsCleanupStage.ShellStarting, evidence, now, cancellation);
            await journal.AdvanceCheckpointAsync("pending-unlink", pendingUnlinkId, WindowsCleanupStage.RecycledVerified, evidence, now, cancellation);
            await journal.AdvanceCheckpointAsync("pending-unlink", pendingUnlinkId, WindowsCleanupStage.UnlinkPreparing, evidence, now, cancellation);

            // 6. RESTORE_PREPARING where original matches (links==1) and recycle missing -> deterministic RESTORE_COMPLETED.
            var restoreDoneId = Guid.NewGuid();
            await journal.BeginAsync("done-restore", Verify(Sign(NewCommand(restoreDoneId.ToString("D"), deviceId, now), key), deviceId, key), now, cancellation);
            await journal.RecordResultAsync("done-restore", new DeviceCommandAcknowledgement(restoreDoneId.ToString("D"), deviceId,
                Guid.NewGuid().ToString("D"), "SUCCEEDED", WindowsCleanupJournal.Timestamp(now), 4,
                receiptId: evidence.ReceiptId, executionStartedAt: WindowsCleanupJournal.Timestamp(now)), evidence.RecyclePath, cancellation);
            await journal.AdvanceCheckpointAsync("done-restore", restoreDoneId, WindowsCleanupStage.RestorePreparing, evidence, now, cancellation);

            // 7. RESTORE_PREPARING where destination occupied/mismatched -> RESULT_UNCERTAIN.
            var restoreBlockedId = Guid.NewGuid();
            await journal.BeginAsync("blocked-restore", Verify(Sign(NewCommand(restoreBlockedId.ToString("D"), deviceId, now), key), deviceId, key), now, cancellation);
            await journal.RecordResultAsync("blocked-restore", new DeviceCommandAcknowledgement(restoreBlockedId.ToString("D"), deviceId,
                Guid.NewGuid().ToString("D"), "SUCCEEDED", WindowsCleanupJournal.Timestamp(now), 4,
                receiptId: evidence.ReceiptId, executionStartedAt: WindowsCleanupJournal.Timestamp(now)), evidence.RecyclePath, cancellation);
            await journal.AdvanceCheckpointAsync("blocked-restore", restoreBlockedId, WindowsCleanupStage.RestorePreparing, evidence, now, cancellation);

            var probe = new FakeRecoveryProbe(
                originalMatches: (_, links) => links == 1,
                isOriginalMissing: _ => false,
                recycleMatches: (_, _, _) => false,
                isRecycleMissing: (_, _) => false,
                cleanupStaging: (_, _, _, _) => true);

            await journal.RecoverInterruptedAsync("scope", now.AddSeconds(5), probe, cancellation);
            await journal.RecoverInterruptedAsync("pending-unlink", now.AddSeconds(5), probe, cancellation);
            await journal.RecoverInterruptedAsync("blocked-restore", now.AddSeconds(5), probe, cancellation);
            await journal.RecoverInterruptedAsync("done-recycle", now.AddSeconds(5), new FakeRecoveryProbe(
                originalMatches: (_, _) => false,
                isOriginalMissing: _ => true,
                recycleMatches: (_, _, links) => links == 1,
                isRecycleMissing: (_, _) => false,
                cleanupStaging: (_, _, _, _) => true), cancellation);
            await journal.RecoverInterruptedAsync("done-restore", now.AddSeconds(5), new FakeRecoveryProbe(
                originalMatches: (_, links) => links == 1,
                isOriginalMissing: _ => false,
                recycleMatches: (_, _, _) => false,
                isRecycleMissing: (_, _) => true,
                cleanupStaging: (_, _, _, _) => true), cancellation);

            await using (var db = store.Open())
            {
                var legacyResult = JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(
                    (await db.CleanupOperations.SingleAsync(r => r.Id == legacyId, cancellation)).Result!)!;
                Assert.Equal("RESULT_UNCERTAIN", legacyResult.failureReason);

                var stagingOkResult = JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(
                    (await db.CleanupOperations.SingleAsync(r => r.Id == stagingOkId, cancellation)).Result!)!;
                Assert.Equal("STAGING_INTERRUPTED", stagingOkResult.failureReason);

                var stagedResult = JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(
                    (await db.CleanupOperations.SingleAsync(r => r.Id == stagedId, cancellation)).Result!)!;
                Assert.Equal("STAGING_INTERRUPTED", stagedResult.failureReason);

                var shellResult = JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(
                    (await db.CleanupOperations.SingleAsync(r => r.Id == shellId, cancellation)).Result!)!;
                Assert.Equal("RESULT_UNCERTAIN", shellResult.failureReason);

                var completedRow = await db.CleanupOperations.SingleAsync(r => r.Id == completedRecycleId, cancellation);
                var completedResult = JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(completedRow.Result!)!;
                Assert.Equal("SUCCEEDED", completedResult.status);
                Assert.Equal(evidence.ReceiptId, completedResult.receiptId);
                Assert.Equal(WindowsCleanupStage.Completed, completedRow.Stage);

                var pendingUnlinkRow = await db.CleanupOperations.SingleAsync(r => r.Id == pendingUnlinkId, cancellation);
                var pendingUnlinkResult = JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(pendingUnlinkRow.Result!)!;
                Assert.Equal("RESULT_UNCERTAIN", pendingUnlinkResult.failureReason);
                Assert.Equal(WindowsCleanupStage.ResultUncertain, pendingUnlinkRow.Stage);

                Assert.Equal(WindowsCleanupStage.RestoreCompleted,
                    (await db.CleanupOperations.SingleAsync(r => r.Id == restoreDoneId, cancellation)).Stage);
                Assert.Equal(WindowsCleanupStage.ResultUncertain,
                    (await db.CleanupOperations.SingleAsync(r => r.Id == restoreBlockedId, cancellation)).Stage);
            }
        }
        finally
        {
            Microsoft.Data.Sqlite.SqliteConnection.ClearAllPools();
            fixture.Delete(recursive: true);
        }
    }

    private static SignedDeviceCommandDto NewCommand(string id, string deviceId, DateTimeOffset now) =>
        new(id, deviceId, Guid.NewGuid().ToString("D"), Guid.NewGuid().ToString("D"), 4, "TRASH",
            WindowsCleanupJournal.Timestamp(now.AddMinutes(15)), "fixture-command-key", "fixture-signature", "DELIVERED", 5);

    private static SignedDeviceCommandDto Sign(SignedDeviceCommandDto intent, Ed25519PrivateKeyParameters key)
    {
        var bytes = Encoding.UTF8.GetBytes(FormattableString.Invariant(
            $"memento-windows-cleanup-command-v1\n{intent.commandId}\n{intent.deviceId}\n{intent.confirmationId}\n{intent.itemId}\n{intent.expectedVersion}\n{intent.expectedObservationVersion}\n{intent.type}\n{intent.expiresAt}\n{intent.keyId}"));
        return intent with { signature = PhaseFourSigning.Encode(PhaseFourSigning.Sign(key, bytes)) };
    }

    private static VerifiedWindowsCleanupCommand Verify(SignedDeviceCommandDto signed, string deviceId, Ed25519PrivateKeyParameters key) =>
        VerifiedWindowsCleanupCommand.Verify(signed, deviceId, signed.keyId, key.GeneratePublicKey());

    private sealed class FakeRecoveryProbe(
        Func<WindowsCleanupTarget, uint, bool> originalMatches,
        Func<WindowsCleanupTarget, bool> isOriginalMissing,
        Func<WindowsCleanupTarget, string, uint, bool> recycleMatches,
        Func<WindowsCleanupTarget, string, bool> isRecycleMissing,
        Func<string, string, Guid, WindowsCleanupTarget?, bool> cleanupStaging) : IWindowsCleanupRecoveryProbe
    {
        public bool OriginalMatches(WindowsCleanupTarget target, uint expectedLinks) => originalMatches(target, expectedLinks);
        public bool IsOriginalMissing(WindowsCleanupTarget target) => isOriginalMissing(target);
        public bool RecycleMatches(WindowsCleanupTarget target, string recyclePath, uint expectedLinks) =>
            recycleMatches(target, recyclePath, expectedLinks);
        public bool IsRecycleMissing(WindowsCleanupTarget target, string recyclePath) => isRecycleMissing(target, recyclePath);
        public bool TryCleanupOrphanedStaging(string root, string rootIdentity, Guid operationId, WindowsCleanupTarget? target) =>
            cleanupStaging(root, rootIdentity, operationId, target);
    }

    private sealed class ResultHandler(Func<HttpRequestMessage, CancellationToken, Task<HttpResponseMessage>> send)
        : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken) =>
            send(request, cancellationToken);
    }
}
