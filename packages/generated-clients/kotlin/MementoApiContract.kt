// AUTO-GENERATED FROM packages/contracts — DO NOT EDIT BY HAND.
// Contract hash: fc1a57e3ae965a77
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

object MementoApiContract {
    const val CONTRACT_HASH = "fc1a57e3ae965a77"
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
        "createDeviceCommand",
        "acknowledgeDeviceCommand",
        "getSettings",
        "updateSettings",
        "createExpirationRule",
        "updateExpirationRule",
        "deleteExpirationRule",
        "registerMediaItem",
        "getMediaItem",
        "updateMediaExpiration",
        "extendMediaExpiration",
        "keepMediaForever",
        "listCalendar",
        "getCalendarDate",
        "createCleanupBatch",
        "getCleanupBatch",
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
