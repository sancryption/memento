package com.memento.data

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.core.SecureCredentialStore
import com.memento.data.db.MementoDatabase
import com.memento.data.db.CleanupEntry
import com.memento.data.db.ReceiptOutcome
import com.memento.domain.LocalAction
import com.memento.domain.MediaType
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Invoke in separate instrumentation processes with the same recoveryRun UUID. */
@RunWith(AndroidJUnit4::class)
class ProcessRecoveryTest {
    @Test
    fun resumeDurableState() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeNotNull(args.getString("recoveryRun"))
        val run = UUID.fromString(args.getString("recoveryRun")).toString()
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val context = object : ContextWrapper(target) {
            override fun getSharedPreferences(name: String, mode: Int) =
                target.getSharedPreferences("$run-$name", mode)
        }
        val state = context.getSharedPreferences("fixture", Context.MODE_PRIVATE)
        val store = SecureCredentialStore(context)
        when (args.getString("stage")) {
            "stage" -> {
                val session = SecureCredentialStore.StoredAuthTokens(
                    UUID.randomUUID().toString(), "2030-01-01T00:00:00Z", run, UUID.randomUUID().toString(),
                    "https://fixture.invalid",
                )
                store.saveAuthTokens(session)
                store.getOrCreateDeviceIdentity()
                val binding = UUID.randomUUID().toString()
                store.stageRegistration(binding, session)
                assertTrue(state.edit().putString("binding", binding).commit())
            }
            "queue" -> {
                assertFalse(store.isDeviceRegistered())
                val binding = checkNotNull(state.getString("binding", null))
                assertEquals(binding, store.getOrCreateDeviceIdentity().deviceId)
                val session = checkNotNull(store.loadAuthTokens())
                store.completeRegistration(binding, session)
                val rotated = session.copy(refreshToken = UUID.randomUUID().toString())
                store.saveAuthTokens(rotated, expected = session)
                assertTrue(runCatching { store.saveAuthTokens(session, expected = session) }.isFailure)
                val db = MementoDatabase.getInstance(context)
                val item = IncomingObservation(
                    UUID.randomUUID().toString(), "synthetic", "content://test/1", "fixture", 1,
                    "fixture.png", "image/png", MediaType.IMAGE, 1, 1, 1, null, null, 1000, 1000, 1,
                )
                MediaRepository(db).applyReconciliation(listOf(item), emptyList(), null, "UTC")
                // Simulate only the journal boundary. No platform request is constructed.
                val journal = db.cleanupJournal()
                journal.begin(CleanupEntry("pending", db.owner, "pending", "batch",
                    "unconfirmed", LocalAction.TRASH, 3, 4, 1, "pending-identity", "digest", 0, 1))
                journal.prepare(CleanupEntry(run, db.owner, UUID.randomUUID().toString(), "batch",
                    item.itemId, LocalAction.TRASH, 3, 4, 1, "synthetic", "digest", 100, 1))
                assertEquals(1, journal.markHandoff(run, 2))
                val head = checkNotNull(db.syncOutboxDao().nextSendable())
                assertTrue(state.edit().putString("item", item.itemId).putString("event", head.clientEventId)
                    .putString("key", head.idempotencyKey).commit())
            }
            "ack", "verify" -> {
                assertTrue(store.isDeviceRegistered())
                val db = MementoDatabase.getInstance(context)
                val row = checkNotNull(db.observedMediaDao().getByIdentityToken("synthetic"))
                assertEquals(state.getString("item", null), row.id)
                val journal = db.cleanupJournal()
                journal.recoverExpired(101)
                if (args.getString("stage") == "ack") {
                    assertTrue(journal.busy("unconfirmed", "pending-identity"))
                    assertEquals(0, journal.markHandoff("pending", 1))
                    journal.resolve("pending", com.memento.data.db.Confirmation.REJECTED, null, null, null, 101)
                }
                assertFalse(journal.busy("unconfirmed", "pending-identity"))
                assertEquals(com.memento.data.db.Confirmation.REJECTED, journal.byReview("pending")!!.confirmation)
                val receipt = journal.queued().single()
                assertEquals(ReceiptOutcome.UNCERTAIN, receipt.outcome)
                assertEquals(0, journal.markHandoff(run, 3))
                assertTrue(journal.busy(row.id, "synthetic"))
                if (args.getString("stage") == "ack") {
                    assertTrue(state.edit().putString("receipt", checkNotNull(receipt.receiptId)).commit())
                } else {
                    assertEquals(state.getString("receipt", null), receipt.receiptId)
                }
                val queue = db.syncOutboxDao()
                if (args.getString("stage") == "ack") {
                    val head = checkNotNull(queue.nextSendable())
                    assertEquals(state.getString("event", null), head.clientEventId)
                    assertEquals(state.getString("key", null), head.idempotencyKey)
                    queue.markResult(head.clientEventId, "ACCEPTED", null, 2000)
                } else {
                    assertNull(queue.nextSendable())
                    assertFalse(queue.hasUnresolved(row.id))
                }
            }
            else -> error("Missing recovery stage")
        }
        Unit
    }
}
