// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: 818928132fdeafce
package com.memento.generated

enum class Platform {
    WINDOWS,
    ANDROID,
    WEB,
}

enum class DeviceStatus {
    PENDING,
    ACTIVE,
    REVOKED,
    LOST,
    DELETED,
}

enum class MediaType {
    IMAGE,
    VIDEO,
    DOCUMENT,
    OTHER,
}

enum class LifecycleState {
    DETECTED,
    STABILITY_CHECK,
    AWAITING_DECISION,
    ACTIVE,
    EXPIRING_SOON,
    EXPIRED,
    AWAITING_USER_REVIEW,
    USER_CONFIRMED,
    AWAITING_PLATFORM_APPROVAL,
    TRASH_PENDING,
    TRASHED,
    RESTORED,
    MISSING,
    FAILED,
    KEPT_FOREVER,
    PERMANENTLY_DELETED,
    DEVICE_REVOKED,
}

enum class OperationType {
    TRASH,
    RESTORE,
    PERMANENT_DELETE,
    VAULT_UPLOAD,
    VAULT_DELETE,
}

enum class OperationStatus {
    CREATED,
    QUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    EXPIRED,
}

enum class CommandStatus {
    CREATED,
    DELIVERED,
    ACKNOWLEDGED,
    SUCCEEDED,
    FAILED,
    EXPIRED,
    CANCELLED,
}

enum class CleanupBatchStatus {
    OPEN,
    PARTIALLY_CONFIRMED,
    CONFIRMED,
    COMPLETED,
    DISMISSED,
}

enum class SyncDirection {
    PUSH,
    PULL,
}

enum class ConfirmationToken {
    MOVE_TO_RECOVERABLE_TRASH,
}

enum class JobStatus {
    READY,
    LEASED,
    SUCCEEDED,
    RETRY_WAIT,
    DEAD,
    CANCELLED,
}

enum class NotificationChannel {
    IN_APP,
    WINDOWS_LOCAL,
    ANDROID_LOCAL,
    WEB_SSE,
    DEVELOPMENT,
}

enum class VaultStorageKind {
    LOCAL_MANAGED,
    USER_DIRECTORY,
}
data class Credentials(
    val email: String,
    val password: String
)

data class OneTimeSecret(
    val token: String
)

data class ResetPassword(
    val token: String,
    val newPassword: String
)

data class RecentAuthRequest(
    val password: String
)

data class AuthSessionDto(
    val accessToken: String,
    val expiresAt: String,
    val userId: String
)

data class SessionDto(
    val id: String,
    val createdAt: String,
    val expiresAt: String,
    val recentAuthAt: String?
)

data class AcceptedDto(
    val accepted: Boolean
)

data class ErrorDto(
    val code: String,
    val message: String
)

data class EmailDto(
    val email: String
)

data class SessionListDto(
    val data: List<SessionDto>
)
data class LibraryLocation(
    val deviceId: String,
    val availability: String
)

data class LibraryItem(
    val itemId: String,
    val state: String,
    val version: Int,
    val byteSize: String?,
    val expiresAt: String?,
    val decisionTimezone: String,
    val keepForever: Boolean,
    val locations: List<LibraryLocation>
)

data class HistoryEntry(
    val id: String,
    val recordedAt: String,
    val event: String,
    val outcome: String? = null
)

data class LibraryPage(
    val items: List<LibraryItem>,
    val nextCursor: String?
)

data class LibraryEnvelope(
    val data: LibraryPage,
    val requestId: String
)

data class HistoryPage(
    val items: List<HistoryEntry>,
    val nextCursor: String?
)

data class HistoryEnvelope(
    val data: HistoryPage,
    val requestId: String
)

data class AndroidStatusDto(
    val serverOrigin: String,
    val itemId: String,
    val operation: String,
    val expectedVersion: Int,
    val operationId: String? = null,
    val deviceId: String,
    val reviewId: String,
    val expiresAt: String? = null,
    val status: String
)

data class AndroidStatusEnvelope(
    val data: AndroidStatusDto,
    val requestId: String
)

