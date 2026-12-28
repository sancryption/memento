package com.memento.data

import android.os.Build
import com.memento.data.db.CleanupEntry
import com.memento.data.db.LibraryScope
import com.memento.data.db.Delivery
import com.memento.domain.CleanupReview
import com.memento.domain.OnlineFreeze
import com.memento.data.db.Confirmation
import java.time.Instant
import com.memento.core.DeviceSignatureProtocol
import com.memento.core.SecureCredentialStore
import com.memento.domain.AndroidDeviceCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.http.GET
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.TimeUnit

private interface HealthApi {
    @GET("health")
    fun health(): Call<Void>
}

data class ApiError(
    val httpCode: Int,
    val code: String,
    val detail: String,
) : Exception("$code ($httpCode): $detail")

data class AuthLoginResponse(
    val accessToken: String,
    val expiresAt: String,
    val userId: String,
    val refreshToken: String?,
)

data class PushResultItem(
    val clientEventId: String,
    val status: String, // ACCEPTED | REJECTED
    val sequence: String?,
    val errorCode: String?,
)

data class PulledLifecycleEvent(
    val eventId: String,
    val sequence: String,
    val itemId: String,
    val version: Int,
    val state: String,
    val expiresAtIso: String?,
    val decisionTimezone: String?,
)

data class PullResponse(
    val events: List<PulledLifecycleEvent>,
    val nextCursor: String,
    val hasMore: Boolean,
    val matchingObservationVersion: Int? = null,
)

/**
 * HTTP client for the existing Memento Fastify backend using exact `memento-device-signature-v1`
 * Ed25519 signing and Android Keystore-backed credentials.
 *
 * Advertises ONLY `["detection"]` in Phase 7 (no cleanup capabilities).
 * Never logs tokens, filenames, URIs, or private keys.
 */
