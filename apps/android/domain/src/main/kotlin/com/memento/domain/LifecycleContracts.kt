package com.memento.domain

/**
 * Canonical lifecycle states from Section 8.1 / Section 10.
 * Pure Kotlin domain module — zero Android UI, Room, MediaStore, or WorkManager dependencies.
 */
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

data class MediaCandidate(
    val identityToken: String,
    val displayName: String,
    val byteSize: Long?,
)

data class StableCheck(
    val isStable: Boolean,
    val reasonCode: String? = null,
)

data class TrashRequestResult(
    val succeeded: Boolean,
    val failureCode: String? = null,
)

interface StabilityChecker {
    suspend fun check(candidate: MediaCandidate): StableCheck
}

interface TrashAdapter {
    suspend fun requestTrash(items: List<MediaCandidate>): TrashRequestResult
}
