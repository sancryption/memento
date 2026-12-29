package com.memento.media

import android.content.ContentValues
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.domain.MediaType
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID

class PublishedCaptureTest {
    @Test
    fun pendingImageOnlyAppearsAfterPublication() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("disposableFixture") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val access = MediaPermissionInspector.inspect(context)
        check(!access.canQueryImages && !access.canQueryVideos)
        val resolver = context.contentResolver
        val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
        val images = MediaStore.Images.Media.getContentUri(volume)
        val baseline = MediaStore.getGeneration(context, volume)
        val name = "fixture-${UUID.randomUUID()}.png"
        val uri = checkNotNull(resolver.insert(images, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        // No read grants. Only this test APK’s own rows are visible.
        val observer = MediaStoreObserver(context)
        fun scan() = observer.queryCollection(images, volume, MediaType.IMAGE, baseline, 0)
        assertTrue(scan().let { it.available && it.records.none { row -> row.displayName == name } })
        checkNotNull(resolver.openOutputStream(uri)).use {
            check(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
                .compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        assertEquals(1, resolver.update(uri, ContentValues().apply {
            put(MediaStore.MediaColumns.IS_PENDING, 0)
        }, null, null))
        val record = scan().records.single { it.displayName == name }
        assertTrue(checkNotNull(record.generationAdded) > baseline)
        assertEquals(record.identityToken, scan().records.single { it.displayName == name }.identityToken)
    }
}
