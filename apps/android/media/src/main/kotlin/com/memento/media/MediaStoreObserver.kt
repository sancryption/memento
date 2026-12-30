package com.memento.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.memento.domain.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DiscoveredMediaRecord(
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

data class VolumeDiscoveryResult(
    val volumeName: String,
    val records: List<DiscoveredMediaRecord>,
    val highestGenerationModified: Long,
    val highestDateModifiedSeconds: Long,
    val available: Boolean,
    val errorCode: String? = null,
    val providerVersion: String? = null,
)

data class MediaDiscoveryBatch(
    val permissionSnapshot: MediaPermissionSnapshot,
    val results: List<VolumeDiscoveryResult>,
    val isFullReconciliation: Boolean,
    val activeIdentityTokens: Set<String>?, // non-null only when full reconciliation succeeded
)

/**
 * Safe MediaStore metadata reader supporting API 33+ granular & API 34+ selected-media permissions.
 * - Uses content URIs only (no raw filesystem paths).
 * - Uses GENERATION_MODIFIED for incremental queries with safe DATE_MODIFIED fallback.
 * - Never reads full media file contents.
 * - Never modifies, moves, trashes, or deletes media.
 */
class MediaStoreObserver(private val context: Context) {
    private val resolver get() = context.contentResolver

    suspend fun discover(
        volumeCheckpoints: Map<String, Pair<Long, Long>>, // volumeName -> (lastGen, lastDateModSec)
        forceFullReconciliation: Boolean = false,
        versions: Map<String, String?> = emptyMap(),
    ): MediaDiscoveryBatch {
        // A capture can change the generation mid-query, even on another mounted
        // volume. The last observer callback may already have fired. Retry from
        // the original checkpoints and never merge different provider snapshots.
        var batch = scanOnce(volumeCheckpoints, forceFullReconciliation, versions)
        repeat(2) {
            if (batch.results.none { it.errorCode == "SCAN_INTERRUPTED" }) return batch
            kotlinx.coroutines.delay(if (forceFullReconciliation) 1200L else 120L * (it + 1))
            batch = scanOnce(volumeCheckpoints, forceFullReconciliation, versions)
        }
        return batch
    }

    private suspend fun scanOnce(
        volumeCheckpoints: Map<String, Pair<Long, Long>>,
        forceFullReconciliation: Boolean,
        versions: Map<String, String?>,
    ): MediaDiscoveryBatch = withContext(Dispatchers.IO) {
        val permissions = MediaPermissionInspector.inspect(context)
        if (!permissions.canQueryImages && !permissions.canQueryVideos) {
            return@withContext MediaDiscoveryBatch(
                permissionSnapshot = permissions,
                results = emptyList(),
                isFullReconciliation = false,
                activeIdentityTokens = null,
            )
        }

        val volumes = try {
            MediaStore.getExternalVolumeNames(context).sorted()
        } catch (_: SecurityException) {
            return@withContext MediaDiscoveryBatch(
                permissionSnapshot = permissions.copy(accessLevel = com.memento.domain.PermissionAccessLevel.TEMPORARILY_UNAVAILABLE),
                results = emptyList(),
                isFullReconciliation = false,
                activeIdentityTokens = null,
            )
        } catch (_: Exception) {
            listOf(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }

        val allResults = mutableListOf<VolumeDiscoveryResult>()
        val activeTokens = if (forceFullReconciliation) mutableSetOf<String>() else null

        for (volume in volumes) {
            val previous = volumeCheckpoints[volume] ?: (0L to 0L)
            val before = runCatching {
                MediaStore.getVersion(context, volume) to MediaStore.getGeneration(context, volume)
            }.getOrNull()
            val checkpoint = if (forceFullReconciliation || before == null || before.first != versions[volume] || before.second < previous.first)
                0L to 0L else previous
            val volumeRecords = mutableListOf<DiscoveredMediaRecord>()
            var highestGen = checkpoint.first
            var highestDateMod = checkpoint.second
            var volumeAvailable = true
            var errorCode: String? = null

            if (permissions.canQueryImages) {
                val res = queryCollection(
                    collectionUri = MediaStore.Images.Media.getContentUri(volume),
                    volumeName = volume,
                    mediaType = MediaType.IMAGE,
                    lastGeneration = checkpoint.first,
                    lastDateModifiedSeconds = checkpoint.second,
                )
                volumeRecords.addAll(res.records)
                highestGen = maxOf(highestGen, res.highestGenerationModified)
                highestDateMod = maxOf(highestDateMod, res.highestDateModifiedSeconds)
                if (!res.available) {
                    volumeAvailable = false
                    errorCode = res.errorCode
                }
            }

            if (permissions.canQueryVideos) {
                val res = queryCollection(
                    collectionUri = MediaStore.Video.Media.getContentUri(volume),
                    volumeName = volume,
                    mediaType = MediaType.VIDEO,
                    lastGeneration = checkpoint.first,
                    lastDateModifiedSeconds = checkpoint.second,
                )
                volumeRecords.addAll(res.records)
                highestGen = maxOf(highestGen, res.highestGenerationModified)
                highestDateMod = maxOf(highestDateMod, res.highestDateModifiedSeconds)
                if (!res.available) {
                    volumeAvailable = false
                    errorCode = errorCode ?: res.errorCode
                }
            }

            val after = runCatching {
                MediaStore.getVersion(context, volume) to MediaStore.getGeneration(context, volume)
            }.getOrNull()
            if (!volumeAvailable) volumeRecords.clear()
            if (before?.first == null || before != after || MediaPermissionInspector.inspect(context) != permissions) {
                volumeRecords.clear()
                volumeAvailable = false
                errorCode = "SCAN_INTERRUPTED"
            }
            activeTokens?.addAll(volumeRecords.map { it.identityToken })
            allResults.add(
                VolumeDiscoveryResult(
                    volumeName = volume,
                    records = volumeRecords,
                    highestGenerationModified = before?.second ?: highestGen,
                    providerVersion = before?.first,
                    highestDateModifiedSeconds = highestDateMod,
                    available = volumeAvailable,
                    errorCode = errorCode,
                ),
            )
        }

        // Only mark missing if EVERY volume was queried cleanly during full reconciliation
        val safeActiveTokens = if (forceFullReconciliation && permissions.hasImages && permissions.hasVideos && allResults.all { it.available }) activeTokens else null
        MediaDiscoveryBatch(
            permissionSnapshot = permissions,
            results = allResults,
            isFullReconciliation = safeActiveTokens != null,
            activeIdentityTokens = safeActiveTokens,
        )
    }

    /**
     * Checks whether a single content URI is still accessible via metadata query (never reads full bytes).
     */
    suspend fun isUriAccessible(uriString: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val uri = Uri.parse(uriString)
            resolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    internal fun queryCollection(
        collectionUri: Uri,
        volumeName: String,
        mediaType: MediaType,
        lastGeneration: Long,
        lastDateModifiedSeconds: Long,
    ): VolumeDiscoveryResult {
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(MediaStore.MediaColumns.RELATIVE_PATH)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.GENERATION_ADDED)
            add(MediaStore.MediaColumns.GENERATION_MODIFIED)
            if (mediaType == MediaType.VIDEO) {
                add(MediaStore.Video.VideoColumns.DURATION)
            }
        }.toTypedArray()

        val (selection, selectionArgs) = when {
            lastGeneration > 0L -> "${MediaStore.MediaColumns.GENERATION_MODIFIED} > ?" to arrayOf(lastGeneration.toString())
            lastDateModifiedSeconds > 0L -> "${MediaStore.MediaColumns.DATE_MODIFIED} > ?" to arrayOf(lastDateModifiedSeconds.toString())
            else -> null to null
        }

        val records = mutableListOf<DiscoveredMediaRecord>()
        var maxGen = lastGeneration
        var maxDateMod = lastDateModifiedSeconds

        return try {
            val providerVersion = requireNotNull(MediaStore.getVersion(context, volumeName))
            resolver.query(
                collectionUri,
                projection,
                listOfNotNull(
                    selection,
                    "${MediaStore.MediaColumns.IS_PENDING} = 0",
                    "${MediaStore.MediaColumns.IS_TRASHED} = 0",
                ).joinToString(" AND "),
                selectionArgs,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val widthIdx = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightIdx = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val relPathIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val addedIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val modifiedIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val genIdx = cursor.getColumnIndex(MediaStore.MediaColumns.GENERATION_MODIFIED)
                val durationIdx = if (mediaType == MediaType.VIDEO) {
                    cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION)
                } else {
                    -1
                }

                check(idIdx >= 0 && genIdx >= 0 && addedIdx >= 0)
                check(!cursor.extras.getBoolean(android.provider.DocumentsContract.EXTRA_LOADING))
                while (cursor.moveToNext()) {
                    check(!cursor.isNull(idIdx) && !cursor.isNull(genIdx))
                    val mediaStoreId = cursor.getLong(idIdx)
                    val dateAddedSec = if (addedIdx >= 0 && !cursor.isNull(addedIdx)) cursor.getLong(addedIdx) else 0L
                    val dateModifiedSec = if (modifiedIdx >= 0 && !cursor.isNull(modifiedIdx)) cursor.getLong(modifiedIdx) else dateAddedSec
                    val genMod = if (genIdx >= 0 && !cursor.isNull(genIdx)) cursor.getLong(genIdx) else null

                    if (genMod != null && genMod > maxGen) maxGen = genMod
                    if (dateModifiedSec > maxDateMod) maxDateMod = dateModifiedSec

                    val contentUri = ContentUris.withAppendedId(collectionUri, mediaStoreId).toString()
                    val addedGeneration = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.GENERATION_ADDED)
                    check(!cursor.isNull(addedGeneration))
                    val identityToken = MediaIdentityBuilder.buildToken(
                        volumeName = volumeName,
                        mediaStoreId = mediaStoreId,
                        mediaType = mediaType,
                        dateAddedSeconds = dateAddedSec,
                        providerVersion = providerVersion,
                        generationAdded = cursor.getLong(addedGeneration),
                    )
                    val itemId = java.util.UUID.randomUUID().toString()

                    val displayName = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        cursor.getString(nameIdx).ifBlank { "Untitled_$mediaStoreId" }
                    } else {
                        "Untitled_$mediaStoreId"
                    }
                    val mimeType = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) {
                        cursor.getString(mimeIdx)
                    } else if (mediaType == MediaType.VIDEO) {
                        "video/*"
                    } else {
                        "image/*"
                    }
                    val byteSize = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx).takeIf { it >= 0L } else null
                    val width = if (widthIdx >= 0 && !cursor.isNull(widthIdx)) cursor.getInt(widthIdx).takeIf { it > 0 } else null
                    val height = if (heightIdx >= 0 && !cursor.isNull(heightIdx)) cursor.getInt(heightIdx).takeIf { it > 0 } else null
                    val duration = if (durationIdx >= 0 && !cursor.isNull(durationIdx)) cursor.getLong(durationIdx).takeIf { it >= 0L } else null
                    val relativePath = if (relPathIdx >= 0 && !cursor.isNull(relPathIdx)) cursor.getString(relPathIdx) else null

                    records.add(
                        DiscoveredMediaRecord(
                            itemId = itemId,
                            identityToken = identityToken,
                            contentUri = contentUri,
                            volumeName = volumeName,
                            mediaStoreId = mediaStoreId,
                            displayName = displayName,
                            mimeType = mimeType,
                            mediaType = mediaType,
                            byteSize = byteSize,
                            widthPx = width,
                            heightPx = height,
                            durationMs = duration,
                            relativePath = relativePath,
                            dateAddedEpochMs = dateAddedSec * 1000L,
                            dateModifiedEpochMs = dateModifiedSec * 1000L,
                            generationModified = genMod,
                            generationAdded = cursor.getLong(addedGeneration),
                        ),
                    )
                }
            } ?: return VolumeDiscoveryResult(volumeName, emptyList(), lastGeneration, lastDateModifiedSeconds, false, "QUERY_FAILED")
            VolumeDiscoveryResult(
                volumeName = volumeName,
                records = records,
                highestGenerationModified = maxGen,
                highestDateModifiedSeconds = maxDateMod,
                available = true,
            )
        } catch (_: SecurityException) {
            VolumeDiscoveryResult(volumeName, emptyList(), maxGen, maxDateMod, false, "PERMISSION_REVOKED")
        } catch (_: IllegalArgumentException) {
            VolumeDiscoveryResult(volumeName, emptyList(), maxGen, maxDateMod, false, "VOLUME_UNAVAILABLE")
        } catch (_: Exception) {
            VolumeDiscoveryResult(volumeName, emptyList(), maxGen, maxDateMod, false, "QUERY_FAILED")
        }
    }
}