data class AndroidConfirmationRequest(
    val serverOrigin: String,
    val itemId: String,
    val operation: String,
    val expectedVersion: Int,
    val referenceId: String,
    val expectedObservationVersion: Int,
    val reviewId: String
)

data class AndroidFreezeDto(
    val serverOrigin: String,
    val itemId: String,
    val operation: String,
    val expectedVersion: Int,
    val operationId: String,
    val deviceId: String,
    val reviewId: String,
    val expiresAt: String
)

data class AndroidReceiptRequest(
    val serverOrigin: String,
    val itemId: String,
    val operation: String,
    val expectedVersion: Int,
    val operationId: String,
    val receiptId: String,
    val outcome: String
)

data class AndroidDeliveryDto(
    val operationId: String,
    val receiptId: String
)

data class AndroidFreezeEnvelope(
    val data: AndroidFreezeDto,
    val requestId: String
)

data class AndroidDeliveryEnvelope(
    val data: AndroidDeliveryDto,
    val requestId: String
)

data class LifecycleItemDto(
    val itemId: String,
    val version: Int,
    val state: String,
    val isProtected: Boolean,
    val keepForever: Boolean,
    val expiresAt: String?,
    val decisionTimezone: String,
    val expirationStatus: String?
)

data class LifecycleItemEnvelope(
    val data: LifecycleItemDto,
    val requestId: String
)

data class ExpirationDecisionRequest(
    val expectedVersion: Int,
    val preset: String,
    val decisionTimezone: String,
    val durationMinutes: Int? = null,
    val expiresAt: String? = null,
    val localDateTime: String? = null
)

data class KeepForeverRequest(
    val expectedVersion: Int
)

data class CleanupSelectionDto(
    val itemId: String,
    val expectedVersion: Int,
    val expectedObservationVersion: Int
)

data class ConfirmCleanupRequest(
    val selectedItems: List<CleanupSelectionDto>,
    val confirmationText: String
)

data class CleanupOperationAcceptedDto(
    val operationId: String,
    val commandId: String,
    val itemId: String,
    val deviceId: String,
    val status: String,
    val expiresAt: String,
    val expectedVersion: Int
)

data class CleanupConfirmationDto(
    val confirmationId: String,
    val batchId: String,
    val operations: List<CleanupOperationAcceptedDto>
)

data class CleanupConfirmationEnvelope(
    val data: CleanupConfirmationDto,
    val requestId: String
)

data class RestoreCleanupOperationRequest(
    val deviceId: String,
    val expectedVersion: Int
)

data class PermanentlyDeleteCleanupOperationRequest(
    val expectedVersion: Int,
    val confirmationText: String
)

data class LifecycleDecisionDto(
    val itemId: String,
    val version: Int,
    val state: String,
    val keepForever: Boolean,
    val expiresAt: String?,
    val decisionTimezone: String?,
    val resolvedOffset: String?
)

data class LifecycleDecisionEnvelope(
    val data: LifecycleDecisionDto,
    val requestId: String
)

data class LifecycleReviewItemDto(
    val itemId: String,
    val expectedVersion: Int,
    val expectedObservationVersion: Int? = null,
    val expiresAt: String,
    val decisionTimezone: String,
    val byteSize: String?,
    val availability: String
)

data class LifecycleReviewDto(
    val batchId: String,
    val deviceId: String,
    val reviewDate: String,
    val totalCount: Int,
    val knownTotalBytes: String,
    val unknownSizeCount: Int,
    val items: List<LifecycleReviewItemDto>,
    val nextCursor: String?
)

data class LifecycleReviewEnvelope(
    val data: LifecycleReviewDto,
    val requestId: String
)

data class LifecycleReviewReferenceDto(
    val batchId: String,
    val deviceId: String,
    val reviewDate: String
)

data class LifecycleReviewListDto(
    val items: List<LifecycleReviewReferenceDto>,
    val nextCursor: String?
)

data class LifecycleReviewListEnvelope(
    val data: LifecycleReviewListDto,
    val requestId: String
)

