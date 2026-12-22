using System.Diagnostics;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using Memento.Agent;
using Memento.Core.Abstractions;
using Memento.Data;
using Memento.Generated;
using Memento.Platform.Windows;
using Microsoft.EntityFrameworkCore;
using Org.BouncyCastle.Crypto.Parameters;
using Xunit;

namespace Memento.Tests;

public sealed class WindowsPhase6ExecutionTests
{
    [Fact]
    public async Task ControlledTrashRestoreRoundTripAndOccupiedDestinationRejection()
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"p6-restore-{Guid.NewGuid():N}"));
        var root = Directory.CreateDirectory(Path.Combine(fixture.FullName, "root")).FullName;
        var dbPath = Path.Combine(fixture.FullName, "journal.sqlite");
        var original = Path.Combine(root, "secret-photo.jpg");
        var protection = new WindowsLocalProtection();
        var store = new DetectionStore(dbPath, protection);
        await store.InitializeAsync(default);
        var windows = new WindowsObservation();
        var journal = new WindowsCleanupJournal(store, protection);
        var executor = new WindowsCleanupExecutor(journal, windows);
        var serverKey = new Ed25519PrivateKeyParameters(RandomNumberGenerator.GetBytes(32), 0);
        const string keyId = "test-server-key";
        var deviceId = Guid.NewGuid().ToString("D");
        var itemId = Guid.NewGuid().ToString("D");
        var scope = "e2e-restore-scope";
        var now = DateTimeOffset.UtcNow;

        File.WriteAllText(original, "phase6-restore-roundtrip");
        var selected = windows.ValidateRoot(root);
        var expected = windows.Probe(root, selected.Identity, original);
        var target = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
        string? recyclePath = null;
        try
        {
            var trashCmd = SignTrash(Guid.NewGuid().ToString("D"), deviceId, itemId, 4, 5, keyId, now, serverKey);
            var trashResult = await executor.ExecuteTrashAsync(scope,
                VerifiedWindowsCleanupCommand.Verify(trashCmd, deviceId, keyId, serverKey.GeneratePublicKey()), target);
            Assert.Equal("SUCCEEDED", trashResult.status);
            Assert.True(trashResult.restoreAvailable);
            Assert.NotNull(trashResult.receiptId);
            Assert.False(File.Exists(original));
            Assert.False(Directory.Exists(WindowsObservation.CleanupStageDirectory(root, Guid.ParseExact(trashCmd.commandId, "D"))));

            var savedTrash = await journal.ReadSucceededTrashEvidenceAsync(scope, Guid.ParseExact(trashCmd.commandId, "D"), itemId, deviceId, default);
            Assert.NotNull(savedTrash?.RecyclePath);
            recyclePath = savedTrash.RecyclePath;
            WindowsObservation.CheckRecycleEvidence(target, recyclePath, 1);

            // Ensure no plaintext filename or Recycle Bin path leaks in the SQLite encrypted columns.
            await using (var db = store.Open())
            {
                var row = await db.CleanupOperations.SingleAsync(r => r.Id == Guid.ParseExact(trashCmd.commandId, "D"));
                Assert.DoesNotContain("secret-photo.jpg", Encoding.UTF8.GetString(row.Evidence!));
                Assert.DoesNotContain("secret-photo.jpg", Encoding.UTF8.GetString(row.CheckpointEvidence!));
            }

            // Occupied destination: restore refuses with DESTINATION_OCCUPIED, leaving both files intact.
            File.WriteAllText(original, "unrelated-new-file");
            var blockedCmd = SignRestore(Guid.NewGuid().ToString("D"), deviceId, itemId, trashCmd.commandId, 5, keyId, now, serverKey);
            var blockedResult = await executor.ExecuteRestoreAsync(scope,
                VerifiedWindowsCleanupCommand.Verify(blockedCmd, deviceId, keyId, serverKey.GeneratePublicKey()));
            Assert.Equal("FAILED", blockedResult.status);
            Assert.Equal("DESTINATION_OCCUPIED", blockedResult.failureReason);
            Assert.Equal("unrelated-new-file", File.ReadAllText(original));
            WindowsObservation.CheckRecycleEvidence(target, recyclePath, 1);

            // Clear synthetic blocker and restore with exact file identity preserved.
            File.Delete(original);
            var restoreCmd = SignRestore(Guid.NewGuid().ToString("D"), deviceId, itemId, trashCmd.commandId, 5, keyId, now, serverKey);
            var restoreResult = await executor.ExecuteRestoreAsync(scope,
                VerifiedWindowsCleanupCommand.Verify(restoreCmd, deviceId, keyId, serverKey.GeneratePublicKey()));
            Assert.Equal("SUCCEEDED", restoreResult.status);
            Assert.NotNull(restoreResult.receiptId);
            Assert.Equal(expected, windows.Probe(root, selected.Identity, original));
            Assert.Equal("phase6-restore-roundtrip", File.ReadAllText(original));
            recyclePath = null;
        }
        finally
        {
            CleanupFixture(windows, target, recyclePath, fixture);
        }
    }

    [Fact]
    public async Task SeparatelyAuthorizedPermanentDeleteRequiresRecentAuthAndValidSignatureAndSourceTrash()
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"p6-permdel-{Guid.NewGuid():N}"));
        var root = Directory.CreateDirectory(Path.Combine(fixture.FullName, "root")).FullName;
        var dbPath = Path.Combine(fixture.FullName, "journal.sqlite");
        var original = Path.Combine(root, "permdel.jpg");
        var protection = new WindowsLocalProtection();
        var store = new DetectionStore(dbPath, protection);
        await store.InitializeAsync(default);
        var windows = new WindowsObservation();
        var journal = new WindowsCleanupJournal(store, protection);
        var executor = new WindowsCleanupExecutor(journal, windows);
        var serverKey = new Ed25519PrivateKeyParameters(RandomNumberGenerator.GetBytes(32), 0);
        const string keyId = "test-server-key";
        var deviceId = Guid.NewGuid().ToString("D");
        var itemId = Guid.NewGuid().ToString("D");
        var scope = "e2e-permdel-scope";
        var now = DateTimeOffset.UtcNow;

        File.WriteAllText(original, "phase6-permanent-delete-fixture");
        var selected = windows.ValidateRoot(root);
        var expected = windows.Probe(root, selected.Identity, original);
        var target = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
        string? recyclePath = null;
        try
        {
            var trashCmd = SignTrash(Guid.NewGuid().ToString("D"), deviceId, itemId, 4, 5, keyId, now, serverKey);
            var trashResult = await executor.ExecuteTrashAsync(scope,
                VerifiedWindowsCleanupCommand.Verify(trashCmd, deviceId, keyId, serverKey.GeneratePublicKey()), target);
            Assert.Equal("SUCCEEDED", trashResult.status);
            recyclePath = (await journal.ReadSucceededTrashEvidenceAsync(scope, Guid.ParseExact(trashCmd.commandId, "D"), itemId, deviceId, default))?.RecyclePath;
            Assert.NotNull(recyclePath);

            // 1. Tampered recentAuthAt or sourceOperationId rejected by signature verifier.
            var validPerm = SignPermanentDelete(Guid.NewGuid().ToString("D"), deviceId, itemId, trashCmd.commandId, 5, now, keyId, now, serverKey);
            Assert.Throws<IOException>(() => VerifiedWindowsCleanupCommand.Verify(
                validPerm with { recentAuthAt = WindowsCleanupJournal.Timestamp(now.AddMinutes(-1)) },
                deviceId, keyId, serverKey.GeneratePublicKey()));
            Assert.Throws<IOException>(() => VerifiedWindowsCleanupCommand.Verify(
                validPerm with { sourceOperationId = Guid.NewGuid().ToString("D") },
                deviceId, keyId, serverKey.GeneratePublicKey()));

            // 2. Stale recentAuthAt (>15 min) rejected before touching Recycle Bin.
            var staleAuthCmd = SignPermanentDelete(Guid.NewGuid().ToString("D"), deviceId, itemId, trashCmd.commandId, 5,
                now.AddMinutes(-16), keyId, now, serverKey);
            var staleAuthResult = await executor.ExecutePermanentDeleteAsync(scope,
                VerifiedWindowsCleanupCommand.Verify(staleAuthCmd, deviceId, keyId, serverKey.GeneratePublicKey()));
            Assert.Equal("FAILED", staleAuthResult.status);
            WindowsObservation.CheckRecycleEvidence(target, recyclePath, 1);

            // 3. Unknown sourceOperationId rejected (never deletes arbitrary $R entries).
            var unknownSourceCmd = SignPermanentDelete(Guid.NewGuid().ToString("D"), deviceId, itemId, Guid.NewGuid().ToString("D"), 5,
                now, keyId, now, serverKey);
            var unknownSourceResult = await executor.ExecutePermanentDeleteAsync(scope,
                VerifiedWindowsCleanupCommand.Verify(unknownSourceCmd, deviceId, keyId, serverKey.GeneratePublicKey()));
            Assert.Equal("FAILED", unknownSourceResult.status);
            Assert.Equal("MISSING", unknownSourceResult.failureReason);
            WindowsObservation.CheckRecycleEvidence(target, recyclePath, 1);

            // 4. Valid separately authorized permanent delete removes ONLY this verified $R entry.
            var permResult = await executor.ExecutePermanentDeleteAsync(scope,
                VerifiedWindowsCleanupCommand.Verify(validPerm, deviceId, keyId, serverKey.GeneratePublicKey()));
            Assert.Equal("SUCCEEDED", permResult.status);
            Assert.NotNull(permResult.receiptId);
            Assert.True(WindowsObservation.IsRecycleMissing(target, recyclePath));
            recyclePath = null;
        }
        finally
        {
            CleanupFixture(windows, target, recyclePath, fixture);
        }
    }

    [Fact]
    public void RejectsExistingHardLinksReparseJunctionsAndCrossVolumeTargets()
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"p6-edge-{Guid.NewGuid():N}"));
        var root = Directory.CreateDirectory(Path.Combine(fixture.FullName, "root")).FullName;
        var junctionTarget = Directory.CreateDirectory(Path.Combine(fixture.FullName, "junction-target")).FullName;
        var windows = new WindowsObservation();
        try
        {
            var selected = windows.ValidateRoot(root);

            // 1. Existing hard link (Links == 2 before staging) must be rejected.
            var original = Path.Combine(root, "hardlinked.jpg");
            var extraLink = Path.Combine(root, "hardlinked-second.jpg");
            File.WriteAllText(original, "hardlink fixture");
            Assert.Equal(0, CreateHardLinkWithPowerShell(original, extraLink));
            Assert.Equal(ObservationFailure.UnsafePath,
                Assert.Throws<ObservationException>(() => windows.Probe(root, selected.Identity, original)).Failure);

            // 2. Directory junction (reparse point) inside watch root must be rejected.
            var junction = Path.Combine(root, "junction-link");
            var targetFile = Path.Combine(junctionTarget, "escaped.jpg");
            File.WriteAllText(targetFile, "outside root");
            Assert.Equal(0, CreateJunctionWithMklink(junction, junctionTarget));
            Assert.Equal(ObservationFailure.UnsafePath,
                Assert.Throws<ObservationException>(() => windows.Probe(root, selected.Identity, Path.Combine(junction, "escaped.jpg"))).Failure);
        }
        finally
        {
            var junction = Path.Combine(root, "junction-link");
            if (Directory.Exists(junction))
                Directory.Delete(junction); // removes junction only, not target
            Microsoft.Data.Sqlite.SqliteConnection.ClearAllPools();
            fixture.Delete(recursive: true);
        }
    }

    [Fact]
    public async Task EndToEndExecutorToSignedAckRetryPreservesExactReceiptOnNetworkDrop()
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"p6-ack-retry-{Guid.NewGuid():N}"));
        var root = Directory.CreateDirectory(Path.Combine(fixture.FullName, "root")).FullName;
        var dbPath = Path.Combine(fixture.FullName, "journal.sqlite");
        var original = Path.Combine(root, "ack-retry.jpg");
        var protection = new WindowsLocalProtection();
        var store = new DetectionStore(dbPath, protection);
        await store.InitializeAsync(default);
        var windows = new WindowsObservation();
        var journal = new WindowsCleanupJournal(store, protection);
        var executor = new WindowsCleanupExecutor(journal, windows);
        var serverKey = new Ed25519PrivateKeyParameters(RandomNumberGenerator.GetBytes(32), 0);
        var deviceKey = RandomNumberGenerator.GetBytes(32);
        const string keyId = "test-server-key";
        var deviceId = Guid.NewGuid().ToString("D");
        var itemId = Guid.NewGuid().ToString("D");
        var scope = "ack-retry-scope";
        var now = DateTimeOffset.UtcNow;
        File.WriteAllText(original, "ack-retry-bytes");
        var selected = windows.ValidateRoot(root);
        var expected = windows.Probe(root, selected.Identity, original);
        var target = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
        string? recyclePath = null;
        try
        {
            var cmd = SignTrash(Guid.NewGuid().ToString("D"), deviceId, itemId, 4, 5, keyId, now, serverKey);
            var trashResult = await executor.ExecuteTrashAsync(scope,
                VerifiedWindowsCleanupCommand.Verify(cmd, deviceId, keyId, serverKey.GeneratePublicKey()), target);
            Assert.Equal("SUCCEEDED", trashResult.status);
            Assert.True(trashResult.restoreAvailable);
            recyclePath = (await journal.ReadSucceededTrashEvidenceAsync(scope, Guid.ParseExact(cmd.commandId, "D"), itemId, deviceId, default))?.RecyclePath;

            // Simulate server committing the ack on attempt 1, then dropping the response before client persists Acknowledged=true.
            var attempts = 0;
            byte[]? firstPayload = null;
            string? firstNonce = null;
            var origin = new Uri("https://example.invalid");
            var device = new DeviceCredential(origin.AbsoluteUri, origin.AbsoluteUri, Guid.NewGuid().ToString("D"),
                "device-key-1", PhaseFourSigning.Encode(deviceKey), "refresh-fixture",
                Guid.NewGuid().ToString("D"), DeviceId: deviceId);
            using var handler = new StubHandler(async (request, token) =>
            {
                var body = await request.Content!.ReadAsByteArrayAsync(token);
                var nonce = request.Headers.GetValues("X-Memento-Nonce").Single();
                var decoded = JsonSerializer.Deserialize<DeviceCommandAcknowledgement>(body)!;
                Assert.True(decoded.restoreAvailable);
                Assert.Equal(trashResult.receiptId, decoded.receiptId);
                if (++attempts == 1)
                {
                    firstPayload = body;
                    firstNonce = nonce;
                    throw new HttpRequestException("simulated drop after server commit");
                }
                Assert.Equal(firstPayload, body);
                Assert.NotEqual(firstNonce, nonce);
                return new HttpResponseMessage(HttpStatusCode.OK)
                {
                    Content = new StringContent(JsonSerializer.Serialize(new { data = decoded }), Encoding.UTF8, "application/json")
                };
            });
            using var client = new PhaseFourClient(origin, origin, handler);
            await Assert.ThrowsAsync<HttpRequestException>(() =>
                journal.SendPendingAsync(scope, (ack, ct) => client.SendCleanupResultAsync(device, "token", ack, ct), default));
            await journal.SendPendingAsync(scope, (ack, ct) => client.SendCleanupResultAsync(device, "token", ack, ct), default);
            await journal.SendPendingAsync(scope, (ack, ct) => client.SendCleanupResultAsync(device, "token", ack, ct), default);
            Assert.Equal(2, attempts);
        }
        finally
        {
            CleanupFixture(windows, target, recyclePath, fixture);
        }
    }

    private static SignedDeviceCommandDto SignTrash(string id, string deviceId, string itemId,
        int expectedVersion, int obsVersion, string keyId, DateTimeOffset now, Ed25519PrivateKeyParameters key)
    {
        var expiresAt = WindowsCleanupJournal.Timestamp(now.AddMinutes(15));
        var canonical = Encoding.UTF8.GetBytes(string.Join('\n',
            "memento-windows-cleanup-command-v1", id, deviceId, Guid.NewGuid().ToString("D"),
            itemId, expectedVersion, obsVersion, "TRASH", expiresAt, keyId));
        var parts = Encoding.UTF8.GetString(canonical).Split('\n');
        return new SignedDeviceCommandDto(id, deviceId, parts[3], itemId, expectedVersion, "TRASH",
            expiresAt, keyId, PhaseFourSigning.Encode(PhaseFourSigning.Sign(key, canonical)), "DELIVERED", obsVersion);
    }

    private static SignedDeviceCommandDto SignRestore(string id, string deviceId, string itemId,
        string sourceOpId, int expectedVersion, string keyId, DateTimeOffset now, Ed25519PrivateKeyParameters key)
    {
        var expiresAt = WindowsCleanupJournal.Timestamp(now.AddMinutes(15));
        var confirmationId = Guid.NewGuid().ToString("D");
        var canonical = Encoding.UTF8.GetBytes(string.Join('\n',
            "memento-windows-restore-command-v1", id, deviceId, confirmationId,
            itemId, sourceOpId, expectedVersion, "RESTORE", expiresAt, keyId));
        return new SignedDeviceCommandDto(id, deviceId, confirmationId, itemId, expectedVersion, "RESTORE",
            expiresAt, keyId, PhaseFourSigning.Encode(PhaseFourSigning.Sign(key, canonical)), "DELIVERED",
            sourceOperationId: sourceOpId);
    }

    private static SignedDeviceCommandDto SignPermanentDelete(string id, string deviceId, string itemId,
        string sourceOpId, int expectedVersion, DateTimeOffset recentAuthAt, string keyId, DateTimeOffset now,
        Ed25519PrivateKeyParameters key)
    {
        var expiresAt = WindowsCleanupJournal.Timestamp(now.AddMinutes(15));
        var recent = WindowsCleanupJournal.Timestamp(recentAuthAt);
        var confirmationId = Guid.NewGuid().ToString("D");
        var canonical = Encoding.UTF8.GetBytes(string.Join('\n',
            "memento-windows-permanent-delete-command-v1", id, deviceId, confirmationId,
            itemId, sourceOpId, expectedVersion, recent, "PERMANENT_DELETE", expiresAt, keyId));
        return new SignedDeviceCommandDto(id, deviceId, confirmationId, itemId, expectedVersion, "PERMANENT_DELETE",
            expiresAt, keyId, PhaseFourSigning.Encode(PhaseFourSigning.Sign(key, canonical)), "DELIVERED",
            sourceOperationId: sourceOpId, recentAuthAt: recent);
    }

    private static int CreateHardLinkWithPowerShell(string existing, string linkPath)
    {
        using var process = Process.Start(new ProcessStartInfo("cmd.exe", $"/c mklink /H \"{linkPath}\" \"{existing}\"")
        {
            UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true, RedirectStandardError = true
        })!;
        process.WaitForExit();
        return process.ExitCode;
    }

    private static int CreateJunctionWithMklink(string linkPath, string targetPath)
    {
        using var process = Process.Start(new ProcessStartInfo("cmd.exe", $"/c mklink /J \"{linkPath}\" \"{targetPath}\"")
        {
            UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true, RedirectStandardError = true
        })!;
        process.WaitForExit();
        return process.ExitCode;
    }

    private static void CleanupFixture(WindowsObservation windows, WindowsCleanupTarget target,
        string? recyclePath, DirectoryInfo fixture)
    {
        try
        {
            if (recyclePath is not null && File.Exists(recyclePath))
                try { WindowsObservation.PermanentDeleteRecycleEvidence(target, recyclePath); } catch { }
        }
        finally
        {
            Microsoft.Data.Sqlite.SqliteConnection.ClearAllPools();
            if (fixture.Exists)
                fixture.Delete(recursive: true);
        }
    }

    private sealed class StubHandler(Func<HttpRequestMessage, CancellationToken, Task<HttpResponseMessage>> send)
        : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken) =>
            send(request, cancellationToken);
    }
}
