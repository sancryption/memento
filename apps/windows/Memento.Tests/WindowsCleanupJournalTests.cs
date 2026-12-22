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
            var command = new SignedDeviceCommandDto(id, deviceId, Guid.NewGuid().ToString("D"),
                Guid.NewGuid().ToString("D"), 4, "TRASH", WindowsCleanupJournal.Timestamp(now.AddMinutes(15)),
                "fixture-command-key", "fixture-signature", "DELIVERED", 5);
            var key = new Ed25519PrivateKeyParameters(RandomNumberGenerator.GetBytes(32), 0);
            SignedDeviceCommandDto Sign(SignedDeviceCommandDto intent)
            {
                var bytes = Encoding.UTF8.GetBytes(FormattableString.Invariant(
                    $"memento-windows-cleanup-command-v1\n{intent.commandId}\n{intent.deviceId}\n{intent.confirmationId}\n{intent.itemId}\n{intent.expectedVersion}\n{intent.expectedObservationVersion}\n{intent.type}\n{intent.expiresAt}\n{intent.keyId}"));
                return intent with { signature = PhaseFourSigning.Encode(PhaseFourSigning.Sign(key, bytes)) };
            }
            VerifiedWindowsCleanupCommand Verify(SignedDeviceCommandDto signed) =>
                VerifiedWindowsCleanupCommand.Verify(signed, deviceId, command.keyId, key.GeneratePublicKey());
            var signed = Sign(command);
            var verified = Verify(signed);
            Assert.Throws<IOException>(() => Verify(signed with { expectedObservationVersion = 6 }));
            Assert.Throws<IOException>(() => VerifiedWindowsCleanupCommand.Verify(signed, Guid.NewGuid().ToString("D"),
                command.keyId, key.GeneratePublicKey()));
            await Assert.ThrowsAsync<IOException>(() => journal.BeginAsync("scope", verified, now.AddMinutes(16), cancellation));
            Assert.True(await journal.BeginAsync("scope", verified, now, cancellation));

            var restarted = new WindowsCleanupJournal(new DetectionStore(path, protection), protection);
            Assert.False(await restarted.BeginAsync("scope", verified, now, cancellation));
            await Assert.ThrowsAsync<IOException>(() =>
                restarted.BeginAsync("scope", Verify(Sign(command with { expectedVersion = 6 })), now, cancellation));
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

            var diagnostic = Sign(command with { commandId = Guid.NewGuid().ToString("D") });
            Assert.True(await restarted.BeginAsync("scope", Verify(diagnostic), now, cancellation));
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

    private sealed class ResultHandler(Func<HttpRequestMessage, CancellationToken, Task<HttpResponseMessage>> send)
        : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken) =>
            send(request, cancellationToken);
    }
}
