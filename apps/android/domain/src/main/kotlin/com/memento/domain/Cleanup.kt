package com.memento.domain

import java.time.Instant
import java.time.ZoneId

enum class LocalAction { TRASH, RESTORE }
enum class CleanupBlock {
    WRONG_SCOPE, STALE, PROTECTED, CONFLICT, NOT_DUE, BUSY, IDENTITY, PERMISSION,
    UNAVAILABLE, RESTORE_UNAVAILABLE, DESTINATION_CONFLICT, ONLINE_CONFIRMATION_REQUIRED,
    UNQUALIFIED_PROVIDER, DISABLED
}

data class CleanupScope(val account: String, val origin: String, val device: String)
data class ProviderEvidence(
    val uri: String, val volume: String, val providerVersion: String, val generationAdded: Long,
    val generationModified: Long, val identity: String, val permission: PermissionAccessLevel,
    val readable: Boolean, val stable: Boolean, val safeLocation: Boolean, val trashed: Boolean,
)
data class CleanupReview(
    val scope: CleanupScope, val reviewId: String, val referenceId: String, val itemId: String,
    val action: LocalAction, val version: Int, val observationVersion: Int, val evidence: ProviderEvidence,
    val state: LifecycleState, val bytes: Long?, val requestedAt: Instant, val zone: ZoneId,
    val expiresAt: Instant?, val recoverable: Boolean,
) {
    val requiresAndroidApproval = true
}

data class CurrentItem(
    val scope: CleanupScope, val itemId: String, val version: Int, val observationVersion: Int,
    val state: LifecycleState, val expiresAt: Instant?, val sync: SyncStatus, val protected: Boolean,
    val keepForever: Boolean, val inFlight: Boolean, val evidence: ProviderEvidence?,
    val verifiedTrashOperation: String? = null, val destinationClear: Boolean = false,
)

data class OnlineFreeze(val review: CleanupReview, val operationId: String, val frozenVersion: Int, val until: Instant)

object CleanupPolicy {
    fun review(r: CleanupReview, live: CurrentItem, now: Instant): CleanupBlock? {
        val e = live.evidence ?: return CleanupBlock.UNAVAILABLE
        return when {
            live.scope != r.scope || live.itemId != r.itemId -> CleanupBlock.WRONG_SCOPE
            live.protected || live.keepForever -> CleanupBlock.PROTECTED
            live.sync != SyncStatus.SYNCED -> CleanupBlock.CONFLICT
            live.inFlight -> CleanupBlock.BUSY
            live.version != r.version || live.observationVersion != r.observationVersion ||
                live.state != r.state || live.expiresAt != r.expiresAt -> CleanupBlock.STALE
            e.permission != PermissionAccessLevel.FULL_ACCESS || !e.readable -> CleanupBlock.PERMISSION
            e != r.evidence || e.identity.isBlank() || e.providerVersion.isBlank() || e.volume.isBlank() ||
                e.generationAdded <= 0 || e.generationModified < e.generationAdded ||
                !e.stable || !e.safeLocation -> CleanupBlock.IDENTITY
            !r.recoverable -> CleanupBlock.UNAVAILABLE
            r.action == LocalAction.TRASH -> if (r.state == LifecycleState.AWAITING_USER_REVIEW &&
                !e.trashed && r.expiresAt != null && r.expiresAt <= now) null else CleanupBlock.NOT_DUE
            !e.trashed || r.state != LifecycleState.TRASHED || live.verifiedTrashOperation != r.referenceId ||
                r.referenceId.isBlank() -> CleanupBlock.RESTORE_UNAVAILABLE
            !live.destinationClear -> CleanupBlock.DESTINATION_CONFLICT
            else -> null
        }
    }

    // The live snapshot is local. The server freeze advances only the trash lifecycle version.
    fun beforeApproval(r: CleanupReview, live: CurrentItem, now: Instant, fresh: OnlineFreeze?): CleanupBlock? {
        if (fresh == null || fresh.review != r || fresh.operationId.isBlank() || fresh.until <= now ||
            fresh.frozenVersion != r.version + (if (r.action == LocalAction.TRASH) 1 else 0))
            return CleanupBlock.ONLINE_CONFIRMATION_REQUIRED
        return review(r, live, now)
    }
}
