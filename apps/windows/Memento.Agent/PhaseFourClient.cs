using System.Globalization;
using System.Buffers.Text;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using Memento.Generated;
using Memento.Platform.Windows;
using Org.BouncyCastle.Crypto.Parameters;

namespace Memento.Agent;

public sealed class PhaseFourClient : IDisposable
{
    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web)
    {
        DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull
    };
    private readonly string origin;
    private readonly HttpClient http;
    private static readonly string[] Capabilities = ["detection"];

    public PhaseFourClient(Uri server, Uri webOrigin) : this(server, webOrigin, new SocketsHttpHandler
    {
        AllowAutoRedirect = false,
        UseCookies = false,
        ConnectTimeout = TimeSpan.FromSeconds(5),
        UseProxy = !server.IsLoopback
    })
    { }

    internal PhaseFourClient(Uri server, Uri webOrigin, HttpMessageHandler handler)
    {
        var endpoint = ValidateOrigin(server);
        origin = ValidateOrigin(webOrigin).GetLeftPart(UriPartial.Authority);
        http = new HttpClient(handler)
        {
            BaseAddress = endpoint,
            Timeout = TimeSpan.FromSeconds(15),
            MaxResponseContentBufferSize = 1024 * 1024
        };
    }

    internal static WindowsCredentials CredentialStore() => new("Memento/Windows/Device/v1");

    public static Uri ValidateOrigin(Uri uri)
    {
        if (!uri.IsAbsoluteUri || uri.AbsolutePath != "/" || uri.UserInfo.Length != 0 ||
            uri.Query.Length != 0 || uri.Fragment.Length != 0 ||
            (uri.Scheme != Uri.UriSchemeHttps && (uri.Scheme != Uri.UriSchemeHttp || !uri.IsLoopback)))
            throw new ArgumentException("INVALID_SERVER_ORIGIN");
        return uri;
    }

    public async Task EnrollAsync(string email, string password, CancellationToken cancellationToken)
    {
        using var credentialLock = AgentControl.LockCredentials();
        var vault = CredentialStore();
        var previous = vault.Read<DeviceCredential>();
        if (previous is { Terminal: null })
            throw new InvalidOperationException("DEVICE_ALREADY_CONFIGURED");
        if (previous is { Terminal: "DEVICE_REVOKED" })
            throw new InvalidOperationException("DEVICE_REVOKED");
        if (previous is not null && (previous.Server != http.BaseAddress!.AbsoluteUri || previous.Origin != origin))
            throw new InvalidOperationException("SYNC_IDENTITY_CHANGED");

        var account = await AuthAsync("/auth/session", new Credentials(email, password), null, cancellationToken);
        if (previous is not null && account.Session.userId != previous.AccountId)
            throw new InvalidOperationException("SYNC_IDENTITY_CHANGED");
        if (previous is { Enrolled: true })
        {
            // A signed request binds the new account session family to the same device.
            // Preserve the local item's observation versions and pending receipt IDs.
            var reconnected = previous with { RefreshToken = account.Refresh, Terminal = null };
            try { await PullAsync(reconnected, account.Session.accessToken, null, cancellationToken); }
            catch (DeviceResponseException exception) when (exception.Code == "DEVICE_REVOKED")
            {
                vault.Write(previous with { Terminal = exception.Code });
                throw;
            }
            vault.Write(reconnected);
            return;
        }
        var seed = RandomNumberGenerator.GetBytes(32);
        try
        {
            var key = new Ed25519PrivateKeyParameters(seed, 0);
            var device = new DeviceCredential(http.BaseAddress!.AbsoluteUri, origin, account.Session.userId,
                Guid.NewGuid().ToString(), PhaseFourSigning.Encode(seed), account.Refresh, Guid.NewGuid().ToString());
            // Save the key and refresh credential before the server can bind this session.
            vault.Write(device);
            await CompleteEnrollmentAsync(device, account.Session.accessToken, cancellationToken);
        }
        finally { CryptographicOperations.ZeroMemory(seed); }
    }

    public async Task<DeviceCredential> CompleteEnrollmentAsync(DeviceCredential device, string accessToken,
        CancellationToken cancellationToken)
    {
        if (device.Enrolled)
            return device;

        var vault = CredentialStore();
        var key = DeviceKey(device);
        var publicKey = PhaseFourSigning.Encode(key.GeneratePublicKey().GetEncoded());
        var challenge = device.Challenge;
        if (challenge is null)
        {
            var response = await SendAsync<Envelope<DeviceChallengeDto>>(HttpMethod.Post, "/v1/devices",
                new { step = "challenge", keyId = device.KeyId, publicKey }, accessToken,
                device.ChallengeKey, null, cancellationToken);
            challenge = response.Data ?? throw new IOException("INVALID_DEVICE_CHALLENGE");
            if (challenge.userId != device.AccountId || challenge.keyId != device.KeyId ||
                challenge.publicKey != publicKey || !Guid.TryParse(challenge.deviceId, out _) ||
                !Guid.TryParse(challenge.challengeId, out _))
                throw new IOException("INVALID_DEVICE_CHALLENGE");
            device = device with { Challenge = challenge, CompletionKey = Guid.NewGuid().ToString() };
            vault.Write(device);
        }

        var proof = Encoding.UTF8.GetBytes(string.Join('\n', "memento-device-registration-v1",
            challenge.userId, challenge.deviceId, challenge.keyId, challenge.publicKey,
            challenge.expiresAt, challenge.nonce));
        var completed = await SendAsync<Envelope<RegistrationResult>>(HttpMethod.Post, "/v1/devices",
            new
            {
                step = "complete",
                challengeId = challenge.challengeId,
                deviceId = challenge.deviceId,
                signature = PhaseFourSigning.Encode(PhaseFourSigning.Sign(key, proof)),
                name = "Windows PC",
                platform = "WINDOWS",
                platformVersion = Environment.OSVersion.Version.ToString(),
                appVersion = "0.1.0",
                capabilities = Capabilities
            }, accessToken, device.CompletionKey, null, cancellationToken);
        if (completed.Data is null || completed.Data.DeviceId != challenge.deviceId || completed.Data.KeyId != device.KeyId ||
            completed.Data.Status != "ACTIVE")
            throw new IOException("INVALID_DEVICE_REGISTRATION");

        device = device with { DeviceId = completed.Data.DeviceId, Challenge = null, CompletionKey = null };
        vault.Write(device);
        return device;
    }

    public async Task<(DeviceCredential Device, AuthSessionDto Session)> RefreshAsync(DeviceCredential device,
        CancellationToken cancellationToken)
    {
        var reply = await AuthAsync("/auth/refresh", null, device.RefreshToken, cancellationToken);
        if (reply.Session.userId != device.AccountId)
            throw new IOException("DEVICE_ACCOUNT_MISMATCH");
        device = device with { RefreshToken = reply.Refresh };
        CredentialStore().Write(device);
        return (device, reply.Session);
    }

    public async Task<DeviceSyncPullResult> PullAsync(DeviceCredential device, string accessToken,
        string? cursor, CancellationToken cancellationToken)
    {
        var path = "/v1/sync/pull?limit=100&includeObservations=true";
        if (cursor is not null)
            path += "&cursor=" + Uri.EscapeDataString(cursor);
        var result = await SendAsync<Envelope<DeviceSyncPullResult>>(HttpMethod.Get, path, null,
            accessToken, null, device, cancellationToken);
        return result.Data ?? throw new IOException("INVALID_PULL_RESPONSE");
    }

    public Task<DeviceSyncPushResult> PushLifetimeAsync(DeviceCredential device, string accessToken,
        DeviceLifecycleEvent lifetime, CancellationToken cancellationToken) =>
        PushOneAsync(device, accessToken, new DeviceSyncPushRequest(events: [lifetime]),
            lifetime.idempotencyKey, lifetime.clientEventId, cancellationToken);

    private async Task<DeviceSyncPushResult> PushOneAsync(DeviceCredential device, string accessToken,
        DeviceSyncPushRequest request, string key, string eventId, CancellationToken cancellationToken)
    {
        var response = await SendAsync<Envelope<PushResults>>(HttpMethod.Post, "/v1/sync/push",
            request, accessToken, key, device, cancellationToken);
        if (response.Data?.Results is not [{ } result] || result.clientEventId != eventId ||
            result.status is not ("ACCEPTED" or "REJECTED") ||
            (result.status == "ACCEPTED" && (!long.TryParse(result.sequence, NumberStyles.None,
                CultureInfo.InvariantCulture, out var sequence) || sequence < 1 || result.errorCode is not null)) ||
            (result.status == "REJECTED" && (result.sequence is not null || result.errorCode is null)))
            throw new IOException("INVALID_PUSH_RECEIPT");
        return result;
    }

    public Task<DeviceSyncPushResult> PushObservationAsync(DeviceCredential device, string accessToken,
        DeviceObservationEvent observation, CancellationToken cancellationToken) =>
        PushOneAsync(device, accessToken, new DeviceSyncPushRequest(observations: [observation]),
            observation.idempotencyKey, observation.clientEventId, cancellationToken);

    public async Task<CleanupConfirmationDto> ConfirmCleanupAsync(DeviceCredential device, string accessToken,
        Guid batchId, ConfirmCleanupRequest confirmation, string idempotencyKey, CancellationToken cancellationToken)
    {
        var selected = confirmation.selectedItems.ToDictionary(item => item.itemId, item => item.expectedVersion,
            StringComparer.Ordinal);
        if (selected.Count is < 1 or > 50 || selected.Values.Any(version => version is < 1 or >= int.MaxValue) ||
            confirmation.confirmationText != "MOVE_TO_RECOVERABLE_TRASH" || string.IsNullOrWhiteSpace(idempotencyKey))
            throw new ArgumentException("INVALID_CLEANUP_CONFIRMATION");
        var response = await SendAsync<Envelope<CleanupConfirmationDto>>(HttpMethod.Post,
            $"/v1/cleanup-batches/{batchId:D}/confirm", confirmation, accessToken, idempotencyKey, device, cancellationToken);
        if (response.Data is not { } result || result.batchId != batchId.ToString("D") ||
            !Guid.TryParseExact(result.confirmationId, "D", out _) || result.operations is null ||
            result.operations.Length != selected.Count)
            throw new IOException("INVALID_CLEANUP_CONFIRMATION");
        foreach (var operation in result.operations)
        {
            if (operation is null || !selected.Remove(operation.itemId, out var version) ||
                operation.expectedVersion != version + 1 || operation.deviceId != device.DeviceId ||
                operation.status != "CREATED" || !Guid.TryParseExact(operation.commandId, "D", out _) ||
                !Guid.TryParseExact(operation.operationId, "D", out _) ||
                !DateTimeOffset.TryParse(operation.expiresAt, CultureInfo.InvariantCulture, DateTimeStyles.None, out _))
                throw new IOException("INVALID_CLEANUP_CONFIRMATION");
        }
        return result;
    }

    internal async Task<DeviceCommandAcknowledgement> SendCleanupResultAsync(DeviceCredential device, string accessToken,
        DeviceCommandAcknowledgement result, CancellationToken cancellationToken)
    {
        if (result.deviceId != device.DeviceId || !Guid.TryParseExact(result.commandId, "D", out var command) ||
            !Guid.TryParseExact(result.deviceId, "D", out var deviceId) || !Guid.TryParseExact(result.resultEventId, "D", out _))
            throw new IOException("INVALID_LOCAL_CLEANUP_RESULT");
        var response = await SendAsync<Envelope<DeviceCommandAcknowledgement>>(HttpMethod.Post,
            $"/v1/devices/{deviceId:D}/commands/{command:D}/ack", result, accessToken,
            result.resultEventId, device, cancellationToken);
        return response.Data ?? throw new IOException("INVALID_CLEANUP_ACKNOWLEDGEMENT");
    }

    private static Ed25519PrivateKeyParameters DeviceKey(DeviceCredential device)
    {
        var seed = Base64Url.DecodeFromChars(device.KeySeed);
        try { return new Ed25519PrivateKeyParameters(seed, 0); }
        finally { CryptographicOperations.ZeroMemory(seed); }
    }

    private async Task<(AuthSessionDto Session, string Refresh)> AuthAsync(string path, Credentials? credentials,
        string? refresh, CancellationToken cancellationToken)
    {
        using var request = new HttpRequestMessage(HttpMethod.Post, "/v1" + path);
        request.Headers.Add("Origin", origin);
        if (credentials is not null)
        {
            request.Headers.Add("Idempotency-Key", Guid.NewGuid().ToString());
            request.Content = JsonContent.Create(credentials, options: Json);
        }
        if (refresh is not null)
            request.Headers.Add("Cookie", "memento_refresh=" + refresh);
        using var response = await http.SendAsync(request, cancellationToken);
        await CheckAsync(response, cancellationToken);

        var session = await response.Content.ReadFromJsonAsync<AuthSessionDto>(Json, cancellationToken)
            ?? throw new IOException("INVALID_AUTH_RESPONSE");
        if (!Guid.TryParse(session.userId, out _) || string.IsNullOrWhiteSpace(session.accessToken) ||
            !DateTimeOffset.TryParse(session.expiresAt, CultureInfo.InvariantCulture, DateTimeStyles.None, out _))
            throw new IOException("INVALID_AUTH_RESPONSE");
        var refreshCookie = response.Headers.TryGetValues("Set-Cookie", out var cookies)
            ? cookies.Select(cookie => cookie.Split(';', 2)[0])
                .SingleOrDefault(cookie => cookie.StartsWith("memento_refresh=", StringComparison.Ordinal)) : null;
        var token = refreshCookie?["memento_refresh=".Length..];
        if (token is null || token.Length != 43 || token.Any(character =>
            !char.IsAsciiLetterOrDigit(character) && character is not '-' and not '_'))
            throw new IOException("INVALID_REFRESH_RESPONSE");
        return (session, token);
    }

    private async Task<T> SendAsync<T>(HttpMethod method, string target, object? payload, string accessToken,
        string? idempotencyKey, DeviceCredential? device, CancellationToken cancellationToken)
    {
        using var request = new HttpRequestMessage(method, target);
        request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", accessToken);
        if (idempotencyKey is not null)
            request.Headers.Add("Idempotency-Key", idempotencyKey);
        var body = payload is null ? [] : JsonSerializer.SerializeToUtf8Bytes(payload, Json);
        if (payload is not null)
        {
            request.Content = new ByteArrayContent(body);
            request.Content.Headers.ContentType = new MediaTypeHeaderValue("application/json");
        }
        if (device is not null)
        {
            var deviceId = device.DeviceId ?? throw new InvalidOperationException("DEVICE_NOT_REGISTERED");
            var timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds().ToString(CultureInfo.InvariantCulture);
            var nonce = PhaseFourSigning.Encode(RandomNumberGenerator.GetBytes(32));
            var signedTarget = new Uri(http.BaseAddress!, target).PathAndQuery;
            var message = PhaseFourSigning.Canonical(method.Method, signedTarget, deviceId, device.KeyId,
                timestamp, nonce, body);
            request.Headers.Add("X-Memento-Device-Id", deviceId);
            request.Headers.Add("X-Memento-Key-Id", device.KeyId);
            request.Headers.Add("X-Memento-Timestamp", timestamp);
            request.Headers.Add("X-Memento-Nonce", nonce);
            request.Headers.Add("X-Memento-Signature", PhaseFourSigning.Encode(PhaseFourSigning.Sign(DeviceKey(device), message)));
        }

        using var response = await http.SendAsync(request, cancellationToken);
        await CheckAsync(response, cancellationToken);
        return await response.Content.ReadFromJsonAsync<T>(Json, cancellationToken)
            ?? throw new IOException("INVALID_DEVICE_RESPONSE");
    }

    private static async Task CheckAsync(HttpResponseMessage response, CancellationToken cancellationToken)
    {
        if (response.IsSuccessStatusCode)
            return;
        ErrorEnvelope? error = null;
        try { error = await response.Content.ReadFromJsonAsync<ErrorEnvelope>(Json, cancellationToken); }
        catch (Exception exception) when (exception is JsonException or NotSupportedException) { }

        var code = error?.Error?.Code switch
        {
            "SYNC_CURSOR_INVALID" => "SYNC_CURSOR_INVALID",
            "DEVICE_REVOKED" => "DEVICE_REVOKED",
            "DEVICE_KEY_MISMATCH" or "DEVICE_NOT_FOUND" => "DEVICE_REAUTH_UNAVAILABLE",
            "SESSION_REVOKED" or "INVALID_REFRESH_TOKEN" or "REFRESH_REUSE_DETECTED" => "REAUTHENTICATION_REQUIRED",
            "INVALID_ACCESS_TOKEN" => "INVALID_ACCESS_TOKEN",
            "RECENT_AUTH_REQUIRED" => "RECENT_AUTH_REQUIRED",
            "STALE_VERSION" => "STALE_VERSION",
            "IDEMPOTENCY_CONFLICT" => "IDEMPOTENCY_CONFLICT",
            "CLEANUP_UNAVAILABLE" or "CLEANUP_UNSUPPORTED" or "COMMAND_CONFIRMATION_UNAVAILABLE" => "CLEANUP_UNAVAILABLE",
            "INVALID_REGISTRATION_CHALLENGE" or "CHALLENGE_EXPIRED" => "ENROLLMENT_EXPIRED",
            "INVALID_CREDENTIALS" or "EMAIL_UNVERIFIED" => "SIGN_IN_FAILED",
            _ when response.StatusCode == HttpStatusCode.TooManyRequests => "RATE_LIMITED",
            _ => "SERVER_REJECTED"
        };
        throw new DeviceResponseException(code, (int)response.StatusCode);
    }

    public void Dispose() => http.Dispose();

    private sealed record Envelope<T>(T Data);
    private sealed record PushResults(DeviceSyncPushResult[] Results);
    private sealed record RegistrationResult(string DeviceId, string KeyId, string Status);
    private sealed record ErrorEnvelope(ErrorBody? Error);
    private sealed record ErrorBody(string Code);
}

public sealed record DeviceCredential(string Server, string Origin, string AccountId, string KeyId, string KeySeed,
    string RefreshToken, string ChallengeKey, DeviceChallengeDto? Challenge = null, string? CompletionKey = null,
    string? DeviceId = null, string? Terminal = null)
{
    public bool Enrolled => DeviceId is not null;

    public override string ToString() => "Protected Windows device credential";
}

public sealed class DeviceResponseException(string code, int status) : IOException(code)
{
    public string Code { get; } = code;
    public int Status { get; } = status;
}