data class DeviceSummaryDto(
    val deviceId: String,
    val name: String,
    val platform: String,
    val platformVersion: String,
    val appVersion: String,
    val capabilities: List<String>,
    val status: String,
    val availability: String,
    val lastSeenAt: String?,
    val lastSyncSequence: String,
    val revokedAt: String?
)

data class SignedDeviceCommandDto(
    val commandId: String,
    val deviceId: String,
    val confirmationId: String,
    val itemId: String,
    val expectedVersion: Int,
    val expectedObservationVersion: Int? = null,
    val sourceOperationId: String? = null,
    val recentAuthAt: String? = null,
    val type: String,
    val expiresAt: String,
    val keyId: String,
    val signature: String,
    val status: String
)

data class DeviceCommandAcknowledgement(
    val commandId: String,
    val deviceId: String,
    val resultEventId: String,
    val status: String,
    val clientOccurredAt: String,
    val executionStartedAt: String? = null,
    val expectedVersion: Int,
    val receiptId: String? = null,
    val restoreAvailable: Boolean? = null,
    val failureReason: String? = null
)

data class DeviceChallengeDto(
    val challengeId: String,
    val userId: String,
    val deviceId: String,
    val keyId: String,
    val publicKey: String,
    val expiresAt: String,
    val nonce: String
)

data class DeviceLifecycleEvent(
    val clientEventId: String,
    val itemId: String,
    val baseVersion: Int,
    val action: String,
    val clientOccurredAt: String,
    val clientTimezone: String,
    val idempotencyKey: String,
    val decision: ExpirationDecisionRequest? = null
)

data class DeviceSyncPushRequest(
    val cursor: String? = null,
    val events: List<DeviceLifecycleEvent>? = null,
    val observations: List<DeviceObservationEvent>? = null
)

data class MediaObservation(
    val mediaType: String,
    val byteSize: String,
    val createdAt: String,
    val modifiedAt: String,
    val availability: String
)

data class DeviceObservationEvent(
    val clientEventId: String,
    val itemId: String,
    val baseVersion: Int,
    val clientOccurredAt: String,
    val idempotencyKey: String,
    val observation: MediaObservation
)

data class SyncObservationEvent(
    val eventId: String,
    val clientEventId: String,
    val deviceId: String,
    val sequence: String,
    val eventType: String,
    val itemId: String,
    val version: Int,
    val occurredAt: String,
    val observation: MediaObservation
)

data class DeviceSyncPushResult(
    val clientEventId: String,
    val status: String,
    val sequence: String?,
    val errorCode: String?
)

data class SyncLifecycleMetadata(
    val itemId: String,
    val version: Int,
    val decision: String,
    val fromState: String?,
    val state: String,
    val occurredAt: String,
    val expiresAt: String?,
    val decisionTimezone: String?,
    val clientOccurredAt: String? = null,
    val clientTimezone: String? = null
)

data class SyncLifecycleEvent(
    val eventId: String,
    val clientEventId: String,
    val deviceId: String?,
    val sequence: String,
    val eventType: String,
    val metadata: SyncLifecycleMetadata
)

