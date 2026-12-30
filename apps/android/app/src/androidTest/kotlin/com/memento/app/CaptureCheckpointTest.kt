package com.memento.app

import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.data.MediaRepository
import com.memento.data.db.MementoDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class CaptureCheckpointTest {
    // Only run against the newly provisioned emulator. Instrumentation restarts the reader.
    @Test
    fun syntheticQueueSurvivesRestart() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("disposableFixture") == "true")
        check(android.os.Build.MODEL.contains("sdk", ignoreCase = true))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = MementoDatabase.getInstance(context)
        val repository = MediaRepository(db)
        runBlocking {
            val rows = repository.observeMediaItems().first()
            val queue = repository.pendingCaptures()
            assertEquals(args.getString("rows")!!.toInt(), rows.size)
            assertEquals(rows.size, rows.distinctBy { it.id }.size)
            assertEquals(args.getString("pending")!!.toInt(), queue.size)
            assertEquals(queue.sortedBy { it.mediaStoreId }, queue)
            assertEquals(args.getString("scheduled")!!.toInt(), rows.count { it.expiresAtEpochMs != null })
            // Two separate instrumentation processes bracket one new synthetic publication.
            val checkpoint = context.getSharedPreferences("synthetic-routing", 0)
            when (args.getString("routing")) {
                "before" -> {
                    val older = queue.single()
                    check(checkpoint.edit().putString("older", older.id)
                        .putString("token", older.identityToken).putInt("version", older.lifecycleVersion)
                        .putStringSet("known", rows.map { it.id }.toSet()).commit())
                }
                "after" -> {
                    val older = queue.single()
                    assertEquals(checkpoint.getString("older", null), older.id)
                    assertEquals(checkpoint.getString("token", null), older.identityToken)
                    assertEquals(checkpoint.getInt("version", -1), older.lifecycleVersion)
                    assertEquals(null, older.expiresAtEpochMs)
                    val known = checkNotNull(checkpoint.getStringSet("known", null))
                    val current = rows.single { it.id !in known }
                    assertTrue(current.identityToken != older.identityToken)
                    assertTrue(!current.isNewlyDetected && current.expiresAtEpochMs != null)
                    assertTrue(kotlin.math.abs(current.expiresAtEpochMs!! - System.currentTimeMillis() -
                        java.time.Duration.ofDays(7).toMillis()) < 300000L)
                    val timeline = com.memento.domain.LibraryProjector.groupByExpirationDate(rows,
                        java.time.ZoneId.of("UTC"), java.time.Instant.now())
                    assertTrue(timeline.flatMap { it.items }.any { it.id == current.id })
                }
            }
            assertTrue(db.cleanupJournal().observe().first().isEmpty())
        }
    }

    @Test
    fun observePublication() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("watchCapture") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val aggregate = java.util.concurrent.CountDownLatch(1)
        val primary = java.util.concurrent.CountDownLatch(1)
        fun watch(volume: String, latch: java.util.concurrent.CountDownLatch) =
            object : android.database.ContentObserver(null) {
                override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
                    latch.countDown()
                }
            }.also { resolver.registerContentObserver(MediaStore.Images.Media.getContentUri(volume), true, it) }
        val first = watch(MediaStore.VOLUME_EXTERNAL, aggregate)
        val second = watch(MediaStore.VOLUME_EXTERNAL_PRIMARY, primary)
        try {
            assertTrue("No primary callback", primary.await(30, java.util.concurrent.TimeUnit.SECONDS))
            val alias = aggregate.await(5, java.util.concurrent.TimeUnit.SECONDS)
            InstrumentationRegistry.getInstrumentation().sendStatus(0, android.os.Bundle().apply {
                putString("stream", "primary=true aggregate=$alias")
            })
        } finally {
            resolver.unregisterContentObserver(first)
            resolver.unregisterContentObserver(second)
        }
    }

    // Run explicitly outside a live observer test. Instrumentation restarts the process.
    @Test
    fun fullBaselineExists() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("checkBaseline") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = MediaRepository(MementoDatabase.getInstance(context))
        val checkpoints = runBlocking { repository.scanCheckpoints() }
        val volumes = MediaStore.getExternalVolumeNames(context)
        assertTrue(volumes.isNotEmpty())
        for (volume in volumes) {
            val checkpoint = checkNotNull(checkpoints[volume]) { "Missing baseline" }
            assertTrue("Incomplete scan", checkpoint.volumeAvailable && checkpoint.lastErrorCode == null)
            assertTrue("Partial access", checkpoint.permissionAccessLevel == "FULL_ACCESS")
            assertTrue("Provider changed", checkpoint.providerVersion == MediaStore.getVersion(context, volume))
            assertTrue("Generation reset", checkpoint.lastGenerationModified <= MediaStore.getGeneration(context, volume))
        }
    }
}
