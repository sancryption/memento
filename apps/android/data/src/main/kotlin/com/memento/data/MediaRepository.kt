package com.memento.data

import com.memento.data.db.AppPreferenceEntity
import com.memento.data.db.DeviceStateEntity
import com.memento.data.db.MementoDatabase
import com.memento.data.db.ObservationCheckpointEntity
import com.memento.data.db.ObservedMediaEntity
import com.memento.data.db.SyncOutboxEntity
import com.memento.domain.AndroidDeviceCapabilities
import com.memento.domain.ExpirationPreset
import com.memento.domain.ExpirationResolutionResult
import com.memento.domain.ExpirationResolver
import com.memento.domain.LifecycleState
import com.memento.domain.MediaItem
import com.memento.domain.MediaType
import com.memento.domain.ObservationAvailability
import com.memento.domain.PermissionAccessLevel
import com.memento.domain.SyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

data class IncomingObservation(
    val itemId: String,
    val identityToken: String,
    val contentUri: String,
    val volumeName: String,
    val mediaStoreId: Long,
    val displayName: String,
    val mimeType: String,
    val mediaType: MediaType,
    val byteSize: Long?,
    val widthPx: Int?,
    val heightPx: Int?,
    val durationMs: Long?,
    val relativePath: String?,
    val dateAddedEpochMs: Long,
    val dateModifiedEpochMs: Long,
    val generationModified: Long?,
    val generationAdded: Long? = null,
)

data class VolumeCheckpointInput(
    val volumeName: String,
    val lastGenerationModified: Long,
    val lastDateModifiedSeconds: Long,
    val permissionAccessLevel: PermissionAccessLevel,
    val volumeAvailable: Boolean,
    val lastErrorCode: String?,
    val providerVersion: String? = null,
)

data class ReconciliationSummary(
    val insertedCount: Int,
    val updatedCount: Int,
    val markedMissingCount: Int,
    val freshCaptureIds: Set<String>,
)

class ScanSuperseded : Exception()

class MediaRepository(private val db: MementoDatabase) {
    private val mediaDao = db.observedMediaDao()
    private val deviceDao = db.deviceStateDao()
    private val outboxDao = db.syncOutboxDao()
    private val checkpointDao = db.observationCheckpointDao()
    private val prefDao = db.appPreferenceDao()
    private val txDao = db.transactionalDao()

    suspend fun cleanupSnapshot(id: String): MediaItem? {
        val row = mediaDao.getById(id) ?: return null
        if (row.owner != db.owner || row.availability != ObservationAvailability.AVAILABLE.name ||
            outboxDao.hasUnresolved(id)) return null
        return row.toDomain()
    }

    suspend fun pendingCapture(id: String): MediaItem? {
        val row = mediaDao.getById(id) ?: return null
        if (row.owner != db.owner) return null
        return row.toDomain().takeIf(com.memento.domain.LibraryProjector::isPendingCapture)
    }

    fun observeCaptures(): Flow<List<MediaItem>> = with(db.owner) {
        mediaDao.captureCandidates(scopeAccount, scopeOrigin, scopeDevice).map { rows ->
            com.memento.domain.LibraryProjector.intakeQueue(rows.map { it.toDomain() })
        }
    }

    // A one-shot read inside a decision must use the transaction's connection directly.
    suspend fun pendingCaptures(): List<MediaItem> = with(db.owner) {
        val rows = mediaDao.captureSnapshot(scopeAccount, scopeOrigin, scopeDevice)
        com.memento.domain.LibraryProjector.intakeQueue(rows.map { it.toDomain() })
    }

    fun observeMediaItems(): Flow<List<MediaItem>> =
        mediaDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    fun observeDeviceState(): Flow<DeviceStateEntity?> = deviceDao.observe()

    fun observePendingOutboxCount(): Flow<Int> = outboxDao.observePendingCount()

    fun observeConflictCount(): Flow<Int> = outboxDao.observeConflictCount()

