package com.memento.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

/** Test APK only. No storage backend and no forwarding to other providers. */
class SyntheticMediaProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): MatrixCursor {
        val fields = checkNotNull(projection)
        return MatrixCursor(fields).apply {
            when (uri.path) {
                "/picker/fixture" -> addRow(arrayOf<Any>("selected.png", 64L))
                "/tree/fixture/document/fixture/children" ->
                    addRow(arrayOf<Any>("child", "image/png", "child.png", 32L, 1000L))
                else -> error("Unexpected synthetic URI")
            }
        }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri = error("Read only")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = error("Read only")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        error("Read only")
}

class FixtureGrantReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: android.content.Context, intent: Intent) {
        if (intent.action != "com.memento.test.GRANT") return
        changeGrants(context, "grant")
        resultCode = android.app.Activity.RESULT_OK
    }
}

class SyntheticGrantControlTest {
    @Test
    fun changeFixtureGrants() {
        val action = InstrumentationRegistry.getArguments().getString("fixtureAction")
        org.junit.Assume.assumeNotNull(action)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        changeGrants(context, checkNotNull(action))
    }
}

private fun changeGrants(context: android.content.Context, action: String) {
        check(context.packageName == "com.memento.data.test")
        val target = "com.memento.app.verification"
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        val flags = read or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        for (uri in listOf(Uri.parse("content://com.memento.data.test.synthetic/picker/fixture"),
            DocumentsContract.buildTreeDocumentUri("com.memento.data.test.synthetic", "fixture"))) {
            when (action) {
                "grant" -> context.grantUriPermission(target, uri,
                    if (DocumentsContract.isTreeUri(uri)) flags or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION else flags)
                "revoke" -> context.revokeUriPermission(uri, read)
                else -> error("Unknown fixture action")
            }
        }
    }
