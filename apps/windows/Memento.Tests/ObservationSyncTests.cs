using System.Buffers.Text;
using System.Diagnostics;
using System.Diagnostics.Tracing;
using System.Net;
using System.Security.Cryptography;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
using Memento.Agent;
using Memento.Core.Abstractions;
using Memento.Data;
using Memento.Generated;
using Memento.Platform.Windows;
using Microsoft.EntityFrameworkCore;
using Org.BouncyCastle.Crypto.Parameters;
using Org.BouncyCastle.Crypto.Signers;
using Xunit;

namespace Memento.Tests;

public sealed class ObservationSyncTests
{
    [Fact]
    public void CredentialManagerRoundTripUsesAnIsolatedTarget()
    {
        var target = $"Memento/Windows/Tests/{Guid.NewGuid():N}";
        var vault = new WindowsCredentials(target);
        try
        {
            Assert.Null(vault.Read<FixtureCredential>());
            var fixture = new FixtureCredential("synthetic-private-key", "synthetic-refresh");
            vault.Write(fixture);
            Assert.Equal(fixture, new WindowsCredentials(target).Read<FixtureCredential>());
        }
        finally { CredDelete(target, 1, 0); }
    }

    [Fact]
    public void NativeSignerMatchesSharedPhaseFourVector()
    {
        using var vector = JsonDocument.Parse(File.ReadAllBytes(Path.Combine(AppContext.BaseDirectory, "device-signature-v1.json")));
        var root = vector.RootElement;
        var request = root.GetProperty("request");
        string Read(string property) => request.GetProperty(property).GetString()!;
        var canonical = PhaseFourSigning.Canonical(Read("method"), Read("target"), Read("deviceId"), Read("keyId"),
            Read("timestamp"), Read("nonce"), Encoding.UTF8.GetBytes(root.GetProperty("body").GetString()!));
        Assert.Equal(root.GetProperty("canonical").GetString(), Encoding.UTF8.GetString(canonical));
        var verifier = new Ed25519Signer();
        verifier.Init(false, new Ed25519PublicKeyParameters(Base64Url.DecodeFromChars(root.GetProperty("publicKey").GetString()!), 0));
        verifier.BlockUpdate(canonical, 0, canonical.Length);
        Assert.True(verifier.VerifySignature(Base64Url.DecodeFromChars(root.GetProperty("signature").GetString()!)));
    }

    [Fact]
    public async Task SignedTransportRetriesSameTypedBodyWithFreshNonceAndSurfacesRevocation()
    {
        var origin = new Uri("https://example.invalid");
        var deviceId = Guid.NewGuid().ToString();
        var key = RandomNumberGenerator.GetBytes(32);
        var device = new DeviceCredential(origin.AbsoluteUri, origin.AbsoluteUri, Guid.NewGuid().ToString(),
            "test-key", PhaseFourSigning.Encode(key), "fixture-refresh", Guid.NewGuid().ToString(), DeviceId: deviceId);
        var id = Guid.NewGuid().ToString();
        var date = DateTimeOffset.UtcNow.ToString("O", System.Globalization.CultureInfo.InvariantCulture);
        var metadata = new MediaObservation("IMAGE", "42", date, date, "AVAILABLE");
        var observation = new DeviceObservationEvent(id, Guid.NewGuid().ToString(), 0, date, id, metadata);
        byte[]? sent = null;
        string? previousNonce = null;
        var attempts = 0;

        using var adapter = new ResponseHandler(async (request, cancellationToken) =>
        {
            var nonce = request.Headers.GetValues("X-Memento-Nonce").Single();
            var body = await request.Content!.ReadAsByteArrayAsync(cancellationToken);
            if (sent is not null)
                Assert.Equal(sent, body);
            Assert.NotEqual(previousNonce, nonce);
            Assert.Equal(id, request.Headers.GetValues("Idempotency-Key").Single());
            previousNonce = nonce;
            sent = body;
            using var serialized = JsonDocument.Parse(body);
            Assert.Equal(new[] { "observations" }, serialized.RootElement.EnumerateObject().Select(property => property.Name));
            var typed = serialized.RootElement.GetProperty("observations")[0].GetProperty("observation");
            Assert.Equal(new[] { "availability", "byteSize", "createdAt", "mediaType", "modifiedAt" },
                typed.EnumerateObject().Select(property => property.Name).Order());
            var message = PhaseFourSigning.Canonical("POST", "/v1/sync/push", deviceId, device.KeyId,
                request.Headers.GetValues("X-Memento-Timestamp").Single(), nonce, body);
            var verifier = new Ed25519Signer();
            verifier.Init(false, new Ed25519PrivateKeyParameters(key, 0).GeneratePublicKey());
            verifier.BlockUpdate(message, 0, message.Length);
            Assert.True(verifier.VerifySignature(Base64Url.DecodeFromChars(request.Headers.GetValues("X-Memento-Signature").Single())));
            if (++attempts == 1)
                throw new HttpRequestException("offline fixture");
            return attempts == 2
                ? new HttpResponseMessage(HttpStatusCode.OK)
                {
                    Content = JsonContent(JsonSerializer.Serialize(new
                    {
                        data = new { results = new[] { new DeviceSyncPushResult(id, "ACCEPTED", "17", null) } }
                    }))
                }
                : new HttpResponseMessage(HttpStatusCode.Forbidden) { Content = JsonContent("""{"error":{"code":"DEVICE_REVOKED"}}""") };
        });

        using var client = new PhaseFourClient(origin, origin, adapter);
        await Assert.ThrowsAsync<HttpRequestException>(() => client.PushObservationAsync(device, "fixture", observation, default));
        Assert.Equal("17", (await client.PushObservationAsync(device, "fixture", observation, default)).sequence);
        var revoked = await Assert.ThrowsAsync<DeviceResponseException>(() =>
            client.PushObservationAsync(device, "fixture", observation, default));
        Assert.Equal("DEVICE_REVOKED", revoked.Code);
    }