    fun observeFailedOutboxCount(): Flow<Int> = outboxDao.observeFailedCount()

    fun observeOutboxIssues(): Flow<List<SyncOutboxEntity>> = outboxDao.observeIssues()

    fun observeCheckpoints(): Flow<List<ObservationCheckpointEntity>> = checkpointDao.observeAll()

    fun observePreferences(): Flow<AppPreferences> =
        prefDao.observe().map { entity ->
            if (entity == null) {
                AppPreferences()
            } else {
                AppPreferences(
                    themeMode = ThemeMode.fromWire(entity.themeMode),
                    reducedMotionOverride = entity.reducedMotionOverride,
                    privacyBlurThumbnails = entity.privacyBlurThumbnails,
                    decisionTimezone = entity.decisionTimezone,
                    introCompleted = entity.introCompleted,
                    backendBaseUrl = entity.backendBaseUrl,
                )
            }
        }

    suspend fun getPreferences(): AppPreferences {
        val entity = prefDao.get() ?: return AppPreferences()
        return AppPreferences(
            themeMode = ThemeMode.fromWire(entity.themeMode),
            reducedMotionOverride = entity.reducedMotionOverride,
            privacyBlurThumbnails = entity.privacyBlurThumbnails,
            decisionTimezone = entity.decisionTimezone,
            introCompleted = entity.introCompleted,
            backendBaseUrl = entity.backendBaseUrl,
        )
    }

    suspend fun savePreferences(prefs: AppPreferences) {
        prefDao.upsert(
            AppPreferenceEntity(
                owner = db.owner,
                themeMode = prefs.themeMode.wireName,
                reducedMotionOverride = prefs.reducedMotionOverride,
                privacyBlurThumbnails = prefs.privacyBlurThumbnails,
                decisionTimezone = prefs.decisionTimezone,
                introCompleted = prefs.introCompleted,
                backendBaseUrl = prefs.backendBaseUrl.trim().trimEnd('/'),
            ),
        )
    }

    suspend fun ensureDeviceState(deviceId: String, keyId: String, fingerprint: String) {
        val existing = deviceDao.get()
        if (existing == null || existing.deviceId != deviceId || existing.keyId != keyId) {
            deviceDao.upsert(
                DeviceStateEntity(
                    owner = db.owner,
                    deviceId = deviceId,
                    keyId = keyId,
                    fingerprint = fingerprint,
                    registrationStatus = "LOCAL_ONLY",
                    capabilitiesJson = JSONArray(AndroidDeviceCapabilities.PHASE_7_CAPABILITIES).toString(),
                    lastSyncCursor = null,
                    lastSyncSequence = "0",
                    lastSyncedAtEpochMs = null,
                    lastSyncError = null,
                ),
            )
        }
    }

    suspend fun checkGrant(volume: String, readable: Set<String>, error: String?) {
        require(volume.startsWith("grant-"))
        txDao.runInTransaction {
            for (row in mediaDao.getVolume(volume)) {
                if (row.identityToken in readable) continue
                val status = if (error == "GRANT_REVOKED") ObservationAvailability.PERMISSION_REQUIRED
                    else ObservationAvailability.UNAVAILABLE
                mediaDao.markAvailability(row.id, status.name, System.currentTimeMillis())
            }
        }
    }

    suspend fun scanCheckpoints() = checkpointDao.getAll().associateBy { it.volumeName }

    suspend fun getVolumeCheckpoints(): Map<String, Pair<Long, Long>> =
        checkpointDao.getAll().associate { it.volumeName to (it.lastGenerationModified to it.lastDateModifiedSeconds) }

