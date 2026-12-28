package com.memento.media

import android.content.ContentUris
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import com.memento.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Read only the canonical item, never resolve a substitute by name, path, or timestamp. */
class MediaStorePreflight(private val context: Context) {
    suspend fun inspect(item: MediaItem): ProviderEvidence? = withContext(Dispatchers.IO) {
        try {
            if (item.availability != ObservationAvailability.AVAILABLE || item.isUserSelected ||
                item.volumeName !in MediaStore.getExternalVolumeNames(context)) return@withContext null
            val collection = when (item.mediaType) {
                MediaType.IMAGE -> MediaStore.Images.Media.getContentUri(item.volumeName)
                MediaType.VIDEO -> MediaStore.Video.Media.getContentUri(item.volumeName)
                else -> return@withContext null
            }
            val uri = ContentUris.withAppendedId(collection, item.mediaStoreId)
            if (uri.toString() != item.contentUri || item.mediaStoreId <= 0) return@withContext null
            val permission = MediaPermissionInspector.inspect(context)
            if (permission.accessLevel != PermissionAccessLevel.FULL_ACCESS) return@withContext null
            val resolver = context.contentResolver
            val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }
            val fields = arrayOf(MediaColumns._ID, MediaColumns.VOLUME_NAME, MediaColumns.GENERATION_ADDED,
                MediaColumns.GENERATION_MODIFIED, MediaColumns.DATE_ADDED, MediaColumns.IS_TRASHED,
                MediaColumns.IS_PENDING, MediaColumns.SIZE, MediaColumns.OWNER_PACKAGE_NAME)
            fun read(): ProviderEvidence? {
                val epoch = MediaStore.getVersion(context, item.volumeName) ?: return null
                return resolver.query(uri, fields, args, null)?.use { row ->
                    if (!row.moveToFirst() || row.count != 1 || fields.indices.any { row.isNull(it) } ||
                        row.getLong(0) != item.mediaStoreId || row.getString(1) != item.volumeName ||
                        row.getLong(3) != item.generationModified || row.getInt(6) != 0 ||
                        row.getLong(7) <= 0 || row.getLong(7) != item.byteSize ||
                        row.getString(8) == context.packageName) return null
                    val token = MediaIdentityBuilder.buildToken(item.volumeName, item.mediaStoreId,
                        item.mediaType, row.getLong(4), epoch, row.getLong(2))
                    if (item.identityToken != token) return null
                    ProviderEvidence(item.contentUri, item.volumeName, epoch, row.getLong(2), row.getLong(3),
                        token, permission.accessLevel, readable = true, stable = true,
                        // Public row metadata cannot prove root containment or safe write binding.
                        safeLocation = false, trashed = row.getInt(5) == 1)
                }
            }
            val first = read() ?: return@withContext null
            val length = resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
            if (length == null || length != item.byteSize || first != read() ||
                permission != MediaPermissionInspector.inspect(context)) return@withContext null
            first
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}