class MementoBackendClient(
    private val credentialStore: SecureCredentialStore,
    private val localOriginHeader: String? = if (BuildConfig.DEBUG) "http://localhost:3000" else null,
    private val appVersion: String = "0.7.0",
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        // A retry must re-sign with a fresh nonce while retaining the durable event ID.
        .retryOnConnectionFailure(false)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private suspend fun cleanupPost(scope: LibraryScope, path: String, key: String, body: JSONObject): JSONObject =
        withContext(Dispatchers.IO) {
            val (tokens, identity) = credentialStore.libraryIdentity()
            check(tokens != null && scope == LibraryScope(tokens.userId, tokens.origin, identity.deviceId))
            val origin = normalizeBaseUrl(tokens.origin)
            check(origin == scope.scopeOrigin)
            val bytes = body.put("serverOrigin", origin).toString().toByteArray(StandardCharsets.UTF_8)
            val headers = DeviceSignatureProtocol.signRequest(seed = identity.seed, method = "POST",
                target = path, body = bytes, deviceId = identity.deviceId, keyId = identity.keyId)
            val request = Request.Builder().url(origin + path)
                .header("Authorization", "Bearer ${tokens.accessToken}")
                .header("Idempotency-Key", key)
                .header("x-memento-device-id", headers.deviceId)
                .header("x-memento-key-id", headers.keyId)
                .header("x-memento-timestamp", headers.timestamp)
                .header("x-memento-nonce", headers.nonce)
                .header("x-memento-signature", headers.signature)
                .post(bytes.toRequestBody(jsonMediaType)).build()
            check(credentialStore.loadAuthTokens() == tokens && credentialStore.isDeviceRegistered())
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.code != 202) throw parseError(response.code, raw)
                check(credentialStore.loadAuthTokens() == tokens && credentialStore.isDeviceRegistered())
                JSONObject(raw).getJSONObject("data")
            }
        }

    suspend fun confirmReview(review: CleanupReview): OnlineFreeze {
        check(com.memento.core.MementoFeatureFlags.ANDROID_CLEANUP_ENABLED)
        val scope = with(review.scope) { LibraryScope(account, origin, device) }
        val data = cleanupPost(scope, "/v1/android/cleanup/confirm", review.reviewId,
            JSONObject().put("reviewId", review.reviewId).put("itemId", review.itemId)
                .put("referenceId", review.referenceId).put("operation", review.action.name)
                .put("expectedVersion", review.version).put("expectedObservationVersion", review.observationVersion))
        check(data.getString("deviceId") == scope.scopeDevice && data.getString("reviewId") == review.reviewId &&
            data.getString("serverOrigin") == scope.scopeOrigin && data.getString("itemId") == review.itemId &&
            data.getString("operation") == review.action.name)
        return OnlineFreeze(review, UUID.fromString(data.getString("operationId")).toString(),
            data.getInt("expectedVersion"), Instant.parse(data.getString("expiresAt")))
    }

    suspend fun lookupReview(row: CleanupEntry): ReviewStatus {
        val data = cleanupPost(row.owner, "/v1/android/cleanup/status", row.reviewId,
            JSONObject().put("reviewId", row.reviewId).put("itemId", row.itemId)
                .put("referenceId", row.referenceId).put("operation", row.action.name)
                .put("expectedVersion", row.reviewedVersion).put("expectedObservationVersion", row.observationVersion))
        val status = Confirmation.valueOf(data.getString("status"))
        val id = if (data.has("operationId")) UUID.fromString(data.getString("operationId")).toString() else null
        check(data.getString("deviceId") == row.owner.scopeDevice && data.getString("reviewId") == row.reviewId &&
            data.getString("serverOrigin") == row.owner.scopeOrigin && data.getString("itemId") == row.itemId &&
            data.getString("operation") == row.action.name && status != Confirmation.WAITING &&
            data.getInt("expectedVersion") == if (id == null) row.reviewedVersion else row.frozenVersion)
        return ReviewStatus(status, id, if (data.has("expiresAt")) Instant.parse(data.getString("expiresAt")).toEpochMilli() else null)
    }

    suspend fun uploadReceipt(entry: CleanupEntry) {
        check(entry.delivery == Delivery.QUEUED)
        val id = requireNotNull(entry.receiptId)
        val data = cleanupPost(entry.owner, "/v1/android/cleanup/receipt", id,
            JSONObject().put("operationId", entry.operationId).put("receiptId", id)
                .put("itemId", entry.itemId).put("operation", entry.action.name)
                .put("expectedVersion", entry.frozenVersion).put("outcome", requireNotNull(entry.outcome).name))
        check(data.getString("operationId") == entry.operationId && data.getString("receiptId") == id)
    }

    suspend fun login(baseUrl: String, email: String, password: String): Result<AuthLoginResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "${normalizeBaseUrl(baseUrl)}/v1/auth/session"
                val bodyBytes = JSONObject()
                    .put("email", email.trim())
                    .put("password", password)
                    .toString()
                    .toByteArray(StandardCharsets.UTF_8)

                val request = Request.Builder()
                    .url(url)
                    .header("Origin", localOriginHeader ?: normalizeBaseUrl(baseUrl))
                    .header("Idempotency-Key", UUID.randomUUID().toString().lowercase())
                    .post(bodyBytes.toRequestBody(jsonMediaType))
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw parseError(response.code, rawBody)
                    }
                    val obj = JSONObject(rawBody)
                    val refreshCookie = response.headers("Set-Cookie")
                        .firstOrNull { it.startsWith("memento_refresh=") }
                        ?.substringAfter("memento_refresh=")
                        ?.substringBefore(";")
                    val result = AuthLoginResponse(
                        accessToken = obj.getString("accessToken"),
                        expiresAt = obj.getString("expiresAt"),
                        userId = obj.getString("userId"),
                        refreshToken = refreshCookie?.takeIf { it.isNotBlank() },
                    )
                    credentialStore.saveAuthTokens(
                        SecureCredentialStore.StoredAuthTokens(
                            origin = normalizeBaseUrl(baseUrl),
                            accessToken = result.accessToken,
                            expiresAt = result.expiresAt,
                            userId = result.userId,
                            refreshToken = result.refreshToken,
                        ),
                    )
                    result
                }
            }
        }

    suspend fun refreshSession(baseUrl: String): Result<AuthLoginResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val current = credentialStore.loadAuthTokens()?.takeIf { it.origin == normalizeBaseUrl(baseUrl) }
                    ?: throw ApiError(401, "AUTH_REQUIRED", "No saved session to refresh.")
                val refreshToken = current.refreshToken
                    ?: throw ApiError(401, "INVALID_REFRESH_TOKEN", "Refresh token unavailable; please sign in again.")

                val url = "${normalizeBaseUrl(baseUrl)}/v1/auth/refresh"
                val request = Request.Builder()
                    .url(url)
                    .header("Origin", localOriginHeader ?: normalizeBaseUrl(baseUrl))
                    .header("Cookie", "memento_refresh=$refreshToken")
                    .post("{}".toRequestBody(jsonMediaType))
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) throw parseError(response.code, rawBody)
                    val obj = JSONObject(rawBody)
                    val newRefresh = response.headers("Set-Cookie")
                        .firstOrNull { it.startsWith("memento_refresh=") }
                        ?.substringAfter("memento_refresh=")
                        ?.substringBefore(";")
                        ?: throw ApiError(401, "INVALID_REFRESH_TOKEN", "Missing rotated refresh credential.")
                    val result = AuthLoginResponse(
                        accessToken = obj.getString("accessToken"),
                        expiresAt = obj.getString("expiresAt"),
                        userId = obj.getString("userId"),
                        refreshToken = newRefresh,
                    )
                    check(newRefresh.isNotBlank() && result.userId == current.userId && credentialStore.loadAuthTokens() == current)
                    credentialStore.saveAuthTokens(
                        SecureCredentialStore.StoredAuthTokens(
                            origin = normalizeBaseUrl(baseUrl),
                            accessToken = result.accessToken,
                            expiresAt = result.expiresAt,
                            userId = result.userId,
                            refreshToken = result.refreshToken,
                        ),
                        expected = current,
                    )
                    result
                }
            }
        }

    suspend fun logout(baseUrl: String): Result<Unit> = withContext(Dispatchers.IO) {
        val tokens = credentialStore.loadAuthTokens()
        credentialStore.clearAuthTokens()
        if (tokens != null && tokens.origin != runCatching { normalizeBaseUrl(baseUrl) }.getOrNull()) {
            return@withContext Result.failure(IllegalArgumentException("Server changed. Local session cleared."))
        }
        if (tokens == null) return@withContext Result.success(Unit)
        runCatching {
            val request = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/v1/auth/logout")
                .header("Origin", localOriginHeader ?: normalizeBaseUrl(baseUrl))
                .header("Authorization", "Bearer ${tokens.accessToken}")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            httpClient.newCall(request).execute().use {
                if (!it.isSuccessful) throw ApiError(it.code, "LOGOUT_FAILED", "Server logout failed.")
            }
        }
    }

    suspend fun registerDevice(baseUrl: String, deviceName: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tokens = credentialStore.loadAuthTokens()?.takeIf { it.origin == normalizeBaseUrl(baseUrl) }
                    ?: throw ApiError(401, "AUTH_REQUIRED", "Sign in before registering this device.")
                val identity = credentialStore.getOrCreateDeviceIdentity()
                val base = normalizeBaseUrl(baseUrl)

                val list = Request.Builder().url("$base/v1/devices")
                    .header("Authorization", "Bearer ${tokens.accessToken}").get().build()
                val devices = httpClient.newCall(list).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) throw parseError(response.code, raw)
                    JSONObject(raw).getJSONArray("data")
                }
                for (i in 0 until devices.length()) {
                    val known = devices.getJSONObject(i)
                    if (known.getString("deviceId") != identity.deviceId) continue
                    if (known.getString("status") != "ACTIVE" || known.getString("platform") != "ANDROID") {
                        throw ApiError(403, "DEVICE_REVOKED", "Device unavailable.")
                    }
                    credentialStore.completeRegistration(identity.deviceId, tokens)
                    return@runCatching identity.deviceId
                }
                check(!credentialStore.isDeviceRegistered()) { "Registered device could not be verified." }

                // Step 1: request challenge
                val challengeBody = JSONObject()
                    .put("step", "challenge")
                    .put("keyId", identity.keyId)
                    .put("publicKey", identity.publicKeyBase64Url)
                    .toString()
                    .toByteArray(StandardCharsets.UTF_8)

                val challengeReq = Request.Builder()
                    .url("$base/v1/devices")
                    .header("Authorization", "Bearer ${tokens.accessToken}")
                    .header("Idempotency-Key", UUID.randomUUID().toString().lowercase())
                    .post(challengeBody.toRequestBody(jsonMediaType))
                    .build()

                val challenge = httpClient.newCall(challengeReq).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) throw parseError(response.code, raw)
                    JSONObject(raw).getJSONObject("data")
                }

                val challengeId = challenge.getString("challengeId")
                val assignedDeviceId = challenge.getString("deviceId")
                val userId = challenge.getString("userId")
                check(userId == tokens.userId)
                val expiresAt = challenge.getString("expiresAt")
                val nonce = challenge.getString("nonce")

                val proofMessage = DeviceSignatureProtocol.registrationProof(
                    userId = userId,
                    deviceId = assignedDeviceId,
                    keyId = identity.keyId,
                    publicKey = identity.publicKeyBase64Url,
                    expiresAt = expiresAt,
                    nonce = nonce,
                )
                val proofSignature = DeviceSignatureProtocol.signEd25519(identity.seed, proofMessage)

                // Step 2: complete registration with detection capability ONLY
                val completeBody = JSONObject()
                    .put("step", "complete")
                    .put("challengeId", challengeId)
                    .put("signature", proofSignature)
                    .put("deviceId", assignedDeviceId)
                    .put("name", deviceName.take(100).ifBlank { "Android device" })
                    .put("platform", "ANDROID")
                    .put("platformVersion", "API ${Build.VERSION.SDK_INT}")
                    .put("appVersion", appVersion)
                    .put("capabilities", JSONArray(AndroidDeviceCapabilities.PHASE_7_CAPABILITIES))
                    .toString()
                    .toByteArray(StandardCharsets.UTF_8)

                val completeReq = Request.Builder()
                    .url("$base/v1/devices")
                    .header("Authorization", "Bearer ${tokens.accessToken}")
                    .header("Idempotency-Key", UUID.randomUUID().toString().lowercase())
                    .post(completeBody.toRequestBody(jsonMediaType))
                    .build()

                credentialStore.stageRegistration(assignedDeviceId, tokens)
                httpClient.newCall(completeReq).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) throw parseError(response.code, raw)
                    credentialStore.completeRegistration(assignedDeviceId, tokens)
                    assignedDeviceId
                }
            }
        }

    suspend fun pushBatch(
        expectedSession: SecureCredentialStore.StoredAuthTokens,
        baseUrl: String,
        eventKind: String, // "OBSERVATION" | "LIFECYCLE"
        eventJsonList: List<String>,
        cursor: String?,
        idempotencyKey: String,
    ): Result<List<PushResultItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val tokens = credentialStore.loadAuthTokens()?.takeIf { it.origin == normalizeBaseUrl(baseUrl) }
                ?: throw ApiError(401, "AUTH_REQUIRED", "Sign in required to sync.")
            check(tokens == expectedSession && credentialStore.isDeviceRegistered())
            val identity = credentialStore.getOrCreateDeviceIdentity()
            check(credentialStore.loadAuthTokens() == expectedSession)
            val array = JSONArray()
            for (item in eventJsonList) array.put(JSONObject(item))

            val root = JSONObject()
            if (!cursor.isNullOrBlank()) root.put("cursor", cursor)
            if (eventKind == "OBSERVATION") {
                root.put("observations", array)
            } else {
                root.put("events", array)
            }
            val bodyBytes = root.toString().toByteArray(StandardCharsets.UTF_8)
            val target = "/v1/sync/push"
            val headers = DeviceSignatureProtocol.signRequest(
                seed = identity.seed,
                method = "POST",
                target = target,
                body = bodyBytes,
                deviceId = identity.deviceId,
                keyId = identity.keyId,
            )

            val request = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}$target")
                .header("Authorization", "Bearer ${tokens.accessToken}")
                .header("Idempotency-Key", idempotencyKey)
                .header("x-memento-device-id", headers.deviceId)
                .header("x-memento-key-id", headers.keyId)
                .header("x-memento-timestamp", headers.timestamp)
                .header("x-memento-nonce", headers.nonce)
                .header("x-memento-signature", headers.signature)
                .post(bodyBytes.toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw parseError(response.code, raw)
                val dataArr = JSONObject(raw).getJSONObject("data").getJSONArray("results")
                buildList {
                    for (i in 0 until dataArr.length()) {
                        val obj = dataArr.getJSONObject(i)
                        add(
                            PushResultItem(
                                clientEventId = obj.getString("clientEventId"),
                                status = obj.getString("status"),
                                sequence = obj.optString("sequence").takeIf { it.isNotBlank() && it != "null" },
                                errorCode = obj.optString("errorCode").takeIf { it.isNotBlank() && it != "null" },
                            ),
                        )
                    }
                }
            }
        }
    }

    suspend fun pull(
        expectedSession: SecureCredentialStore.StoredAuthTokens,
        baseUrl: String,
        cursor: String?,
        limit: Int = 50,
        observationItemId: String? = null,
    ): Result<PullResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val tokens = credentialStore.loadAuthTokens()?.takeIf { it.origin == normalizeBaseUrl(baseUrl) }
                ?: throw ApiError(401, "AUTH_REQUIRED", "Sign in required to sync.")
            check(tokens == expectedSession && credentialStore.isDeviceRegistered())
            val identity = credentialStore.getOrCreateDeviceIdentity()
            check(credentialStore.loadAuthTokens() == expectedSession)
            val encodedCursor = cursor?.let { java.net.URLEncoder.encode(it, StandardCharsets.UTF_8.name()) }
            val target = (if (encodedCursor != null) {
                "/v1/sync/pull?cursor=$encodedCursor&limit=$limit"
            } else {
                "/v1/sync/pull?limit=$limit"
            }) + if (observationItemId != null) "&includeObservations=true" else ""
            val headers = DeviceSignatureProtocol.signRequest(
                seed = identity.seed,
                method = "GET",
                target = target,
                body = ByteArray(0),
                deviceId = identity.deviceId,
                keyId = identity.keyId,
            )

            val request = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}$target")
                .header("Authorization", "Bearer ${tokens.accessToken}")
                .header("x-memento-device-id", headers.deviceId)
                .header("x-memento-key-id", headers.keyId)
                .header("x-memento-timestamp", headers.timestamp)
                .header("x-memento-nonce", headers.nonce)
                .header("x-memento-signature", headers.signature)
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw parseError(response.code, raw)
                val data = JSONObject(raw).getJSONObject("data")
                val eventsArr = data.getJSONArray("events")
                val events = buildList {
                    for (i in 0 until eventsArr.length()) {
                        val evt = eventsArr.getJSONObject(i)
                        val meta = evt.getJSONObject("metadata")
                        add(
                            PulledLifecycleEvent(
                                eventId = evt.getString("eventId"),
                                sequence = evt.getString("sequence"),
                                itemId = meta.getString("itemId"),
                                version = meta.getInt("version"),
                                state = meta.getString("state"),
                                expiresAtIso = meta.optString("expiresAt").takeIf { it.isNotBlank() && it != "null" },
                                decisionTimezone = meta.optString("decisionTimezone").takeIf { it.isNotBlank() && it != "null" },
                            ),
                        )
                    }
                }
                var observationVersion: Int? = null
                if (observationItemId != null) {
                    val rows = data.getJSONArray("observations")
                    for (i in 0 until rows.length()) {
                        val row = rows.getJSONObject(i)
                        if (row.getString("itemId") == observationItemId &&
                            row.getString("deviceId") == identity.deviceId) {
                            observationVersion = maxOf(observationVersion ?: 0, row.getInt("version"))
                        }
                    }
                }
                PullResponse(
                    matchingObservationVersion = observationVersion,
                    events = events,
                    nextCursor = data.getString("nextCursor"),
                    hasMore = data.getBoolean("hasMore"),
                )
            }
        }
    }

    suspend fun checkHealth(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val api = Retrofit.Builder()
                .baseUrl("${normalizeBaseUrl(baseUrl)}/")
                .client(httpClient)
                .build()
                .create(HealthApi::class.java)
            val response = api.health().execute()
            response.errorBody()?.close()
            response.isSuccessful
        } catch (_: IOException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun normalizeBaseUrl(url: String): String = validatedBackendOrigin(url, BuildConfig.DEBUG)

    private fun parseError(statusCode: Int, rawBody: String): ApiError {
        return try {
            val err = JSONObject(rawBody).optJSONObject("error")
            ApiError(
                httpCode = statusCode,
                code = err?.optString("code")?.ifBlank { "HTTP_$statusCode" } ?: "HTTP_$statusCode",
                detail = err?.optString("message")?.ifBlank { "Request failed." } ?: "Request failed.",
            )
        } catch (_: Exception) {
            ApiError(statusCode, "HTTP_$statusCode", "Backend returned status $statusCode.")
        }
    }
}
