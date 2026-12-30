package com.memento.app

import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inspector.WindowInspector
import android.widget.Button
import android.widget.DatePicker
import android.widget.TimePicker
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.data.MediaRepository
import com.memento.data.IncomingObservation
import com.memento.data.VolumeCheckpointInput
import com.memento.domain.PermissionAccessLevel
import com.memento.domain.captureLabel
import com.memento.media.fixtures.publishSyntheticCapture
import com.memento.data.db.MementoDatabase
import com.memento.data.db.ObservedMediaEntity
import com.memento.domain.ExpirationPreset
import com.memento.domain.ExpirationResolver
import com.memento.domain.ExpirationResolutionResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** In-memory Room. Only the opt-in publication test creates owned MediaStore fixtures. */
class FloatingInlineExpirationTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private var navigations = 0
    private val context = object : ContextWrapper(runner.targetContext) {
        override fun startActivity(intent: Intent) { navigations++ }
    }
    private val prefs = context.getSharedPreferences("floating_inline_test", 0)
    private lateinit var db: MementoDatabase
    private lateinit var repository: MediaRepository
    private lateinit var decisions: FloatingCaptureDecisions
    private lateinit var prompt: FloatingCapturePrompt
    private var permitted = true
    private var attempts = 0
    private var afterSave: suspend () -> Unit = {}

    @Before fun setUp() {
        check(Settings.canDrawOverlays(context)) { "Grant overlay access on the isolated emulator first" }
        db = Room.inMemoryDatabaseBuilder(context, MementoDatabase::class.java).build()
        repository = MediaRepository(db)
        decisions = FloatingCaptureDecisions(db) { permitted }
        prefs.edit().putBoolean("enabled", true).commit()
        runner.runOnMainSync {
            prompt = FloatingCapturePrompt(context, prefs) { item, preset, custom, zone ->
                attempts++
                decisions.save(item, preset, custom, zone).also { afterSave() }
            }
        }
    }

    @After fun tearDown() {
        runner.runOnMainSync { prompt.dismiss() }
        db.close()
        prefs.edit().clear().commit()
        assertEquals("No choice may launch an Activity", 0, navigations)
    }

    private fun row(n: Long) = ObservedMediaEntity(db.owner, "capture-$n", "synthetic-$n",
        "content://fixture/$n", "fixture", n, "synthetic.png", "image/png", "IMAGE", 100,
        8, 8, null, "Pictures/Screenshots/", n * 1000, n * 1000, n, "AWAITING_DECISION",
        1, 1, false, false, null, "UTC", "AVAILABLE", "LOCAL_ONLY", true, n * 1000, n * 1000)

    private fun seed(count: Int) = runBlocking { repeat(count) { db.observedMediaDao().insert(row(it + 1L)) } }
    private fun queue() = runBlocking { repository.pendingCaptures() }
    private fun show(fresh: Set<String> = setOf("capture-1")) {
        val queue = queue()
        runner.runOnMainSync { assertTrue(prompt.present(queue, fresh, "UTC") {}) }
        runner.waitForIdleSync()
    }
    private fun all(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private fun roots() = WindowInspector.getGlobalWindowViews().filter {
        (it.layoutParams as? WindowManager.LayoutParams)?.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    }
    private fun button(label: String) = roots().flatMap { all(it) }.filterIsInstance<Button>().single { it.text == label }
    private fun tap(label: String) {
        runner.runOnMainSync { assertTrue(button(label).performClick()) }
        runner.waitForIdleSync()
    }
    private fun waitUntil(predicate: () -> Boolean) {
        val deadline = android.os.SystemClock.elapsedRealtime() + 8000
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            runner.waitForIdleSync()
            if (predicate()) return
            Thread.sleep(40)
        }
        fail("Timed out waiting for inline decision")
    }
    private fun awaitDismissal() = waitUntil {
        var dismissed = false
        runner.runOnMainSync { dismissed = roots().isEmpty() }
        dismissed
    }

    private fun noCleanup() = runBlocking { assertTrue(db.cleanupJournal().observe().first().isEmpty()) }

    @Test fun restrictedPublicationRoutesOnlyTheTrigger() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("disposableFixture") == "true")
        check(context.packageName == "com.memento.app.verification")
        val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
        val version = checkNotNull(MediaStore.getVersion(context, volume))
        // Model complete coverage of the in-memory fixture set only. The APK
        // has no gallery grants and never supplies a missing-item inventory.
        fun checkpoint() = listOf(VolumeCheckpointInput(volume, MediaStore.getGeneration(context, volume),
            0, PermissionAccessLevel.FULL_ACCESS, true, null, version))
        runBlocking { repository.applyReconciliation(emptyList(), checkpoint(), null, "UTC") }
        val ids = mutableSetOf<Long>()
        for ((kind, label) in listOf("screenshot" to "Screenshot", "camera" to "Camera photo",
            "recording" to "Screen recording", "screenshot" to "Screenshot")) {
            val older = queue()
            val row = publishSyntheticCapture(kind)
            assertTrue(ids.add(row.mediaStoreId))
            assertEquals(version, MediaStore.getVersion(context, volume))
            val input = with(row) {
                IncomingObservation(itemId, identityToken, contentUri, volumeName, mediaStoreId, displayName,
                    mimeType, mediaType, byteSize, widthPx, heightPx, durationMs, relativePath,
                    dateAddedEpochMs, dateModifiedEpochMs, generationModified, generationAdded)
            }
            val result = runBlocking { repository.applyReconciliation(listOf(input), checkpoint(), null, "UTC") }
            assertEquals(setOf(row.itemId), result.freshCaptureIds)
            val current = queue().single { it.id == row.itemId }
            assertEquals(row.mediaStoreId, current.mediaStoreId)
            assertEquals(row.identityToken, current.identityToken)
            assertEquals(label, current.captureLabel())
            show(result.freshCaptureIds)
            if (older.isEmpty()) {
                tap("Decide later")
                awaitDismissal()
                assertEquals(listOf(current), queue())
            } else {
                val before = System.currentTimeMillis()
                tap("1 hour")
                awaitDismissal()
                val saved = runBlocking { db.observedMediaDao().getById(current.id)!! }
                assertEquals(row.mediaStoreId, saved.mediaStoreId)
                assertEquals(current.lifecycleVersion + 1, saved.lifecycleVersion)
                assertTrue(saved.expiresAtEpochMs!! in (before + 3600000L)..(System.currentTimeMillis() + 3600000L))
                assertEquals(older, queue())
                assertEquals(ids.size - 1, attempts)
            }
            noCleanup()
        }
    }

    @Test fun presetsDismissAfterOneDecisionAndPreserveRemainingCaptures() {
        seed(8)
        val labels = listOf("1 hour", "3 hours", "Tonight", "Tomorrow", "7 days", "30 days", "Keep forever")
        val presets = ExpirationPreset.entries.filter { it != ExpirationPreset.CUSTOM } + null
        for (index in labels.indices) {
            val pending = queue()
            show(setOf("capture-${index + 1}"))
            val item = pending.first()
            val before = Instant.now()
            tap(labels[index])
            awaitDismissal()
            assertEquals(pending.drop(1), queue())
            runner.runOnMainSync { assertFalse(prompt.present(pending.drop(1), emptySet()) {}) }
            val saved = runBlocking { db.observedMediaDao().getById(item.id)!! }
            val library = runBlocking { repository.observeMediaItems().first() }
            val projected = library.single { it.id == item.id }
            assertEquals(saved.expiresAtEpochMs, projected.expiresAtEpochMs)
            val timeline = com.memento.domain.LibraryProjector.groupByExpirationDate(library, ZoneId.of("UTC"), before)
            val group = timeline.singleOrNull { projected in it.items }
            assertEquals(projected.expiresAtInstant?.atZone(ZoneId.of("UTC"))?.toLocalDate(), group?.date)
            assertEquals(2, saved.lifecycleVersion)
            assertFalse(saved.isNewlyDetected)
            assertEquals("PENDING_SYNC", saved.syncStatus)
            if (presets[index] == null) {
                assertTrue(saved.keepForever)
                assertNull(saved.expiresAtEpochMs)
            } else {
                val lower = ExpirationResolver.resolve(presets[index]!!, "UTC", before) as ExpirationResolutionResult.Success
                val upper = ExpirationResolver.resolve(presets[index]!!, "UTC", Instant.now()) as ExpirationResolutionResult.Success
                assertTrue(saved.expiresAtEpochMs!! in lower.resolved.expiresAt.toEpochMilli()..upper.resolved.expiresAt.toEpochMilli())
            }
        }
        assertEquals(7, attempts)
        runBlocking { assertEquals(7, db.syncOutboxDao().getPending().size) }
        noCleanup()
    }

    @Test fun triggerIdentitySurvivesQueueRefreshAndRapidArrivals() {
        seed(2)
        val older = queue().single { it.id == "capture-1" }
        val current = queue().single { it.id == "capture-2" }
        show(setOf(current.id))
        runBlocking { db.observedMediaDao().insert(row(3)) }
        show(setOf("capture-3"))
        show(emptySet())
        tap("7 days")
        awaitDismissal()
        val library = runBlocking { repository.observeMediaItems().first() }
        val scheduled = library.single { it.expiresAtEpochMs != null }
        assertEquals(current.id, scheduled.id)
        assertEquals(current.identityToken, scheduled.identityToken)
        assertEquals(current.lifecycleVersion + 1, scheduled.lifecycleVersion)
        assertEquals(listOf(older, library.single { it.id == "capture-3" }), queue())
        assertEquals(current.id, runBlocking { db.syncOutboxDao().getPending().single().itemId })
        val timeline = com.memento.domain.LibraryProjector.groupByExpirationDate(library, ZoneId.of("UTC"), Instant.now())
        assertEquals(scheduled, timeline.single().items.single())
        noCleanup()
    }

    @Test fun unknownOrAmbiguousTriggersNeverFallBackToQueueOrder() {
        seed(2)
        val pending = queue()
        runner.runOnMainSync {
            assertFalse(prompt.present(pending, setOf("missing")) {})
            assertFalse(prompt.present(pending, setOf("capture-1", "capture-2")) {})
            assertTrue(roots().isEmpty())
        }
        assertEquals(pending, queue())
        assertEquals(0, attempts)
        noCleanup()
    }

    @Test fun failedSaveKeepsOptionsRetryable() {
        seed(1)
        permitted = false
        show()
        tap("7 days")
        waitUntil {
            var ready = false
            runner.runOnMainSync {
                ready = button("7 days").isEnabled && roots().flatMap { all(it) }
                    .filterIsInstance<android.widget.TextView>().any { it.text.contains("Review again") }
            }
            ready
        }
        assertEquals(1, queue().size)
        permitted = true
        tap("7 days")
        waitUntil { queue().isEmpty() }
        assertEquals(1, runBlocking { db.syncOutboxDao().getPending().size })
        noCleanup()
    }

    @Test fun customCancelAndDecideLaterKeepOldestPending() {
        seed(2)
        show()
        tap("Custom")
        tap("Cancel")
        assertEquals(2, queue().size)
        assertEquals(0, attempts)
        tap("Decide later")
        assertEquals("capture-1", queue().first().id)
        assertEquals(2, queue().size)
        runner.runOnMainSync { assertTrue(roots().isEmpty()) }
        assertTrue(runBlocking { db.syncOutboxDao().getPending().isEmpty() })
        noCleanup()
    }

    @Test fun customFutureDateTimeSavesInSameOverlayAndPastTimeFails() {
        seed(3)
        val pending = queue()
        show()
        tap("Custom")
        val future = LocalDateTime.now(ZoneId.of("UTC")).plusDays(3).withHour(17).withMinute(45).withSecond(0).withNano(0)
        fun pick(value: LocalDateTime) = runner.runOnMainSync {
            val views = roots().flatMap { all(it) }
            views.filterIsInstance<DatePicker>().single().updateDate(value.year, value.monthValue - 1, value.dayOfMonth)
            views.filterIsInstance<TimePicker>().single().apply { hour = value.hour; minute = value.minute }
        }
        pick(future.minusDays(5))
        tap("Save")
        waitUntil { attempts == 1 && runBlocking { db.syncOutboxDao().getPending().isEmpty() } }
        // Wait for failed save controls to become usable again.
        waitUntil { var enabled = false; runner.runOnMainSync { enabled = button("Save").isEnabled }; enabled }
        assertEquals(pending, queue())
        pick(future)
        tap("Save")
        awaitDismissal()
        assertEquals(pending.drop(1), queue())
        assertEquals(future.atZone(ZoneId.of("UTC")).toInstant().toEpochMilli(),
            runBlocking { db.observedMediaDao().getById("capture-1")!!.expiresAtEpochMs })
        noCleanup()
    }

    @Test fun stalePermissionAndProtectedCapturesFailClosedWithoutDuplicateEvents() = runBlocking {
        seed(2)
        val first = queue().first()
        permitted = false
        assertTrue(decisions.save(first, ExpirationPreset.TONIGHT, null, "UTC").isFailure)
        permitted = true
        db.observedMediaDao().update(row(1).copy(isProtected = true))
        assertTrue(decisions.save(first, null, null, "UTC").isFailure)
        db.observedMediaDao().update(row(1).copy(lifecycleVersion = 2))
        assertTrue(decisions.save(first, null, null, "UTC").isFailure)
        assertTrue(decisions.save(queue().first(), null, null, "UTC").isSuccess)
        assertTrue(decisions.save(first, null, null, "UTC").isFailure)
        assertEquals(1, db.syncOutboxDao().getPending().size)
        noCleanup()
    }

    @Test fun missingReplacedRevokedAndForeignCapturesCannotWriteDecisions() = runBlocking {
        seed(1)
        val first = queue().single()
        db.observedMediaDao().update(row(1).copy(availability = "MISSING"))
        assertTrue(decisions.save(first, null, null, "UTC").isFailure)
        db.observedMediaDao().update(row(1).copy(identityToken = "replacement"))
        assertTrue(decisions.save(first, null, null, "UTC").isFailure)
        db.observedMediaDao().update(row(1))
        db.observedMediaDao().insert(row(0).copy(owner = db.owner.copy(scopeAccount = "another-account")))
        assertEquals(listOf("capture-1"), queue().map { it.id })
        assertTrue(decisions.save(first.copy(id = "capture-0", identityToken = "synthetic-0"), null, null, "UTC").isFailure)
        repository.ensureDeviceState("synthetic-device", "synthetic-key", "synthetic-fingerprint")
        db.deviceStateDao().upsert(db.deviceStateDao().get()!!.copy(registrationStatus = "REVOKED"))
        assertTrue(decisions.save(first, null, null, "UTC").isFailure)
        assertTrue(db.syncOutboxDao().getPending().isEmpty())
        noCleanup()
    }

    @Test fun rapidArrivalUpdatesOneAccessibleMotionlessCardAndDuplicateTapWritesOnce() {
        seed(1)
        show()
        runBlocking { (2L..6L).forEach { db.observedMediaDao().insert(row(it)) } }
        show(setOf("capture-6"))
        runner.runOnMainSync {
            assertEquals(1, roots().size)
            assertEquals(0, (roots().single().layoutParams as WindowManager.LayoutParams).windowAnimations)
            for (label in listOf("1 hour", "3 hours", "Tonight", "Tomorrow", "7 days", "30 days", "Keep forever", "Decide later", "Custom")) {
                val view = button(label)
                assertTrue(view.isShown)
                assertTrue(view.width >= 48 * context.resources.displayMetrics.density)
                assertTrue(view.height >= 48 * context.resources.displayMetrics.density)
                assertEquals(label, view.createAccessibilityNodeInfo().text.toString())
            }
            val tonight = button("Tonight")
            tonight.performClick()
            assertFalse(button("Decide later").isEnabled)
            assertTrue(button("Tonight").alpha < 1f)
            tonight.performClick()
        }
        waitUntil { queue().size == 5 }
        assertEquals(1, attempts)
        assertEquals(1, runBlocking { db.syncOutboxDao().getPending().size })
        noCleanup()
    }

    @Test fun completedSaveCannotOverwriteNewArrivalOrReviveDismissedWindow() {
        seed(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        afterSave = { release.await() }
        show()
        tap("Tonight")
        waitUntil { queue().isEmpty() }
        runBlocking { db.observedMediaDao().insert(row(2)) }
        show(setOf("capture-2"))
        release.complete(Unit)
        awaitDismissal()
        assertEquals("capture-2", queue().single().id)
        runner.runOnMainSync { assertFalse(prompt.present(queue(), emptySet()) {}) }
        noCleanup()
    }

    @Test fun timeoutLeavesMetadataPendingWithoutReplayingOldQueue() {
        seed(1)
        show()
        Thread.sleep(15500)
        runner.runOnMainSync {
            assertTrue(roots().isEmpty())
            assertFalse(prompt.present(queue(), emptySet()) {})
        }
        assertEquals(1, queue().size)
        assertEquals(0, attempts)
        noCleanup()
    }

    @Test fun dismissedWindowIsNotRevivedByAnInFlightSave() {
        seed(2)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        afterSave = { release.await() }
        show()
        tap("Tonight")
        waitUntil { queue().size == 1 }
        runner.runOnMainSync { prompt.dismiss() }
        release.complete(Unit)
        runner.waitForIdleSync()
        runner.runOnMainSync { assertTrue(roots().isEmpty()) }
        assertEquals("capture-2", queue().single().id)
        noCleanup()
    }

    @Test fun customSpinnersAcceptAccessibilityActionsAndButtonsKeepTouchTargets() {
        seed(1)
        show()
        tap("Custom")
        var minuteBefore = -1
        runner.runOnMainSync {
            val time = roots().flatMap { all(it) }.filterIsInstance<TimePicker>().single()
            minuteBefore = time.minute
            val minutes = all(time).filterIsInstance<android.widget.NumberPicker>().single { it.maxValue == 59 }
            assertTrue(minutes.accessibilityNodeProvider.performAction(
                android.view.accessibility.AccessibilityNodeProvider.HOST_VIEW_ID,
                android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null))
            for (label in listOf("Save", "Cancel")) {
                val view = button(label)
                assertTrue(view.width >= 48 * context.resources.displayMetrics.density)
                assertTrue(view.height >= 48 * context.resources.displayMetrics.density)
            }
        }
        var chosen: LocalDateTime? = null
        waitUntil {
            var changed = false
            runner.runOnMainSync {
                val views = roots().flatMap { all(it) }
                val time = views.filterIsInstance<TimePicker>().single()
                val date = views.filterIsInstance<DatePicker>().single()
                changed = time.minute != minuteBefore
                chosen = LocalDateTime.of(date.year, date.month + 1, date.dayOfMonth, time.hour, time.minute)
            }
            changed
        }
        tap("Save")
        waitUntil { queue().isEmpty() }
        assertEquals(chosen!!.atZone(ZoneId.of("UTC")).toInstant().toEpochMilli(),
            runBlocking { db.observedMediaDao().getById("capture-1")!!.expiresAtEpochMs })
        noCleanup()
    }
}