    [Fact]
    public async Task NativeCleanupConfirmationSendsBothRevisionsAndAcceptsOnlyPendingScopedIntent()
    {
        var origin = new Uri("https://example.invalid");
        var deviceId = Guid.NewGuid().ToString();
        var device = new DeviceCredential(origin.AbsoluteUri, origin.AbsoluteUri, Guid.NewGuid().ToString(),
            "test-key", PhaseFourSigning.Encode(RandomNumberGenerator.GetBytes(32)), "fixture-refresh",
            Guid.NewGuid().ToString(), DeviceId: deviceId);
        var batchId = Guid.NewGuid();
        var itemId = Guid.NewGuid().ToString();
        var operationId = Guid.NewGuid().ToString();
        var confirmationId = Guid.NewGuid().ToString();
        var key = Guid.NewGuid().ToString();
        var confirmation = new ConfirmCleanupRequest([new CleanupSelectionDto(itemId, 3, 5)], "MOVE_TO_RECOVERABLE_TRASH");
        var responseDevice = deviceId;
        using var handler = new ResponseHandler(async (request, token) =>
        {
            Assert.Equal($"/v1/cleanup-batches/{batchId}/confirm", request.RequestUri!.AbsolutePath);
            Assert.Equal(key, request.Headers.GetValues("Idempotency-Key").Single());
            Assert.Equal(deviceId, request.Headers.GetValues("X-Memento-Device-Id").Single());
            using var body = JsonDocument.Parse(await request.Content!.ReadAsByteArrayAsync(token));
            var item = body.RootElement.GetProperty("selectedItems")[0];
            Assert.Equal(3, item.GetProperty("expectedVersion").GetInt32());
            Assert.Equal(5, item.GetProperty("expectedObservationVersion").GetInt32());
            var operation = new CleanupOperationAcceptedDto(operationId, operationId, itemId, responseDevice,
                "CREATED", DateTimeOffset.UtcNow.AddMinutes(15).ToString("O"), 4);
            return new HttpResponseMessage(HttpStatusCode.Accepted)
            {
                Content = JsonContent(JsonSerializer.Serialize(new
                {
                    data = new CleanupConfirmationDto(confirmationId, batchId.ToString(), [operation])
                }))
            };
        });
        using var client = new PhaseFourClient(origin, origin, handler);
        var result = await client.ConfirmCleanupAsync(device, "fixture", batchId, confirmation, key, default);
        Assert.Equal("CREATED", Assert.Single(result.operations).status);
        responseDevice = Guid.NewGuid().ToString();
        await Assert.ThrowsAsync<IOException>(() => client.ConfirmCleanupAsync(device, "fixture", batchId, confirmation, key, default));
    }

