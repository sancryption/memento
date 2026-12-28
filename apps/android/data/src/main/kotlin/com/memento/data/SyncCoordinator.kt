package com.memento.data

import com.memento.core.SecureCredentialStore
import com.memento.data.db.InboxEventEntity
import com.memento.data.db.MementoDatabase
import com.memento.domain.LifecycleState
import com.memento.domain.SyncStatus
import java.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal fun PushResultItem.isConsistent(): Boolean = when (status) {
    "ACCEPTED" -> sequence?.toLongOrNull()?.let { it > 0 } == true && errorCode == null
    "REJECTED" -> sequence == null && !errorCode.isNullOrBlank()
    else -> false
}

data class SyncRunSummary(
    val succeeded: Boolean,
    val pushedAccepted: Int,
    val pushedRejected: Int,
    val pulledApplied: Int,
    val message: String,
    val retryable: Boolean = !succeeded,
)

/**
 * Coordinates durable outbox drain, cursor-based inbox pull, deduplication, and explicit conflict handling.
 * Never marks offline queued work as synced before a committed server response.
 * Never silently overwrites local user intent on conflict.
 */
class SyncCoordinator(
    private val db: MementoDatabase,
    private val credentialStore: SecureCredentialStore,
    private val backendClient: MementoBackendClient,
) {
    private val outboxDao = db.syncOutboxDao()
    private val inboxDao = db.inboxEventDao()
    private val mediaDao = db.observedMediaDao()
    private val deviceDao = db.deviceStateDao()
    private val txDao = db.transactionalDao()

    private companion object {
        val syncLock = Mutex()
    }

    suspend fun runSync(baseUrl: String): SyncRunSummary = syncLock.withLock {
        syncOnce(baseUrl)
    }

    // Conflict review uses a fresh read without advancing the normal inbox cursor.
    suspend fun inspectConflict(itemId: String): ConflictReview = syncLock.withLock { readReview(itemId) }

    suspend fun confirmConflict(review: ConflictReview) = syncLock.withLock {
        check(readReview(review.local.id) == review) { "Decision changed. Review again." }
        db.applyReviewedConflict(review)
    }

    private suspend fun readReview(itemId: String): ConflictReview {
        val session = checkNotNull(credentialStore.loadAuthTokens())
        val identity = credentialStore.getOrCreateDeviceIdentity()
        check(db.storageName == storageFile(session.userId, session.origin, identity.deviceId))
        val head = outboxDao.unresolvedForItem(itemId).first()
        val target = itemId.takeIf { head.eventKind == "OBSERVATION" }
        var remote: PulledLifecycleEvent? = null
        var version: Int? = null
        var cursor: String? = null
        val visited = mutableSetOf<String>()
        while (true) {
            val page = backendClient.pull(session, session.origin, cursor, 100, target).getOrThrow()
            for (event in page.events) {
                if (event.itemId == itemId && event.version >= (remote?.version ?: 0)) remote = event
            }
            page.matchingObservationVersion?.let { version = maxOf(version ?: 0, it) }
            if (!page.hasMore) break
            check(page.nextCursor.isNotBlank() && visited.add(page.nextCursor))
            cursor = page.nextCursor
        }
        check(credentialStore.loadAuthTokens() == session && credentialStore.isDeviceRegistered())
        return db.reviewSnapshot(itemId, remote, version)
    }

    private suspend fun syncOnce(baseUrl: String): SyncRunSummary {
        var tokens = credentialStore.loadAuthTokens()
            ?: return SyncRunSummary(false, 0, 0, 0, "Not signed in. Local library remains available offline.")
        val device = deviceDao.get()
            ?: return SyncRunSummary(false, 0, 0, 0, "Device identity not initialized.")
        val identity = credentialStore.getOrCreateDeviceIdentity()
        if (tokens.origin != runCatching { validatedBackendOrigin(baseUrl, BuildConfig.DEBUG) }.getOrNull() ||
            db.storageName?.let { it != storageFile(tokens.userId, tokens.origin, identity.deviceId) } == true ||
            identity.deviceId != device.deviceId || identity.keyId != device.keyId ||
            !credentialStore.isDeviceRegistered()
        ) {
            return SyncRunSummary(false, 0, 0, 0, "Register this Android device before syncing.")
        }

        if (!Instant.parse(tokens.expiresAt).isAfter(Instant.now().plusSeconds(30))) {
            val refreshed = backendClient.refreshSession(baseUrl).getOrNull()
            if (refreshed == null || refreshed.userId != tokens.userId) {
                deviceDao.upsert(device.copy(lastSyncError = "REFRESH_FAILED"))
                return SyncRunSummary(false, 0, 0, 0, "Session refresh failed.")
            }
            tokens = tokens.copy(accessToken = refreshed.accessToken, expiresAt = refreshed.expiresAt,
                refreshToken = refreshed.refreshToken)
        }
        val nowMs = System.currentTimeMillis()
        var accepted = 0
        var rejected = 0
        var pulled = 0
        var activeCursor = device.lastSyncCursor
        var lastSequence = device.lastSyncSequence

        // Each immutable event is its own retryable request. Pull owns the cursor.
        while (true) {
            val entry = outboxDao.nextSendable() ?: break
            val pushResult = backendClient.pushBatch(
                expectedSession = tokens,
                baseUrl = baseUrl,
                eventKind = entry.eventKind,
                eventJsonList = listOf(entry.payloadJson),
                cursor = null,
                idempotencyKey = entry.idempotencyKey,
            )
            if (pushResult.isFailure) {
                val err = pushResult.exceptionOrNull()
                if (err is kotlinx.coroutines.CancellationException) throw err
                val code = if (err is ApiError) err.code else "OFFLINE"
                if (code in setOf("DEVICE_REVOKED", "DEVICE_KEY_MISMATCH", "DEVICE_NOT_FOUND")) {
                    credentialStore.invalidateRegistration(tokens)
                }
                val msg = when {
                    err is ApiError -> "Sync paused: ${err.code}"
                    else -> "Offline — pending work retained."
                }
                deviceDao.upsert(device.copy(lastSyncError = code))
                return SyncRunSummary(false, accepted, rejected, pulled, msg)
            }

            val res = pushResult.getOrThrow().singleOrNull()
            if (res == null || res.clientEventId != entry.clientEventId ||
                !res.isConsistent()
            ) {
                outboxDao.markResult(entry.clientEventId, "PENDING", "INVALID_ACK", nowMs)
                deviceDao.upsert(device.copy(lastSyncError = "INVALID_ACK"))
                return SyncRunSummary(false, accepted, rejected, pulled, "Invalid acknowledgement. Retry pending.")
            }
            txDao.runInTransaction {
                if (res.status == "ACCEPTED") {
                    outboxDao.markResult(entry.clientEventId, "ACCEPTED", null, nowMs)
                    if (!outboxDao.hasUnresolved(entry.itemId)) {
                        mediaDao.updateSyncStatus(entry.itemId, SyncStatus.SYNCED.name)
                    }
                    accepted++
                } else {
                    val isConflict = res.errorCode == "STALE_VERSION" ||
                        res.errorCode == "DUPLICATE_EVENT_CONFLICT" ||
                        res.errorCode == "ITEM_ID_UNAVAILABLE"
                    outboxDao.markResult(
                        clientEventId = entry.clientEventId,
                        status = if (isConflict) "CONFLICT" else "REJECTED",
                        errorCode = res.errorCode,
                        nowMs = nowMs,
                    )
                    mediaDao.updateSyncStatus(
                        entry.itemId,
                        if (isConflict) SyncStatus.CONFLICT.name else SyncStatus.FAILED.name,
                    )
                    rejected++
                }
            }
        }

        val issues = outboxDao.hasIssues()
        // 2. Pull cursor stream with explicit SYNC_CURSOR_INVALID recovery
        var restartAttempted = false
        while (true) {
            val pullRes = backendClient.pull(tokens, baseUrl, activeCursor, limit = 100)
            if (pullRes.isFailure) {
                val err = pullRes.exceptionOrNull()
                if (err is ApiError && err.code == "SYNC_CURSOR_INVALID" && !restartAttempted) {
                    activeCursor = null
                    restartAttempted = true
                    continue
                }
                if (err is kotlinx.coroutines.CancellationException) throw err
                val code = if (err is ApiError) err.code else "OFFLINE"
                if (code in setOf("DEVICE_REVOKED", "DEVICE_KEY_MISMATCH", "DEVICE_NOT_FOUND")) {
                    credentialStore.invalidateRegistration(tokens)
                }
                deviceDao.upsert(device.copy(lastSyncError = code, lastSyncCursor = activeCursor, lastSyncSequence = lastSequence))
                return SyncRunSummary(
                    succeeded = false,
                    pushedAccepted = accepted,
                    pushedRejected = rejected,
                    pulledApplied = pulled,
                    message = if (err is ApiError) "Pull failed: ${err.code}" else "Offline during pull; local data preserved.",
                )
            }

            val page = pullRes.getOrThrow()
            if (page.nextCursor.isBlank() || page.hasMore && page.nextCursor == activeCursor) {
                deviceDao.upsert(device.copy(lastSyncError = "INVALID_PAGE", lastSyncCursor = activeCursor, lastSyncSequence = lastSequence))
                return SyncRunSummary(false, accepted, rejected, pulled, "Invalid sync page.")
            }
            txDao.runInTransaction {
                for (event in page.events) {
                    if (inboxDao.exists(event.eventId)) continue
                    inboxDao.insertIgnore(
                        InboxEventEntity(
                            owner = db.owner,
                            eventId = event.eventId,
                            sequence = event.sequence,
                            eventType = "LIFECYCLE_TRANSITION",
                            appliedAtEpochMs = nowMs,
                        ),
                    )
                    val existing = mediaDao.getById(event.itemId)
                    if (existing != null && !outboxDao.hasUnresolved(event.itemId) && event.version >= existing.lifecycleVersion) {
                        val nextState = runCatching { LifecycleState.valueOf(event.state) }
                            .getOrDefault(LifecycleState.valueOf(existing.lifecycleState))
                        val nextExpires = event.expiresAtIso?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
                        mediaDao.update(
                            existing.copy(
                                lifecycleState = nextState.name,
                                lifecycleVersion = event.version,
                                keepForever = nextState == LifecycleState.KEPT_FOREVER,
                                expiresAtEpochMs = if (nextState == LifecycleState.KEPT_FOREVER) null else nextExpires ?: existing.expiresAtEpochMs,
                                decisionTimezone = event.decisionTimezone ?: existing.decisionTimezone,
                                syncStatus = SyncStatus.SYNCED.name,
                            ),
                        )
                    }
                    lastSequence = event.sequence
                    pulled++
                }
                activeCursor = page.nextCursor
                deviceDao.upsert(
                    device.copy(
                        registrationStatus = "REGISTERED",
                        lastSyncCursor = activeCursor,
                        lastSyncSequence = lastSequence,
                        lastSyncedAtEpochMs = nowMs,
                        lastSyncError = if (issues) "UNRESOLVED_EVENTS" else null,
                    ),
                )
            }
            if (!page.hasMore) break
        }

        return SyncRunSummary(
            succeeded = !issues,
            retryable = false,
            pushedAccepted = accepted,
            pushedRejected = rejected,
            pulledApplied = pulled,
            message = if (issues) "Pending decisions need review." else "Synced: $accepted pushed, $rejected rejected, $pulled pulled.",
        )
    }
}
