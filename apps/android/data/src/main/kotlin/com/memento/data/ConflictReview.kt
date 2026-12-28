package com.memento.data

import com.memento.data.db.MementoDatabase
import com.memento.data.db.ObservedMediaEntity
import com.memento.data.db.SyncOutboxEntity
import com.memento.domain.LifecycleState
import com.memento.domain.SyncStatus
import java.time.Instant
import java.time.ZoneId

/** A review binds the exact local queue and the current account-scoped server revision. */
@ConsistentCopyVisibility
data class ConflictReview internal constructor(
    val local: ObservedMediaEntity,
    internal val queue: List<SyncOutboxEntity>,
    val decision: PulledLifecycleEvent?,
    val observationVersion: Int?,
) {
    val kind get() = queue.first().eventKind
    val affectedCount get() = queue.count { it.eventKind == kind }
}

internal suspend fun MementoDatabase.reviewSnapshot(
    itemId: String,
    decision: PulledLifecycleEvent?,
    observationVersion: Int?,
): ConflictReview {
    val local = checkNotNull(observedMediaDao().getById(itemId))
    val queue = syncOutboxDao().unresolvedForItem(itemId)
    val first = queue.first()
    check(first.status in setOf("CONFLICT", "REJECTED"))
    check(first.lastErrorCode !in setOf("ITEM_ID_UNAVAILABLE", "DUPLICATE_EVENT_CONFLICT"))
    when (first.eventKind) {
        "LIFECYCLE" -> {
            check(decision?.itemId == itemId && decision.version >= first.baseVersion)
            checkNotNull(decision)
            val state = LifecycleState.valueOf(decision.state)
            check(state in setOf(LifecycleState.ACTIVE, LifecycleState.KEPT_FOREVER,
                LifecycleState.EXPIRED, LifecycleState.AWAITING_USER_REVIEW))
            if (state != LifecycleState.KEPT_FOREVER) Instant.parse(checkNotNull(decision.expiresAtIso))
            decision.decisionTimezone?.let { ZoneId.of(it) }
        }
        "OBSERVATION" -> check(first.lastErrorCode == "STALE_VERSION" &&
            first.baseVersion > 0 && observationVersion != null && observationVersion > first.baseVersion)
        else -> error("Unknown event type")
    }
    return ConflictReview(local, queue, decision, observationVersion)
}

internal suspend fun MementoDatabase.applyReviewedConflict(review: ConflictReview) {
    transactionalDao().runInTransaction {
        val item = review.local
        val queue = syncOutboxDao()
        check(review == reviewSnapshot(item.id, review.decision, review.observationVersion))
        check(queue.supersede(item.id, review.kind, System.currentTimeMillis()) == review.affectedCount)
        val next = if (review.kind == "LIFECYCLE") {
            val remote = checkNotNull(review.decision)
            val keep = remote.state == LifecycleState.KEPT_FOREVER.name
            item.copy(lifecycleVersion = remote.version, lifecycleState = remote.state,
                keepForever = keep, expiresAtEpochMs = if (keep) null else Instant.parse(remote.expiresAtIso).toEpochMilli(),
                decisionTimezone = remote.decisionTimezone ?: item.decisionTimezone, isNewlyDetected = false)
        } else {
            val base = checkNotNull(review.observationVersion)
            val now = Instant.now()
            MediaRepository(this).enqueueObservationOutbox(item, base, now.toEpochMilli(), now.toString())
            item.copy(observationVersion = Math.addExact(base, 1))
        }
        val status = if (queue.hasUnresolved(item.id)) SyncStatus.PENDING_SYNC else SyncStatus.SYNCED
        observedMediaDao().update(next.copy(syncStatus = status.name))
    }
}