    /**
     * Atomically applies discovered observations, writes outbox events for new/changed metadata,
     * updates volume checkpoints, and marks missing items only when [activeIdentityTokens] represents
     * a complete successful full reconciliation across all volumes.
     */
    suspend fun applyReconciliation(
        observations: List<IncomingObservation>,
        checkpoints: List<VolumeCheckpointInput>,
        activeIdentityTokens: Set<String>?,
        defaultTimezone: String = ZoneId.systemDefault().id,
        nowMs: Long = System.currentTimeMillis(),
        enqueueOutbox: Boolean = true,
        expectedCheckpoints: Map<String, com.memento.data.db.ObservationCheckpointEntity>? = null,
    ): ReconciliationSummary {
        val fresh = mutableSetOf<String>()
        var inserted = 0
        var updated = 0
        var markedMissing = 0
        val nowIso = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(nowMs))

        txDao.runInTransaction {
            val previous = scanCheckpoints()
            // A full inventory may finish after a newer capture commit. Never roll
            // back its watermark or mark the new row missing from an older snapshot.
            if (expectedCheckpoints != null && previous != expectedCheckpoints) throw ScanSuperseded()
            val coverage = checkpoints.associateBy { it.volumeName }
            // Stay below SQLite's bind limit and use the scoped identity index.
            for (batch in observations.chunked(400)) {
                val scope = db.owner
                val known = mediaDao.getByTokens(scope.scopeAccount, scope.scopeOrigin, scope.scopeDevice,
                    batch.map { it.identityToken }).associateByTo(mutableMapOf()) { it.identityToken }
                // Partial coverage cannot prove removal. A changed identity at the same
                // URI does prove the old preview must no longer use that locator.
                if (activeIdentityTokens == null) {
                    for ((volume, rows) in batch.filterNot { it.volumeName.startsWith("grant-") }.groupBy { it.volumeName }) {
                        val byUri = rows.associateBy { it.contentUri }
                        val current = mediaDao.currentCoordinates(scope.scopeAccount, scope.scopeOrigin,
                            scope.scopeDevice, volume, rows.map { it.mediaStoreId })
                        for (prior in current) {
                            val candidate = byUri[prior.contentUri] ?: continue
                            if (candidate.identityToken != prior.identityToken) {
                                mediaDao.markAvailability(prior.id, ObservationAvailability.UNAVAILABLE.name, nowMs)
                            }
                        }
                    }
                }
                for (obs in batch) {
                    val existing = known[obs.identityToken]
                    if (existing == null) {
                        val entity = ObservedMediaEntity(
                            owner = db.owner,
                            id = obs.itemId,
                            identityToken = obs.identityToken,
                            contentUri = obs.contentUri,
                            volumeName = obs.volumeName,
                            mediaStoreId = obs.mediaStoreId,
                            displayName = obs.displayName,
                            mimeType = obs.mimeType,
                            mediaType = obs.mediaType.name,
                            byteSize = obs.byteSize,
                            widthPx = obs.widthPx,
                            heightPx = obs.heightPx,
                            durationMs = obs.durationMs,
                            relativePath = obs.relativePath,
                            dateAddedEpochMs = obs.dateAddedEpochMs,
                            dateModifiedEpochMs = obs.dateModifiedEpochMs,
                            generationModified = obs.generationModified,
                            lifecycleState = LifecycleState.AWAITING_DECISION.name,
                            lifecycleVersion = 1,
                            observationVersion = 1,
                            keepForever = false,
                            isProtected = false,
                            expiresAtEpochMs = null,
                            decisionTimezone = defaultTimezone,
                            availability = ObservationAvailability.AVAILABLE.name,
                            syncStatus = if (enqueueOutbox) SyncStatus.PENDING_SYNC.name else SyncStatus.LOCAL_ONLY.name,
                            isNewlyDetected = coverage[obs.volumeName]?.let { scan ->
                                val prior = previous[obs.volumeName]
                                val added = obs.generationAdded
                                // Only first inserts reach here. A scan can pass GENERATION_ADDED
                                // while IS_PENDING hides the row. Publishing advances MODIFIED.
                                val published = obs.generationModified ?: added
                                scan.volumeAvailable && scan.lastErrorCode == null &&
                                    scan.permissionAccessLevel == PermissionAccessLevel.FULL_ACCESS &&
                                    prior != null && prior.providerVersion != null &&
                                    prior.providerVersion == scan.providerVersion && added != null &&
                                    published != null && added > 0 && added <= published &&
                                    published > prior.lastGenerationModified && published <= scan.lastGenerationModified
                            } == true,
                            firstObservedAtEpochMs = nowMs,
                            lastVerifiedAtEpochMs = nowMs,
                        )
                        mediaDao.insert(entity)
                        if (entity.isNewlyDetected) fresh.add(entity.id)
                        known[obs.identityToken] = entity
                        inserted++
                        if (enqueueOutbox && (obs.mediaType == MediaType.IMAGE || obs.mediaType == MediaType.VIDEO)) {
                            enqueueObservationOutbox(entity, baseVersion = 0, nowMs = nowMs, nowIso = nowIso)
                        }
                    } else {
                        val publicChange = existing.byteSize != obs.byteSize ||
                            existing.dateModifiedEpochMs != obs.dateModifiedEpochMs ||
                            existing.availability != ObservationAvailability.AVAILABLE.name
                        val metadataChanged = publicChange || existing.contentUri != obs.contentUri ||
                            existing.displayName != obs.displayName
                        if (metadataChanged) {
                            val nextObsVersion = existing.observationVersion + if (publicChange) 1 else 0
                            val restoredAvailability = ObservationAvailability.AVAILABLE.name
                            val updatedEntity = existing.copy(
                                contentUri = obs.contentUri,
                                displayName = obs.displayName,
                                mimeType = obs.mimeType,
                                byteSize = obs.byteSize,
                                widthPx = obs.widthPx,
                                heightPx = obs.heightPx,
                                durationMs = obs.durationMs,
                                relativePath = obs.relativePath,
                                dateModifiedEpochMs = obs.dateModifiedEpochMs,
                                generationModified = obs.generationModified,
                                observationVersion = nextObsVersion,
                                availability = restoredAvailability,
                                syncStatus = if (enqueueOutbox && publicChange) SyncStatus.PENDING_SYNC.name else existing.syncStatus,
                                lastVerifiedAtEpochMs = nowMs,
                            )
                            mediaDao.update(updatedEntity)
                            known[obs.identityToken] = updatedEntity
                            updated++
                            if (enqueueOutbox && publicChange && (obs.mediaType == MediaType.IMAGE || obs.mediaType == MediaType.VIDEO)) {
                                enqueueObservationOutbox(updatedEntity, baseVersion = existing.observationVersion, nowMs = nowMs, nowIso = nowIso)
                            }
                        }
                    }
                }
            }

            if (activeIdentityTokens != null) {
                val coveredVolumes = checkpoints.filter {
                    it.volumeAvailable && it.lastErrorCode == null &&
                        it.permissionAccessLevel == PermissionAccessLevel.FULL_ACCESS
                }.mapTo(mutableSetOf()) { it.volumeName }
                val allExisting = mediaDao.getAllSnapshot()
                for (existing in allExisting) {
                    if (existing.volumeName in coveredVolumes && existing.availability in setOf(ObservationAvailability.AVAILABLE.name, ObservationAvailability.UNAVAILABLE.name) &&
                        !activeIdentityTokens.contains(existing.identityToken)
                    ) {
                        val missing = existing.copy(
                            availability = ObservationAvailability.MISSING.name,
                            lastVerifiedAtEpochMs = nowMs,
                            observationVersion = existing.observationVersion + 1,
                            syncStatus = if (enqueueOutbox) SyncStatus.PENDING_SYNC.name else existing.syncStatus,
                        )
                        mediaDao.update(missing)
                        if (enqueueOutbox && existing.mediaType in setOf(MediaType.IMAGE.name, MediaType.VIDEO.name)) {
                            enqueueObservationOutbox(missing, existing.observationVersion, nowMs, nowIso)
                        }
                        markedMissing++
                    }
                }
            }

            for (cp in checkpoints) {
                if (!cp.volumeAvailable || cp.lastErrorCode != null || cp.permissionAccessLevel != PermissionAccessLevel.FULL_ACCESS) continue
                checkpointDao.upsert(
                    ObservationCheckpointEntity(
                        owner = db.owner,
                        volumeName = cp.volumeName,
                        providerVersion = cp.providerVersion,
                        lastGenerationModified = cp.lastGenerationModified,
                        lastDateModifiedSeconds = cp.lastDateModifiedSeconds,
                        lastReconciledAtEpochMs = nowMs,
                        permissionAccessLevel = cp.permissionAccessLevel.name,
                        volumeAvailable = cp.volumeAvailable,
                        lastErrorCode = cp.lastErrorCode,
                    ),
                )
            }
        }
        return ReconciliationSummary(inserted, updated, markedMissing, fresh)
    }

    suspend fun clearNewlyDetectedFlags() {
        mediaDao.clearNewlyDetectedFlags()
    }

    /**
     * Atomically assigns an expiration schedule and writes a durable lifecycle outbox event.
     * Expiration NEVER deletes or trashes the underlying file.
     */
    suspend fun assignExpiration(
        itemId: String,
        preset: ExpirationPreset,
        decisionTimezone: String,
        durationMinutes: Long? = null,
        explicitExpiresAt: Instant? = null,
        localDateTime: LocalDateTime? = null,
        now: Instant = Instant.now(),
        expectedVersion: Int? = null,
    ): Result<MediaItem> {
        val resolution = ExpirationResolver.resolve(
            preset = preset,
            decisionTimezone = decisionTimezone,
            now = now,
            durationMinutes = durationMinutes,
            explicitExpiresAt = explicitExpiresAt,
            localDateTime = localDateTime,
        )
        if (resolution is ExpirationResolutionResult.Error) {
            return Result.failure(IllegalArgumentException(resolution.message))
        }
        val resolved = (resolution as ExpirationResolutionResult.Success).resolved

        var updatedDomain: MediaItem? = null
        var error: Throwable? = null
        txDao.runInTransaction {
            val entity = mediaDao.getById(itemId)
            if (entity == null) {
                error = IllegalStateException("Item is no longer present in local index.")
                return@runInTransaction
            }
            if (expectedVersion != null && (entity.lifecycleVersion != expectedVersion ||
                    entity.availability != ObservationAvailability.AVAILABLE.name)) {
                error = IllegalStateException("Item changed or unavailable. Review it again.")
                return@runInTransaction
            }
            val current = entity.toDomain()
            if (!ExpirationResolver.canModifyExpiration(current)) {
                error = IllegalStateException("This item's lifecycle state cannot be rescheduled right now.")
                return@runInTransaction
            }

            if (current.lifecycleState == LifecycleState.ACTIVE &&
                entity.expiresAtEpochMs == resolved.expiresAt.toEpochMilli() &&
                entity.decisionTimezone == resolved.decisionTimezone
            ) {
                updatedDomain = current
                return@runInTransaction
            }
            val baseVersion = entity.lifecycleVersion
            val action = if (current.lifecycleState == LifecycleState.AWAITING_USER_REVIEW) "EXTEND" else "SCHEDULE"
            val updatedEntity = entity.copy(
                lifecycleState = LifecycleState.ACTIVE.name,
                lifecycleVersion = baseVersion + 1,
                keepForever = false,
                expiresAtEpochMs = resolved.expiresAt.toEpochMilli(),
                decisionTimezone = resolved.decisionTimezone,
                syncStatus = SyncStatus.PENDING_SYNC.name,
                isNewlyDetected = false,
                lastVerifiedAtEpochMs = now.toEpochMilli(),
            )
            mediaDao.update(updatedEntity)

            val clientEventId = UUID.randomUUID().toString().lowercase()
            val idempotencyKey = "and-lc-$clientEventId"
            val nowIso = DateTimeFormatter.ISO_INSTANT.format(now)
            val expiresIso = DateTimeFormatter.ISO_INSTANT.format(resolved.expiresAt)
            val payload = JSONObject().apply {
                put("clientEventId", clientEventId)
                put("itemId", entity.id)
                put("baseVersion", baseVersion)
                put("action", action)
                put("clientOccurredAt", nowIso)
                put("clientTimezone", resolved.decisionTimezone)
                put("idempotencyKey", idempotencyKey)
                put(
                    "decision",
                    JSONObject().apply {
                        put("expectedVersion", baseVersion)
                        put("preset", "CUSTOM")
                        put("expiresAt", expiresIso)
                        put("decisionTimezone", resolved.decisionTimezone)
                    },
                )
            }
            outboxDao.insertIgnore(
                SyncOutboxEntity(
                    owner = db.owner,
                    clientEventId = clientEventId,
                    itemId = entity.id,
                    eventKind = "LIFECYCLE",
                    baseVersion = baseVersion,
                    idempotencyKey = idempotencyKey,
                    payloadJson = payload.toString(),
                    status = "PENDING",
                    attemptCount = 0,
                    lastErrorCode = null,
                    createdAtEpochMs = now.toEpochMilli(),
                    updatedAtEpochMs = now.toEpochMilli(),
                ),
            )
            updatedDomain = updatedEntity.toDomain()
        }

        return if (error != null) {
            Result.failure(error!!)
        } else {
            Result.success(updatedDomain!!)
        }
    }

    suspend fun markKeepForever(itemId: String, now: Instant = Instant.now(), expectedVersion: Int? = null): Result<MediaItem> {
        var updatedDomain: MediaItem? = null
        var error: Throwable? = null
        txDao.runInTransaction {
            val entity = mediaDao.getById(itemId)
            if (entity == null) {
                error = IllegalStateException("Item is no longer present in local index.")
                return@runInTransaction
            }
            if (expectedVersion != null && (entity.lifecycleVersion != expectedVersion ||
                    entity.availability != ObservationAvailability.AVAILABLE.name)) {
                error = IllegalStateException("Item changed or unavailable. Review it again.")
                return@runInTransaction
            }
            val current = entity.toDomain()
            if (current.lifecycleState == LifecycleState.KEPT_FOREVER && current.keepForever) {
                updatedDomain = current
                return@runInTransaction
            }
            if (!ExpirationResolver.canModifyExpiration(current)) {
                error = IllegalStateException("This item cannot be changed to Keep Forever in its current state.")
                return@runInTransaction
            }
            val baseVersion = entity.lifecycleVersion
            val updatedEntity = entity.copy(
                lifecycleState = LifecycleState.KEPT_FOREVER.name,
                lifecycleVersion = baseVersion + 1,
                keepForever = true,
                expiresAtEpochMs = null,
                syncStatus = SyncStatus.PENDING_SYNC.name,
                isNewlyDetected = false,
                lastVerifiedAtEpochMs = now.toEpochMilli(),
            )
            mediaDao.update(updatedEntity)

            val clientEventId = UUID.randomUUID().toString().lowercase()
            val idempotencyKey = "and-kf-$clientEventId"
            val nowIso = DateTimeFormatter.ISO_INSTANT.format(now)
            val payload = JSONObject().apply {
                put("clientEventId", clientEventId)
                put("itemId", entity.id)
                put("baseVersion", baseVersion)
                put("action", "KEEP_FOREVER")
                put("clientOccurredAt", nowIso)
                put("clientTimezone", entity.decisionTimezone)
                put("idempotencyKey", idempotencyKey)
            }
            outboxDao.insertIgnore(
                SyncOutboxEntity(
                    owner = db.owner,
                    clientEventId = clientEventId,
                    itemId = entity.id,
                    eventKind = "LIFECYCLE",
                    baseVersion = baseVersion,
                    idempotencyKey = idempotencyKey,
                    payloadJson = payload.toString(),
                    status = "PENDING",
                    attemptCount = 0,
                    lastErrorCode = null,
                    createdAtEpochMs = now.toEpochMilli(),
                    updatedAtEpochMs = now.toEpochMilli(),
                ),
            )
            updatedDomain = updatedEntity.toDomain()
        }
        return if (error != null) Result.failure(error!!) else Result.success(updatedDomain!!)
    }

    /**
     * Marks any unprotected ACTIVE items whose expiresAt <= now as EXPIRED / ready for review.
     * NEVER deletes, moves, or trashes any file!
     */
    suspend fun refreshDueItems(nowMs: Long = System.currentTimeMillis()): Int {
        return mediaDao.refreshDue(nowMs)
    }

    internal suspend fun enqueueObservationOutbox(
        entity: ObservedMediaEntity,
        baseVersion: Int,
        nowMs: Long,
        nowIso: String,
    ) {
        // Strictly metadata-only: opaque UUID itemId, mediaType, byteSize, timestamps, availability.
        // NO displayName, NO contentUri, NO relativePath, NO mediaStoreId, NO thumbnails, NO file bytes!
        val clientEventId = UUID.randomUUID().toString().lowercase()
        val idempotencyKey = "and-obs-$clientEventId"
        val createdIso = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(entity.dateAddedEpochMs.coerceAtLeast(1000L)))
        val modifiedIso = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(entity.dateModifiedEpochMs.coerceAtLeast(1000L)))
        val safeBytes = (entity.byteSize ?: 0L).coerceAtLeast(0L).toString()

        val payload = JSONObject().apply {
            put("clientEventId", clientEventId)
            put("itemId", entity.id)
            put("baseVersion", baseVersion)
            put("clientOccurredAt", nowIso)
            put("idempotencyKey", idempotencyKey)
            put(
                "observation",
                JSONObject().apply {
                    put("mediaType", if (entity.mediaType == MediaType.VIDEO.name) "VIDEO" else "IMAGE")
                    put("byteSize", safeBytes)
                    put("createdAt", createdIso)
                    put("modifiedAt", modifiedIso)
                    put("availability", entity.availability)
                },
            )
        }
        outboxDao.insertIgnore(
            SyncOutboxEntity(
                owner = db.owner,
                clientEventId = clientEventId,
                itemId = entity.id,
                eventKind = "OBSERVATION",
                baseVersion = baseVersion,
                idempotencyKey = idempotencyKey,
                payloadJson = payload.toString(),
                status = "PENDING",
                attemptCount = 0,
                lastErrorCode = null,
                createdAtEpochMs = nowMs,
                updatedAtEpochMs = nowMs,
            ),
        )
    }

    private fun ObservedMediaEntity.toDomain(): MediaItem = MediaItem(
        id = id,
        identityToken = identityToken,
        contentUri = contentUri,
        volumeName = volumeName,
        mediaStoreId = mediaStoreId,
        displayName = displayName,
        mimeType = mimeType,
        mediaType = runCatching { MediaType.valueOf(mediaType) }.getOrDefault(MediaType.IMAGE),
        byteSize = byteSize,
        widthPx = widthPx,
        heightPx = heightPx,
        durationMs = durationMs,
        relativePath = relativePath,
        dateAddedEpochMs = dateAddedEpochMs,
        dateModifiedEpochMs = dateModifiedEpochMs,
        generationModified = generationModified,
        lifecycleState = runCatching { LifecycleState.valueOf(lifecycleState) }.getOrDefault(LifecycleState.AWAITING_DECISION),
        lifecycleVersion = lifecycleVersion,
        observationVersion = observationVersion,
        keepForever = keepForever,
        isProtected = isProtected,
        expiresAtEpochMs = expiresAtEpochMs,
        decisionTimezone = decisionTimezone,
        availability = runCatching { ObservationAvailability.valueOf(availability) }.getOrDefault(ObservationAvailability.AVAILABLE),
        syncStatus = runCatching { SyncStatus.valueOf(syncStatus) }.getOrDefault(SyncStatus.LOCAL_ONLY),
        isNewlyDetected = isNewlyDetected,
    )
}
