using System.IO;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using System.Text.Json.Serialization;
using Memento.Agent;
using Memento.Generated;

namespace Memento.App.Services;

/// <summary>
/// Account-session HTTP client for existing backend endpoints (auth, lifecycle, reviews, devices).
/// Fails closed on unavailable routes and never fabricates success responses.
/// </summary>
public sealed class LocalApiService : IDisposable
{
    private static readonly JsonSerializerOptions JsonOptions = new(JsonSerializerDefaults.Web)
    {
        DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull,
    };

    private HttpClient? http;
    private string? accessToken;
    private string? userId;
    private DateTimeOffset accessExpiresAt;
    private Uri? serverOrigin;
    private Uri? webOrigin;

    public bool IsSignedIn => !string.IsNullOrEmpty(accessToken) && accessExpiresAt > DateTimeOffset.UtcNow.AddSeconds(15);
    public string? UserId => userId;
    public Uri? ServerOrigin => serverOrigin;

    public void Configure(Uri server, Uri web)
    {
        var validatedServer = PhaseFourClient.ValidateOrigin(server);
        var validatedWeb = PhaseFourClient.ValidateOrigin(web);
        http?.Dispose();
        serverOrigin = validatedServer;
        webOrigin = validatedWeb;
        http = new HttpClient(new SocketsHttpHandler
        {
            AllowAutoRedirect = false,
            UseCookies = false,
            ConnectTimeout = TimeSpan.FromSeconds(5),
            UseProxy = !validatedServer.IsLoopback,
        })
        {
            BaseAddress = validatedServer,
            Timeout = TimeSpan.FromSeconds(15),
        };
    }

    public async Task<AuthSessionDto> SignInAsync(string email, string password, CancellationToken ct)
    {
        EnsureConfigured();
        using var req = new HttpRequestMessage(HttpMethod.Post, "/v1/auth/session");
        req.Headers.Add("Origin", webOrigin!.GetLeftPart(UriPartial.Authority));
        req.Headers.Add("Idempotency-Key", Guid.NewGuid().ToString());
        req.Content = JsonContent.Create(new Credentials(email.Trim(), password), options: JsonOptions);
        using var res = await http!.SendAsync(req, ct);
        await EnsureSuccessAsync(res, ct);
        var session = await res.Content.ReadFromJsonAsync<AuthSessionDto>(JsonOptions, ct)
            ?? throw new IOException("INVALID_AUTH_RESPONSE");
        accessToken = session.accessToken;
        userId = session.userId;
        accessExpiresAt = DateTimeOffset.Parse(session.expiresAt);
        return session;
    }

    public async Task RegisterAsync(string email, string password, CancellationToken ct)
    {
        EnsureConfigured();
        using var req = new HttpRequestMessage(HttpMethod.Post, "/v1/auth/register");
        req.Headers.Add("Origin", webOrigin!.GetLeftPart(UriPartial.Authority));
        req.Headers.Add("Idempotency-Key", Guid.NewGuid().ToString());
        req.Content = JsonContent.Create(new Credentials(email.Trim(), password), options: JsonOptions);
        using var res = await http!.SendAsync(req, ct);
        await EnsureSuccessAsync(res, ct);
    }

    public async Task EstablishRecentAuthAsync(string password, CancellationToken ct)
    {
        EnsureSignedIn();
        using var req = CreateAuthorizedRequest(HttpMethod.Post, "/v1/auth/recent", Guid.NewGuid().ToString());
        req.Content = JsonContent.Create(new RecentAuthRequest(password), options: JsonOptions);
        using var res = await http!.SendAsync(req, ct);
        await EnsureSuccessAsync(res, ct);
    }

    public void SignOutLocal()
    {
        accessToken = null;
        userId = null;
        accessExpiresAt = DateTimeOffset.MinValue;
    }

    public async Task<DeviceSummaryDto[]> ListDevicesAsync(CancellationToken ct)
    {
        EnsureSignedIn();
        using var req = CreateAuthorizedRequest(HttpMethod.Get, "/v1/devices");
        using var res = await http!.SendAsync(req, ct);
        await EnsureSuccessAsync(res, ct);
        var env = await res.Content.ReadFromJsonAsync<Envelope<DeviceSummaryDto[]>>(JsonOptions, ct);
        return env?.Data ?? [];
    }

