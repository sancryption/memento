package com.memento.media.fixtures

import android.content.ContentValues
import android.database.ContentObserver
import android.graphics.Bitmap
import android.os.Build
import android.os.UserManager
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns as Columns
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.domain.MediaType
import com.memento.media.DiscoveredMediaRecord
import com.memento.media.MediaPermissionInspector
import com.memento.media.readOwnedFixture
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

fun publishSyntheticCapture(kind: String): DiscoveredMediaRecord {
    val runner = InstrumentationRegistry.getInstrumentation()
    val context = runner.targetContext
    check(InstrumentationRegistry.getArguments().getString("disposableFixture") == "true")
    check(Build.HARDWARE in setOf("ranchu", "goldfish"))
    check(!context.getSystemService(UserManager::class.java).isSystemUser)
    check(context.packageName in setOf("com.memento.media.test", "com.memento.app.verification"))
    val access = MediaPermissionInspector.inspect(context)
    check(!access.canQueryImages && !access.canQueryVideos)
    val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
    val video = kind == "recording"
    val type = if (video) MediaType.VIDEO else MediaType.IMAGE
    val collection = if (video) MediaStore.Video.Media.getContentUri(volume)
        else MediaStore.Images.Media.getContentUri(volume)
    val folder = when (kind) {
        "image" -> "Pictures/"
        "screenshot" -> "Pictures/Screenshots/"
        "camera" -> "DCIM/Camera/"
        "recording" -> "Movies/ScreenRecordings/"
        else -> error("Unsupported synthetic capture")
    }
    val baseline = MediaStore.getGeneration(context, volume)
    val resolver = context.contentResolver
    val uri = checkNotNull(resolver.insert(collection, ContentValues().apply {
        put(Columns.DISPLAY_NAME, "fixture-${UUID.randomUUID()}" + if (video) ".mp4" else ".png")
        put(Columns.MIME_TYPE, if (video) "video/mp4" else "image/png")
        put(Columns.RELATIVE_PATH, folder)
        put(Columns.IS_PENDING, 1)
    }))
    readOwnedFixture(context, uri, type, pending = true)
    checkNotNull(resolver.openOutputStream(uri)).use { output ->
        if (video) runner.context.assets.open("phase14-blue.mp4").use { it.copyTo(output) }
        else check(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            .compress(Bitmap.CompressFormat.PNG, 100, output))
    }
    val changed = CountDownLatch(1)
    val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean, changedUri: android.net.Uri?) {
            if (changedUri == uri) changed.countDown()
        }
    }
    resolver.registerContentObserver(uri, false, observer)
    try {
        check(resolver.update(uri, ContentValues().apply { put(Columns.IS_PENDING, 0) }, null, null) == 1)
        check(changed.await(10, TimeUnit.SECONDS)) { "No publication callback for fixture $uri" }
    } finally {
        resolver.unregisterContentObserver(observer)
    }
    val row = checkNotNull(readOwnedFixture(context, uri, type, pending = false))
    check(checkNotNull(row.generationAdded) > baseline && checkNotNull(row.byteSize) > 0)
    check(row.identityToken == readOwnedFixture(context, uri, type, pending = false)?.identityToken)
    println("Synthetic $kind id=${row.mediaStoreId} owner=${context.packageName}")
    return row
}
