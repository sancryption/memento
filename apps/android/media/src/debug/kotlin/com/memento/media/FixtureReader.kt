package com.memento.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns as Columns
import com.memento.domain.MediaType

/** Exercise the production metadata parser without granting collection access. */
fun readOwnedFixture(context: Context, uri: Uri, type: MediaType, pending: Boolean): DiscoveredMediaRecord? {
    val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
    val collection = if (type == MediaType.VIDEO) MediaStore.Video.Media.getContentUri(volume)
        else MediaStore.Images.Media.getContentUri(volume)
    val id = ContentUris.parseId(uri)
    require(id > 0 && uri == ContentUris.withAppendedId(collection, id))
    val projection = arrayOf(Columns._ID, Columns.OWNER_PACKAGE_NAME, Columns.IS_PENDING)
    checkNotNull(context.contentResolver.query(uri, projection, null, null, null)).use {
        check(it.count == 1 && it.moveToFirst() && it.getLong(0) == id)
        check(it.getString(1) == context.packageName)
        check(it.getInt(2) == if (pending) 1 else 0)
    }
    val result = MediaStoreObserver(context).queryCollection(uri, volume, type, 0, 0)
    check(result.available)
    if (pending) {
        check(result.records.isEmpty())
        return null
    }
    val record = result.records.single()
    check(record.mediaStoreId == id)
    // queryCollection normally appends the ID to a collection URI. Here the
    // input already addressed the row, so retain the verified insert URI.
    return record.copy(contentUri = uri.toString())
}