data class DeviceSyncPullResult(
    val events: List<SyncLifecycleEvent>,
    val nextCursor: String,
    val hasMore: Boolean,
    val observations: List<SyncObservationEvent>? = null
)
interface MementoAuthTransport { suspend fun <T> post(path: String, body: Any?, accessToken: String?, idempotencyKey: String, responseType: Class<T>): T; suspend fun <T> get(path: String, accessToken: String, responseType: Class<T>): T }
class MementoAuthClient(private val transport: MementoAuthTransport) {
    suspend fun registerAccount(body: Credentials, accessToken: String? = null, idempotencyKey: String = java.util.UUID.randomUUID().toString()): AcceptedDto = transport.post("/auth/register", body, accessToken, idempotencyKey, AcceptedDto::class.java)
    suspend fun createAuthSession(body: Credentials, accessToken: String? = null, idempotencyKey: String = java.util.UUID.randomUUID().toString()): AuthSessionDto = transport.post("/auth/session", body, accessToken, idempotencyKey, AuthSessionDto::class.java)
    suspend fun refreshAuthSession(accessToken: String? = null, idempotencyKey: String = java.util.UUID.randomUUID().toString()): AuthSessionDto = transport.post("/auth/refresh", null, accessToken, idempotencyKey, AuthSessionDto::class.java)
    suspend fun logoutSession(accessToken: String? = null, idempotencyKey: String = java.util.UUID.randomUUID().toString()): Unit = transport.post("/auth/logout", null, accessToken, idempotencyKey, Unit::class.java)
    suspend fun verifyEmail(body: OneTimeSecret, accessToken: String? = null, idempotencyKey: String = java.util.UUID.randomUUID().toString()): Unit = transport.post("/auth/verify-email", body, accessToken, idempotencyKey, Unit::class.java)
    suspend fun requestPasswordReset(body: EmailDto, accessToken: String? = null, idempotencyKey: String = java.util.UUID.randomUUID().toString()): AcceptedDto = transport.post("/auth/password-reset/request", body, accessToken, idempotencyKey, AcceptedDto::class.java)
    suspend fun completePasswordReset(body: ResetPassword, accessToken: String? = null, idempotencyKey: String = java.util.UUID.randomUUID().toString()): Unit = transport.post("/auth/password-reset/complete", body, accessToken, idempotencyKey, Unit::class.java)
    suspend fun establishRecentAuthentication(body: RecentAuthRequest, accessToken: String? = null, idempotencyKey: String = java.util.UUID.randomUUID().toString()): Unit = transport.post("/auth/recent", body, accessToken, idempotencyKey, Unit::class.java)
    suspend fun listAuthSessions(accessToken: String): SessionListDto = transport.get("/auth/sessions", accessToken, SessionListDto::class.java)
    suspend fun revokeAuthSession(id: String, accessToken: String, idempotencyKey: String): Unit = transport.post("/auth/sessions/{id}/revoke".replace("{id}", java.net.URLEncoder.encode(id, "UTF-8")), null, accessToken, idempotencyKey, Unit::class.java)
}

object MementoApiContract {
    const val CONTRACT_HASH = "818928132fdeafce"
    const val DEVICE_SIGNATURE_PROTOCOL = "memento-device-signature-v1"
    const val DEVICE_CLOCK_SKEW_MS = 300000
    val OPERATIONS: List<String> = listOf(
        "getHealth",
        "getReadiness",
        "registerAccount",
        "verifyEmail",
        "createAuthSession",
        "logoutSession",
        "refreshAuthSession",
        "requestPasswordReset",
        "completePasswordReset",
        "establishRecentAuthentication",
        "listAuthSessions",
        "revokeAuthSession",
        "listDevices",
        "registerDevice",
        "updateDevice",
        "revokeDevice",
        "rotateDeviceKey",
        "pullDeviceCommands",
        "createDeviceCommand",
        "cancelDeviceCommand",
        "acknowledgeDeviceCommand",
        "getSettings",
        "updateSettings",
        "createExpirationRule",
        "updateExpirationRule",
        "deleteExpirationRule",
        "listHistory",
        "listLibrary",
        "registerMediaItem",
        "getMediaItem",
        "updateMediaExpiration",
        "extendMediaExpiration",
        "keepMediaForever",
        "listCalendar",
        "getCalendarDate",
        "listOpenLifecycleReviews",
        "createCleanupBatch",
        "getCleanupBatch",
        "lookupAndroidCleanup",
        "confirmAndroidCleanup",
        "recordAndroidReceipt",
        "confirmCleanup",
        "skipCleanupItem",
        "restoreOperation",
        "permanentlyDeleteOperation",
        "pushSyncEvents",
        "pullSyncEvents",
        "createVaultUpload",
        "writeVaultCiphertext",
        "completeVaultUpload",
        "getVaultDownload",
        "listNotifications",
        "deleteVaultObject",
        "requestAccountExport",
        "requestAccountDeletion",
    )
}
