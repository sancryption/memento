package com.memento.app.ui.state

import android.content.Context
import com.memento.core.SecureCredentialStore
import com.memento.data.MediaRepository
import com.memento.data.MementoBackendClient
import com.memento.data.db.CleanupEntry
import com.memento.data.db.Confirmation
import com.memento.data.db.MementoDatabase
import com.memento.domain.*
import com.memento.media.CleanupGate
import com.memento.media.MediaStorePreflight
import java.time.Instant
import java.security.MessageDigest

/** Foreground boundary. No worker or notification holds this coordinator. */
internal class CleanupReviewCoordinator(
    context: Context,
    private val db: MementoDatabase,
    private val repository: MediaRepository,
    private val credentials: SecureCredentialStore,
    private val client: MementoBackendClient,
) {
    private val provider = MediaStorePreflight(context)

    private suspend fun current(id: String): CurrentItem? {
        val item = repository.cleanupSnapshot(id) ?: return null
        val evidence = provider.inspect(item)
        val (session, identity) = credentials.libraryIdentity()
        if (session == null || session.userId != db.owner.scopeAccount || session.origin != db.owner.scopeOrigin ||
            identity.deviceId != db.owner.scopeDevice || repository.cleanupSnapshot(id) != item) return null
        return CurrentItem(CleanupScope(session.userId, session.origin, identity.deviceId),
            id, item.lifecycleVersion, item.observationVersion, item.lifecycleState, item.expiresAtInstant,
            item.syncStatus, item.isProtected, item.keepForever, db.cleanupJournal().busy(id, item.identityToken),
            evidence)
    }

    suspend fun review(r: CleanupReview): CleanupBlock? {
        val live = current(r.itemId) ?: return CleanupBlock.UNAVAILABLE
        return CleanupGate.review(r, live, Instant.now())
    }

    // A caller must supply the exact review displayed for a single explicit foreground confirmation.
    suspend fun confirm(r: CleanupReview): CleanupBlock {
        review(r)?.let { return it }
        val journal = db.cleanupJournal()
        val digest = MessageDigest.getInstance("SHA-256").digest(r.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
        val version = r.version + if (r.action == LocalAction.TRASH) 1 else 0
        journal.begin(CleanupEntry(r.reviewId, db.owner, r.reviewId, r.referenceId, r.itemId, r.action,
            r.version, version, r.observationVersion, r.evidence.identity, digest, 0, System.currentTimeMillis()))
        val freeze = try {
            client.confirmReview(r)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val rejected = error is com.memento.data.ApiError && error.httpCode == 409 &&
                error.code in setOf("STALE_VERSION", "CLEANUP_UNSUPPORTED")
            journal.resolve(r.reviewId, if (rejected) Confirmation.REJECTED else Confirmation.UNKNOWN,
                null, null, null, System.currentTimeMillis())
            return if (rejected) CleanupBlock.STALE else CleanupBlock.ONLINE_CONFIRMATION_REQUIRED
        }
        if (freeze.frozenVersion != version) return CleanupBlock.CONFLICT
        val now = Instant.now()
        val expired = freeze.until <= now
        journal.resolve(r.reviewId, if (expired) Confirmation.EXPIRED else Confirmation.ACCEPTED,
            freeze.operationId, freeze.until.toEpochMilli(), null, now.toEpochMilli())
        return if (expired) CleanupBlock.STALE else CleanupBlock.UNQUALIFIED_PROVIDER
    }
}
