package com.memento.data

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.core.SecureCredentialStore
import com.memento.data.db.*
import com.memento.domain.LocalAction
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test

/** Disposable loopback fixture from device-sync.test.mjs. Never open the app library. */
class ReceiptInteropTest {
    @Test
    fun lostAcknowledgement() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeNotNull(args.getString("interop"))
        val run = UUID.fromString(args.getString("interop")).toString()
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val context = object : ContextWrapper(target) {
            override fun getSharedPreferences(name: String, mode: Int) =
                target.getSharedPreferences("$run-$name", mode)
        }
        val origin = "http://127.0.0.1:19583"
        fun fixture(stage: String) = JSONObject(URL("$origin/$run/$stage").readText())
        val session = fixture("session")
        val credentials = SecureCredentialStore(context)
        credentials.saveAuthTokens(SecureCredentialStore.StoredAuthTokens(session.getString("token"),
            session.getString("expiresAt"), session.getString("userId"), session.getString("refreshToken"), origin))
        val client = MementoBackendClient(credentials)
        val device = client.registerDevice(origin, "Isolated Android").getOrThrow()
        val data = fixture(device)
        val db = MementoDatabase.getInstance(context)
        try {
            val journal = db.cleanupJournal()
            val review = data.getString("reviewId")
            journal.begin(CleanupEntry(review, db.owner, review, data.getString("referenceId"),
                data.getString("itemId"), LocalAction.TRASH, 3, 4, 1, "private-identity", "private-digest", 0, 1))
            val recovery = CleanupRecovery(journal, db.owner, client::lookupReview,
                { error("No handoff") }, client::uploadReceipt)
            assertTrue(recovery.run(System.currentTimeMillis()))
            val pending = journal.queued().single()
            assertEquals(ReceiptOutcome.UNAVAILABLE, pending.outcome)
            assertFalse(recovery.run(System.currentTimeMillis()))
            val ack = journal.byReview(review)!!
            assertEquals(pending.receiptId, ack.receiptId)
            assertEquals(2, ack.attempts)
            assertEquals(Delivery.ACKNOWLEDGED, ack.delivery)
        } finally {
            credentials.clearAuthTokens()
            db.close()
        }
    }
}
