package com.memento.app

import android.net.Uri
import android.provider.DocumentsContract
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.media.SelectedMediaSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Cross-UID platform grants from the synthetic data test APK, never the gallery. */
class SelectedGrantRecoveryTest {
    @Test
    fun verifySelectedAccess() = runBlocking {
        val stage = InstrumentationRegistry.getArguments().getString("fixtureStage")
        org.junit.Assume.assumeNotNull(stage)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName == "com.memento.app.verification")
        val library = "synthetic-grants"
        val source = SelectedMediaSource(context, library)
        val single = Uri.parse("content://com.memento.data.test.synthetic/picker/fixture")
        val tree = DocumentsContract.buildTreeDocumentUri("com.memento.data.test.synthetic", "fixture")
        if (stage == "retain" || stage == "regrant") {
            val grant = kotlinx.coroutines.CompletableDeferred<Int>()
            val request = android.content.Intent("com.memento.test.GRANT")
                .setClassName("com.memento.data.test", "com.memento.data.FixtureGrantReceiver")
                .addFlags(android.content.Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            context.sendOrderedBroadcast(request, null, object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, intent: android.content.Intent) {
                    grant.complete(resultCode)
                }
            }, null, 0, null, null)
            assertEquals(android.app.Activity.RESULT_OK, kotlinx.coroutines.withTimeout(10000) { grant.await() })
            assertEquals(0, source.retain(listOf(single, tree)))
        }
        val result = source.scan()
        assertEquals(2, result.size)
        val state = context.getSharedPreferences(library, 0)
        if (stage == "revoked") {
            assertTrue(result.all { !it.available && it.errorCode == "GRANT_REVOKED" && it.records.isEmpty() })
        } else {
            assertTrue(result.map { it.errorCode }.toString(), result.all { it.available })
            val records = result.flatMap { it.records }
            assertEquals(setOf("child.png", "selected.png"), records.map { it.displayName }.toSet())
            val identifiers = records.map { it.identityToken }.toSet()
            if (stage == "retain") assertTrue(state.edit().putStringSet("tokens", identifiers).commit())
            else assertEquals(state.getStringSet("tokens", null), identifiers)
        }
    }
}
