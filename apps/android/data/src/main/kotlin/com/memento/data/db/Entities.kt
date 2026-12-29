package com.memento.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.Embedded
import androidx.room.ForeignKey

data class LibraryScope(
    val scopeAccount: String,
    val scopeOrigin: String,
    val scopeDevice: String,
)

@Entity(
    tableName = "observed_media", primaryKeys = ["scopeAccount", "scopeOrigin", "scopeDevice", "id"],
    indices = [
        Index(value = ["scopeAccount", "scopeOrigin", "scopeDevice", "identityToken"], unique = true),
        Index(value = ["scopeAccount", "scopeOrigin", "scopeDevice", "volumeName", "mediaStoreId"]),
        Index(value = ["scopeAccount", "scopeOrigin", "scopeDevice", "lifecycleState"]),
        Index(value = ["scopeAccount", "scopeOrigin", "scopeDevice", "expiresAtEpochMs"]),
        Index(value = ["scopeAccount", "scopeOrigin", "scopeDevice", "availability"]),
        Index(value = ["scopeAccount", "scopeOrigin", "scopeDevice", "syncStatus"]),
    ],
)
data class ObservedMediaEntity(
    @Embedded val owner: LibraryScope,
    val id: String,
    val identityToken: String,
    val contentUri: String,
    val volumeName: String,
    val mediaStoreId: Long,
    val displayName: String,
    val mimeType: String,
    val mediaType: String,
    val byteSize: Long?,
    val widthPx: Int?,
    val heightPx: Int?,
    val durationMs: Long?,
    val relativePath: String?,
    val dateAddedEpochMs: Long,
    val dateModifiedEpochMs: Long,
    val generationModified: Long?,
    val lifecycleState: String,
    val lifecycleVersion: Int,
    val observationVersion: Int,
    val keepForever: Boolean,
    val isProtected: Boolean,
    val expiresAtEpochMs: Long?,
    val decisionTimezone: String,
    val availability: String,
    val syncStatus: String,
    val isNewlyDetected: Boolean,
    val firstObservedAtEpochMs: Long,
    val lastVerifiedAtEpochMs: Long,
)

@Entity(tableName = "device_state", primaryKeys = ["scopeAccount", "scopeOrigin", "scopeDevice"])
data class DeviceStateEntity(
    @Embedded val owner: LibraryScope,
    val deviceId: String,
    val keyId: String,
    val fingerprint: String,
    val registrationStatus: String, // LOCAL_ONLY | REGISTERED | REVOKED
    val capabilitiesJson: String,   // Strictly ["detection"] in Phase 7
    val lastSyncCursor: String?,
    val lastSyncSequence: String,
    val lastSyncedAtEpochMs: Long?,
    val lastSyncError: String?,
)

@Entity(
    tableName = "sync_outbox", primaryKeys = ["scopeAccount", "scopeOrigin", "scopeDevice", "clientEventId"],
    foreignKeys = [ForeignKey(
        entity = ObservedMediaEntity::class,
        parentColumns = ["scopeAccount", "scopeOrigin", "scopeDevice", "id"],
        childColumns = ["scopeAccount", "scopeOrigin", "scopeDevice", "itemId"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [
        Index(value = ["scopeAccount", "scopeOrigin", "scopeDevice", "status", "createdAtEpochMs"]),
        Index(value = ["scopeAccount", "scopeOrigin", "scopeDevice", "itemId"]),
    ],
)
data class SyncOutboxEntity(
    @Embedded val owner: LibraryScope,
    val clientEventId: String,
    val itemId: String,
    val eventKind: String, // OBSERVATION | LIFECYCLE
    val baseVersion: Int,
    val idempotencyKey: String,
    val payloadJson: String,
    val status: String, // PENDING | ACCEPTED | REJECTED | CONFLICT | FAILED | SUPERSEDED
    val attemptCount: Int,
    val lastErrorCode: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "inbox_events", primaryKeys = ["scopeAccount", "scopeOrigin", "scopeDevice", "eventId"],
    indices = [Index(value = ["scopeAccount", "scopeOrigin", "scopeDevice", "sequence"])],
)
data class InboxEventEntity(
    @Embedded val owner: LibraryScope,
    val eventId: String,
    val sequence: String,
    val eventType: String,
    val appliedAtEpochMs: Long,
)

@Entity(tableName = "observation_checkpoints", primaryKeys = ["scopeAccount", "scopeOrigin", "scopeDevice", "volumeName"])
data class ObservationCheckpointEntity(
    val providerVersion: String? = null,
    @Embedded val owner: LibraryScope,
    val volumeName: String,
    val lastGenerationModified: Long,
    val lastDateModifiedSeconds: Long,
    val lastReconciledAtEpochMs: Long,
    val permissionAccessLevel: String,
    val volumeAvailable: Boolean,
    val lastErrorCode: String?,
)

@Entity(tableName = "app_preferences", primaryKeys = ["scopeAccount", "scopeOrigin", "scopeDevice"])
data class AppPreferenceEntity(
    @Embedded val owner: LibraryScope,
    val themeMode: String, // SYSTEM | LIGHT | DARK
    val reducedMotionOverride: Boolean,
    val privacyBlurThumbnails: Boolean,
    val decisionTimezone: String,
    val introCompleted: Boolean,
    val backendBaseUrl: String,
)
