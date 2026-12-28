package com.memento.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import com.memento.domain.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.UUID

/** Only picker results explicitly associated with this library may be traversed. */
class SelectedMediaSource(context: Context, library: String) {
    private val resolver = context.contentResolver
    private val grants = context.getSharedPreferences("selected_$library", Context.MODE_PRIVATE)

    suspend fun retain(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        var failed = 0
        for (uri in uris.distinct()) {
            if (uri.scheme != "content" || uri.authority.isNullOrBlank()) {
                failed++
                continue
            }
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (!grants.contains(uri.toString())) {
                    check(grants.edit().putString(uri.toString(), UUID.randomUUID().toString()).commit())
                }
            } catch (_: SecurityException) {
                failed++
            }
        }
        failed
    }

    suspend fun scan(): List<VolumeDiscoveryResult> = withContext(Dispatchers.IO) {
        val readable = resolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }.toSet()
        grants.all.map { (key, id) ->
            ensureActive()
            val root = Uri.parse(key)
            val volume = "grant-$id"
            if (root !in readable) {
                VolumeDiscoveryResult(volume, emptyList(), 0, 0, false, "GRANT_REVOKED")
            } else try {
                val records = mutableListOf<DiscoveredMediaRecord>()
                if (DocumentsContract.isTreeUri(root)) {
                    val pending = ArrayDeque<String>()
                    val seen = mutableSetOf<String>()
                    pending.add(DocumentsContract.getTreeDocumentId(root))
                    val fields = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_MIME_TYPE,
                        Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
                    while (pending.isNotEmpty()) {
                        ensureActive()
                        val children = DocumentsContract.buildChildDocumentsUriUsingTree(root, pending.removeFirst())
                        checkNotNull(resolver.query(children, fields, null, null, null)).use { cursor ->
                            check(!cursor.extras.getBoolean(DocumentsContract.EXTRA_LOADING))
                            while (cursor.moveToNext()) {
                                ensureActive()
                                val child = cursor.getString(0) ?: error("Missing document ID")
                                if (!seen.add(child)) continue
                                val mime = cursor.getString(1) ?: continue
                                if (mime == Document.MIME_TYPE_DIR) pending.add(child)
                                else record(volume, DocumentsContract.buildDocumentUriUsingTree(root, child),
                                    mime, cursor.getString(2), if (cursor.isNull(3)) null else cursor.getLong(3),
                                    cursor.getLong(4))?.let(records::add)
                            }
                        }
                    }
                } else {
                    val fields = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                    val mime = checkNotNull(resolver.getType(root))
                    checkNotNull(resolver.query(root, fields, null, null, null)).use { cursor ->
                        check(cursor.moveToFirst())
                        records.add(checkNotNull(record(volume, root, mime, cursor.getString(0),
                            if (cursor.isNull(1)) null else cursor.getLong(1), 0)))
                    }
                }
                VolumeDiscoveryResult(volume, records, 0, 0, true)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                VolumeDiscoveryResult(volume, emptyList(), 0, 0, false, "GRANT_REVOKED")
            } catch (_: Exception) {
                VolumeDiscoveryResult(volume, emptyList(), 0, 0, false, "GRANT_UNAVAILABLE")
            }
        }
    }

    private fun record(volume: String, uri: Uri, mime: String, name: String?, size: Long?, modified: Long): DiscoveredMediaRecord? {
        val type = when {
            mime.startsWith("image/") -> MediaType.IMAGE
            mime.startsWith("video/") -> MediaType.VIDEO
            else -> return null
        }
        return DiscoveredMediaRecord(UUID.randomUUID().toString(), "$volume|$uri", uri.toString(), volume,
            0, name.orEmpty(), mime, type, size, null, null, null, null, modified, modified, null)
    }
}
