package com.memento.app

import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.memento.workers.ReconciliationScheduler
import com.memento.workers.SyncWorker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.core.SecureCredentialStore
import com.memento.data.IncomingObservation
import com.memento.data.MediaRepository
import com.memento.data.MementoBackendClient
import com.memento.data.SyncCoordinator
import com.memento.data.db.MementoDatabase
import com.memento.domain.ExpirationPreset
import com.memento.domain.LifecycleState
import com.memento.domain.MediaType
import com.memento.domain.SyncStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.util.UUID

/**
 * End-to-end Android-to-backend live integration test executed on an isolated Android installation.
 * Activates only when instrumentation arguments `backendUrl`, `testEmail`, and `testPassword`
 * are supplied (so default offline runs stay deterministic and never fake integration).
 */
@RunWith(AndroidJUnit4::class)
class MementoLiveBackendTest {
    @Test(timeout = 180_000)
    fun androidClientPerformsRealAuthRegistrationObservationLifecycleOfflineAndReconnectSync() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val backendUrl = args.getString("backendUrl")
        val email = args.getString("testEmail")
        val password = args.getString("testPassword")
        assumeTrue(
            "Skipping live backend test (pass -e backendUrl -e testEmail -e testPassword to run)",
            !backendUrl.isNullOrBlank() && !email.isNullOrBlank() && !password.isNullOrBlank(),
        )

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName == "com.memento.app.verification")
        val foreground = androidx.test.core.app.ActivityScenario.launch(androidx.activity.ComponentActivity::class.java)
        foreground.onActivity { activity ->
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity.setContentView(android.widget.TextView(activity).apply {
                text = "Memento Verification — synthetic sync test"
            })
        }
        val creds = SecureCredentialStore(context)
        try {
            creds.clearAuthTokens()
            creds.setDeviceRegistered(false)

            val client = MementoBackendClient(creds)

            // 1. Real backend health check + login + Ed25519 device registration (detection only)
            assertTrue("Backend /health must be reachable from Android at $backendUrl", client.checkHealth(backendUrl!!))
            val login = client.login(backendUrl, email!!, password!!).getOrThrow()
            assertTrue(login.accessToken.isNotBlank())
            val registeredDeviceId = client.registerDevice(backendUrl, "Memento Android fixture").getOrThrow()
            assertEquals(creds.getOrCreateDeviceIdentity().deviceId, registeredDeviceId)

            // Simulate losing the completion response after persisting the challenge binding.
            creds.setDeviceRegistered(false)
            creds.clearAuthTokens()
            val restarted = SecureCredentialStore(context)
            val recovered = MementoBackendClient(restarted)
            // A completed registration bound the old session. Device listing requires a fresh account login.
            val relogin = recovered.login(backendUrl, email, password).getOrThrow()
            assertEquals(registeredDeviceId, recovered.registerDevice(backendUrl, "Memento Android fixture").getOrThrow())
            val rotated = recovered.refreshSession(backendUrl).getOrThrow()
            assertTrue(rotated.refreshToken != relogin.refreshToken)
            assertTrue(SecureCredentialStore(context).loadAuthTokens()?.refreshToken == rotated.refreshToken)
            val db = MementoDatabase.getInstance(context)
            val repo = MediaRepository(db)
            repo.savePreferences(repo.getPreferences().copy(backendBaseUrl = backendUrl))
            val coordinator = SyncCoordinator(db, creds, client)
            val registered = creds.getOrCreateDeviceIdentity()
            repo.ensureDeviceState(registered.deviceId, registered.keyId, registered.fingerprint)

            // 2. Real observation creation + sync push
            val itemId = UUID.randomUUID().toString().lowercase()
            val now = Instant.now()
            val obs = IncomingObservation(
                itemId = itemId,
                identityToken = "external_primary:live-${UUID.randomUUID()}:1",
                contentUri = "content://media/external_primary/images/media/999001",
                volumeName = "external_primary",
                mediaStoreId = 999001L,
                displayName = "live_sync_synthetic.png",
                mimeType = "image/png",
                mediaType = MediaType.IMAGE,
                byteSize = 31415L,
                widthPx = 320,
                heightPx = 240,
                durationMs = null,
                relativePath = "Pictures/MementoSynthetic/",
                dateAddedEpochMs = now.toEpochMilli() - 60_000L,
                dateModifiedEpochMs = now.toEpochMilli() - 30_000L,
                generationModified = 1L,
            )
            repo.applyReconciliation(
                observations = listOf(obs),
                checkpoints = emptyList(),
                activeIdentityTokens = setOf(obs.identityToken),
                defaultTimezone = "UTC",
                nowMs = now.toEpochMilli(),
            )
            val firstSync = coordinator.runSync(backendUrl)
            assertTrue("Initial observation sync failed: ${firstSync.message}", firstSync.succeeded)
            assertEquals(1, firstSync.pushedAccepted)
            assertEquals(0, firstSync.pushedRejected)
            assertEquals(SyncStatus.SYNCED.name, db.observedMediaDao().getById(itemId)?.syncStatus)

            // 3. Real expiration assignment + sync push
            val scheduled = repo.assignExpiration(itemId, ExpirationPreset.SEVEN_DAYS, "UTC", now = now).getOrThrow()
            assertEquals(LifecycleState.ACTIVE, scheduled.lifecycleState)
            val scheduleSync = coordinator.runSync(backendUrl)
            assertTrue("Expiration sync failed: ${scheduleSync.message}", scheduleSync.succeeded)
            assertEquals(1, scheduleSync.pushedAccepted)
            assertEquals(SyncStatus.SYNCED.name, db.observedMediaDao().getById(itemId)?.syncStatus)

            repo.assignExpiration(itemId, ExpirationPreset.SEVEN_DAYS, "UTC", now = now.plusSeconds(2)).getOrThrow()
            val rescheduled = coordinator.runSync(backendUrl)
            assertTrue(rescheduled.message, rescheduled.succeeded)
            assertEquals(1, rescheduled.pushedAccepted)

            // The disposable server can disconnect after commit, before returning its receipt.
            val kept = repo.markKeepForever(itemId, now = now.plusSeconds(5)).getOrThrow()
            assertEquals(LifecycleState.KEPT_FOREVER, kept.lifecycleState)
            assertEquals(SyncStatus.PENDING_SYNC, kept.syncStatus)
            val pending = db.syncOutboxDao().getPending().single()
            val wrongOrigin = coordinator.runSync("http://127.0.0.1:1")
            assertFalse("Changed origin must fail closed", wrongOrigin.succeeded)
            if (args.getString("interruptReceipt") == "true") {
                val interrupted = coordinator.runSync(backendUrl)
                assertFalse("Lost receipt must not be acknowledged", interrupted.succeeded)
                assertEquals(pending, db.syncOutboxDao().getPending().single())
            }
            assertEquals(1, db.syncOutboxDao().getPending(10).size)
            assertEquals(SyncStatus.PENDING_SYNC.name, db.observedMediaDao().getById(itemId)?.syncStatus)

            // 5. Reconnect drains queued Keep Forever to SYNCED
            val requestId = ReconciliationScheduler.triggerImmediateSync(context)
            val completed = withTimeout(120_000) {
                WorkManager.getInstance(context).getWorkInfoByIdFlow(requestId)
                    .first { it?.state?.isFinished == true }
            }
            assertEquals(WorkInfo.State.SUCCEEDED, completed?.state)
            if (args.getString("interruptWorker") == "true") {
                assertTrue("WorkManager must retry automatically", checkNotNull(completed).runAttemptCount > 1)
            }
            assertEquals(0, db.syncOutboxDao().getPending(10).size)
            assertEquals(SyncStatus.SYNCED.name, db.observedMediaDao().getById(itemId)?.syncStatus)
        } finally {
            foreground.close()
            creds.clearAuthTokens()
        }
    }
}