    [Fact]
    public async Task InboxCheckpointAndConflictedOutboxSurviveRestart()
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"phase5-sync-{Guid.NewGuid():N}"));
        try
        {
            var path = Path.Combine(fixture.FullName, "test.db");
            var store = new DetectionStore(path, new WindowsLocalProtection());
            await store.InitializeAsync(default);
            var root = await store.AddRootAsync(fixture.FullName, "fixture-directory", true, string.Equals, default);
            var selected = (await store.RootsAsync(default)).Single();
            var sweep = (await store.StartSweepAsync(selected, default))!.Value;
            var file = new FileObservation("fixture-identity", 100, DateTimeOffset.UtcNow, DateTimeOffset.UtcNow);
            var first = DateTimeOffset.UtcNow;
            var localPath = Path.Combine(fixture.FullName, "private.jpg");
            await store.ObserveAsync(root, sweep, localPath, Memento.Core.Domain.MediaType.Image, file, first, 0, TimeSpan.Zero, default);
            await store.ObserveAsync(root, sweep, localPath, Memento.Core.Domain.MediaType.Image, file, first, 0, TimeSpan.Zero, default);
            var sync = new ObservationSyncStore(store);
            Assert.True(await sync.BindAsync("test-scope", default));
            Assert.False(await sync.BindAsync("another-scope", default));
            var pending = Assert.IsType<ObservationOutbox>(await sync.NextObservationAsync(default));
            var next = new SyncObservationEvent(Guid.NewGuid().ToString(), pending.Id.ToString(), Guid.NewGuid().ToString(),
                "1", "MEDIA_OBSERVATION", pending.ItemId.ToString(), 1, first.ToString("O"),
                ObservationSync.ToEvent(pending).observation);
            await sync.ApplyPullAsync("test-scope", new DeviceSyncPullResult([], "cursor-one", false, [next]), default);
            await sync.ResetCursorAsync("test-scope", default);
            var restartedStore = new DetectionStore(path, new WindowsLocalProtection());
            sync = new ObservationSyncStore(restartedStore);
            Assert.Null((await sync.LoadAsync("test-scope", default)).Cursor);
            Assert.Equal(pending.Id, (await sync.NextObservationAsync(default))!.Id);
            await sync.ApplyPullAsync("test-scope", new DeviceSyncPullResult([], "cursor-two", false, [next]), default);
            await sync.ApplyReceiptAsync(pending.Id, new DeviceSyncPushResult(pending.Id.ToString(), "REJECTED", null, "STALE_VERSION"), default);
            await using var db = restartedStore.Open();
            Assert.Equal("cursor-two", (await sync.LoadAsync("test-scope", default)).Cursor);
            Assert.Equal(1, await db.Inbox.CountAsync());
            Assert.Equal("STALE_VERSION", (await db.Outbox.SingleAsync()).LastError);
            Assert.Null((await db.Outbox.SingleAsync()).AcceptedSequence);
            Assert.Null(await sync.NextObservationAsync(default));
        }
        finally
        {
            Microsoft.Data.Sqlite.SqliteConnection.ClearAllPools();
            fixture.Delete(recursive: true);
        }
    }

    [Fact]
    public void WatcherDebouncesAndRedactsOverflowDetails()
    {
        using var watcher = new DetectionWorker.RootWake { NextSweep = long.MaxValue };
        var now = Stopwatch.GetTimestamp();
        watcher.MarkChanged(now);
        watcher.MarkChanged(now + Stopwatch.Frequency / 10);
        Assert.False(watcher.ShouldScan(now + Stopwatch.Frequency / 5));
        Assert.True(watcher.ShouldScan(now + Stopwatch.Frequency / 2));
        watcher.MarkFault(new InternalBufferOverflowException(@"C:\private\recording.mov"));
        var code = watcher.TakeFault();
        Assert.Equal("WATCHER_OVERFLOW", code);
        Assert.Null(watcher.TakeFault());
        using var observer = new DiagnosticEvents();
        DetectionLog.Instance.Fault(code!);
        Assert.Equal("WATCHER_OVERFLOW", Assert.Single(observer.Messages));
    }

    private static StringContent JsonContent(string text) => new(text, Encoding.UTF8, "application/json");

    private sealed record FixtureCredential(string Key, string Refresh);

    [DllImport("advapi32.dll", EntryPoint = "CredDeleteW", CharSet = CharSet.Unicode)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool CredDelete(string targetName, uint type, uint flags);

    private sealed class ResponseHandler(Func<HttpRequestMessage, CancellationToken, Task<HttpResponseMessage>> send)
        : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken) =>
            send(request, cancellationToken);
    }

    private sealed class DiagnosticEvents : EventListener
    {
        public List<string> Messages { get; } = [];
        protected override void OnEventSourceCreated(EventSource eventSource)
        {
            if (eventSource.Name == "Memento-Windows-Detection")
                EnableEvents(eventSource, EventLevel.Warning);
        }

        protected override void OnEventWritten(EventWrittenEventArgs eventData)
        {
            if (eventData.EventId == 1 && eventData.Payload?[0] is string code)
                Messages.Add(code);
        }
    }
}