    public async Task<LifecycleReviewListDto> ListReviewsAsync(CancellationToken ct)
    {
        EnsureSignedIn();
        using var req = CreateAuthorizedRequest(HttpMethod.Get, "/v1/cleanup-batches");
        using var res = await http!.SendAsync(req, ct);
        await EnsureSuccessAsync(res, ct);
        var env = await res.Content.ReadFromJsonAsync<Envelope<LifecycleReviewListDto>>(JsonOptions, ct);
        return env?.Data ?? new LifecycleReviewListDto([], null);
    }

    public async Task<LifecycleReviewDto?> GetReviewAsync(string batchId, CancellationToken ct)
    {
        EnsureSignedIn();
        using var req = CreateAuthorizedRequest(HttpMethod.Get, $"/v1/cleanup-batches/{Uri.EscapeDataString(batchId)}");
        using var res = await http!.SendAsync(req, ct);
        await EnsureSuccessAsync(res, ct);
        var env = await res.Content.ReadFromJsonAsync<Envelope<LifecycleReviewDto>>(JsonOptions, ct);
        return env?.Data;
    }

    public async Task<LifecycleDecisionDto> SetExpirationAsync(
        Guid itemId,
        ExpirationDecisionRequest decision,
        string idempotencyKey,
        CancellationToken ct)
    {
        EnsureSignedIn();
        using var req = CreateAuthorizedRequest(HttpMethod.Patch, $"/v1/media/{itemId:D}/expiration", idempotencyKey);
        req.Content = JsonContent.Create(decision, options: JsonOptions);
        using var res = await http!.SendAsync(req, ct);
        await EnsureSuccessAsync(res, ct);
        var env = await res.Content.ReadFromJsonAsync<Envelope<LifecycleDecisionDto>>(JsonOptions, ct);
        return env?.Data ?? throw new IOException("INVALID_LIFECYCLE_RESPONSE");
    }

    public async Task<LifecycleDecisionDto> KeepForeverAsync(
        Guid itemId,
        int expectedVersion,
        string idempotencyKey,
        CancellationToken ct)
    {
        EnsureSignedIn();
        using var req = CreateAuthorizedRequest(HttpMethod.Post, $"/v1/media/{itemId:D}/keep-forever", idempotencyKey);
        req.Content = JsonContent.Create(new KeepForeverRequest(expectedVersion), options: JsonOptions);
        using var res = await http!.SendAsync(req, ct);
        await EnsureSuccessAsync(res, ct);
        var env = await res.Content.ReadFromJsonAsync<Envelope<LifecycleDecisionDto>>(JsonOptions, ct);
        return env?.Data ?? throw new IOException("INVALID_LIFECYCLE_RESPONSE");
    }

    private HttpRequestMessage CreateAuthorizedRequest(HttpMethod method, string path, string? idempotencyKey = null)
    {
        var req = new HttpRequestMessage(method, path);
        req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", accessToken);
        req.Headers.Add("Origin", webOrigin!.GetLeftPart(UriPartial.Authority));
        if (!string.IsNullOrWhiteSpace(idempotencyKey))
            req.Headers.Add("Idempotency-Key", idempotencyKey);
        return req;
    }

    private void EnsureConfigured()
    {
        if (http is null || serverOrigin is null || webOrigin is null)
            throw new InvalidOperationException("API_NOT_CONFIGURED");
    }

    private void EnsureSignedIn()
    {
        EnsureConfigured();
        if (!IsSignedIn)
            throw new InvalidOperationException("AUTH_REQUIRED");
    }

    private static async Task EnsureSuccessAsync(HttpResponseMessage response, CancellationToken ct)
    {
        if (response.IsSuccessStatusCode)
            return;

        string code = $"HTTP_{(int)response.StatusCode}";
        try
        {
            var err = await response.Content.ReadFromJsonAsync<ErrorEnvelope>(JsonOptions, ct);
            if (!string.IsNullOrWhiteSpace(err?.Error?.Code))
                code = err.Error.Code;
        }
        catch (JsonException) { }

        throw new DeviceResponseException(code, (int)response.StatusCode);
    }

    public void Dispose() => http?.Dispose();

    private sealed record Envelope<T>(T Data);
    private sealed record ErrorEnvelope(ErrorBody? Error);
    private sealed record ErrorBody(string Code);
}
