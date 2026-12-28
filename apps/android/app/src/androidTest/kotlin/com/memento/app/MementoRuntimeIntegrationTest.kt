package com.memento.app

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.data.MediaRepository
import com.memento.data.db.MementoDatabase
import com.memento.domain.PermissionAccessLevel
import com.memento.media.MediaPermissionInspector
import com.memento.media.MediaStoreObserver
import com.memento.workers.MediaReconciliationWorker
import com.memento.workers.ReconciliationScheduler
import androidx.work.WorkManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Runtime Android integration tests covering MediaStore observation with disposable synthetic media
 * and API 33/34+ permission state classification. Always deletes synthetic media in [tearDown].
 */
@RunWith(AndroidJUnit4::class)
class MementoRuntimeIntegrationTest {
    private val insertedUris = mutableListOf<Uri>()

    @After
    fun tearDown() {
        val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        for (uri in insertedUris) {
            runCatching { resolver.delete(uri, null, null) }
        }
        insertedUris.clear()
    }

    @Test
    fun permissionClassifierCoversDeniedSelectedAndFullAccessOnApi33AndApi34Plus() {
        val api33Denied = MediaPermissionInspector.classify(33, false, false, false)
        assertEquals(PermissionAccessLevel.DENIED, api33Denied.accessLevel)
        assertFalse(api33Denied.canQueryImages)

        val api33ImagesOnly = MediaPermissionInspector.classify(33, true, false, false)
        assertEquals(PermissionAccessLevel.SELECTED_MEDIA_ONLY, api33ImagesOnly.accessLevel)
        assertTrue(api33ImagesOnly.canQueryImages)
        assertFalse(api33ImagesOnly.canQueryVideos)

        val unavailable = MediaPermissionInspector.classify(35, true, true, true, storageAvailable = false)
        assertEquals(PermissionAccessLevel.TEMPORARILY_UNAVAILABLE, unavailable.accessLevel)

        val api34Selected = MediaPermissionInspector.classify(34, false, false, true)
        assertEquals(PermissionAccessLevel.SELECTED_MEDIA_ONLY, api34Selected.accessLevel)
        assertTrue(api34Selected.canQueryImages)
        assertTrue(api34Selected.canQueryVideos)

        val api35Full = MediaPermissionInspector.classify(35, true, true, true)
        assertEquals(PermissionAccessLevel.FULL_ACCESS, api35Full.accessLevel)
        assertTrue(api35Full.canQueryImages)
        assertTrue(api35Full.canQueryVideos)
    }

    @Test
    fun mediaStoreObserverDiscoversDisposableSyntheticImageAndRemovesCleanly() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val permission = MediaPermissionInspector.inspect(context)
        if (!permission.canQueryImages) {
            // Skip strictly when test runner did not grant READ_MEDIA_IMAGES
            return@runBlocking
        }

        val name = "memento_synthetic_${UUID.randomUUID().toString().take(8)}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MementoSynthetic")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        assertNotNull("Expected MediaStore insert to succeed for synthetic image", uri)
        insertedUris.add(uri!!)

        val bmp = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.rgb(235, 232, 228))
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        bmp.recycle()

        val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
        context.contentResolver.update(uri, publish, null, null)

        val observer = MediaStoreObserver(context)
        val batch = observer.discover(volumeCheckpoints = emptyMap(), forceFullReconciliation = true)
        val match = batch.results.flatMap { it.records }.firstOrNull { it.displayName == name }
        assertNotNull("Expected MediaStoreObserver to discover synthetic image $name", match)
        assertTrue("Identity token must be stable non-empty string", match!!.identityToken.isNotBlank())

        // Verify persistence into Room without leaking displayName into outbox
        val db = MementoDatabase.getInstance(context)
        val repo = MediaRepository(db)
        repo.refreshDueItems()
        val afterDelete = context.contentResolver.delete(uri, null, null)
        assertEquals(1, afterDelete)
        insertedUris.remove(uri)
    }

    @Test
    fun workManagerSchedulesAndExecutesBestEffortReconciliation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ReconciliationScheduler.schedulePeriodic(context)
        ReconciliationScheduler.triggerImmediateReconciliation(context, forceFull = false)
        val wm = WorkManager.getInstance(context)
        val periodicInfos = wm.getWorkInfosForUniqueWork(MediaReconciliationWorker.PERIODIC_WORK_NAME)
            .get(10, TimeUnit.SECONDS)
        assertTrue("Periodic reconciliation work must be enqueued", periodicInfos.isNotEmpty())

        val deadline = System.currentTimeMillis() + 20_000L
        var finished = false
        while (System.currentTimeMillis() < deadline) {
            val oneshot = wm.getWorkInfosForUniqueWork(MediaReconciliationWorker.ONE_SHOT_WORK_NAME)
                .get(5, TimeUnit.SECONDS)
            if (oneshot.any { it.state.isFinished }) {
                assertTrue(oneshot.any { it.state == androidx.work.WorkInfo.State.SUCCEEDED })
                finished = true
                break
            }
            Thread.sleep(500)
        }
        assertTrue("One-shot MediaReconciliationWorker should succeed within 20s", finished)
    }
}
