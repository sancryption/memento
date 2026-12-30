"""Stage the isolated vivo test build. Run from repository root, then Gradle in the printed directory."""

import shutil
import uuid
from pathlib import Path

src = Path("apps/android")
out = src / "build/vivo-exact-11"
shutil.copytree(
    src,
    out,
    dirs_exist_ok=False,
    ignore=shutil.ignore_patterns("build", ".gradle", ".kotlin", ".idea", "*.db"),
)


def replace(path, old, new):
    p = out / path
    s = p.read_text(encoding="utf8")
    if s.count(old) != 1:
        raise ValueError(old)
    p.write_bytes(s.replace(old, new).encode())


replace(
    "app/build.gradle.kts",
    'applicationId = "com.memento.app"',
    'applicationId = "com.memento.app.captureprobe"',
)
replace(
    "media/build.gradle.kts",
    "testInstrumentationRunner =",
    'testApplicationId = "com.memento.media.phase14fixture"\n        testInstrumentationRunner =',
)
replace(
    "app/src/main/AndroidManifest.xml",
    "    <application",
    '    <queries><package android:name="com.memento.media.phase14fixture" /></queries>\n    <application',
)
replace("app/src/main/res/values/strings.xml", ">Memento<", ">Memento Test<")
replace(
    "app/src/main/kotlin/com/memento/app/MementoApplication.kt",
    '"MementoCapture"',
    '"MementoProbe"',
)
replace(
    "app/src/main/kotlin/com/memento/app/CaptureNotifications.kt",
    "setContentTitle(title)",
    'setContentTitle("Test - $title")',
)
t = "media/src/androidTest/kotlin/com/memento/media/CaptureVisibilityProbe.kt"
replace(t, '"com.memento.app"', '"com.memento.app.captureprobe"')
replace(t, '"com.android.systemui", title', '"com.android.systemui", "Test - $title"')


# Only the staged test publisher has this provider. A new run token invalidates old registrations.

run = uuid.uuid4().hex
fixture = "media/src/androidTest/kotlin/com/memento/media/"
(out / "media/src/androidTest/AndroidManifest.xml").write_text(
    """<manifest xmlns:android="http://schemas.android.com/apk/res/android">
 <application>
  <provider android:name="com.memento.media.FixtureIds" android:authorities="com.memento.media.phase14fixture.ids" android:exported="true"/>
 </application>
</manifest>
""",
    encoding="utf8",
)
(out / fixture / "FixtureIds.kt").write_text(
    """package com.memento.media

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri

class FixtureIds : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       args: Array<out String>?, sort: String?): MatrixCursor {
        check(callingPackage == "com.memento.app.captureprobe")
        val ctx = checkNotNull(context)
        check(ctx.packageManager.checkSignatures(android.os.Binder.getCallingUid(), android.os.Process.myUid()) == 0)
        check(android.os.Process.myUserHandle() == android.os.UserHandle.getUserHandleForUid(1100000))
        val ids = ctx.getSharedPreferences("RUN_TOKEN", 0).all.keys
        return MatrixCursor(arrayOf("fixture", "generation")).apply {
            for (entry in ids) {
                val fixtureUri = Uri.parse(entry)
                check(fixtureUri.authority == "media")
                val id = android.content.ContentUris.parseId(fixtureUri)
                val token = android.os.Binder.clearCallingIdentity()
                try {
                    ctx.contentResolver.query(fixtureUri, arrayOf("owner_package_name", "generation_added"),
                        "_id = ? AND owner_package_name = ?", arrayOf(id.toString(), ctx.packageName), null)?.use { row ->
                        if (row.moveToFirst() && row.getString(0) == ctx.packageName) {
                            addRow(arrayOf(entry, row.getLong(1)))
                        }
                    }
                } finally {
                    android.os.Binder.restoreCallingIdentity(token)
                }
            }
        }
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri = error("Read only")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
}
""".replace("RUN_TOKEN", run),
    encoding="utf8",
)

publisher = fixture + "PublishedCaptureTest.kt"
replace(
    publisher,
    "        val access = MediaPermissionInspector.inspect(context)",
    """        check(android.os.Process.myUserHandle() == android.os.UserHandle.getUserHandleForUid(1100000))
        check(context.packageName == "com.memento.media.phase14fixture")
        val access = MediaPermissionInspector.inspect(context)""",
)
replace(
    publisher,
    "        // No read grants. Only this test APK's own rows are visible.",
    """        check(uri == android.content.ContentUris.withAppendedId(collection, android.content.ContentUris.parseId(uri)))
        check(context.getSharedPreferences("RUN_TOKEN", 0).edit().putBoolean(uri.toString(), true).commit())
        android.util.Log.i("MementoFixture", "registered id=" + android.content.ContentUris.parseId(uri))""".replace(
        "RUN_TOKEN", run
    ),
)

observer = "media/src/main/kotlin/com/memento/media/MediaStoreObserver.kt"
replace(
    observer,
    "        val projection = buildList {",
    """        check(android.os.Process.myUserHandle() == android.os.UserHandle.getUserHandleForUid(1100000))
        val publisher = "com.memento.media.phase14fixture"
        val authority = "com.memento.media.phase14fixture.ids"
        val verified = mutableMapOf<String, Long>()
        val fixtures = if (context.packageName == publisher) {
            context.getSharedPreferences("RUN_TOKEN", 0).all.keys
        } else {
            check(context.packageName == "com.memento.app.captureprobe")
            val pm = context.packageManager
            check(pm.resolveContentProvider(authority, 0)?.packageName == publisher)
            check(pm.checkSignatures(context.packageName, publisher) == 0)
            checkNotNull(resolver.query(Uri.parse("content://" + authority), null, null, null, null)).use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) {
                        verified[cursor.getString(0)] = cursor.getLong(1)
                        add(cursor.getString(0))
                    }
                }
            }
        }
        val exactIds = fixtures.mapNotNull { value ->
            val id = ContentUris.parseId(Uri.parse(value))
            id.takeIf { it > 0 && ContentUris.withAppendedId(collectionUri, it).toString() == value }
        }
        if (exactIds.isEmpty()) return VolumeDiscoveryResult(
            volumeName, emptyList(), lastGeneration, lastDateModifiedSeconds, true,
        )
        val projection = buildList {
            if (context.packageName == publisher) add(MediaStore.MediaColumns.OWNER_PACKAGE_NAME)""".replace(
        "RUN_TOKEN", run
    ),
)
replace(
    observer,
    "                    selection,",
    """                    "_id IN (" + exactIds.joinToString(",") + ")",
                    if (context.packageName == publisher) "owner_package_name = 'com.memento.media.phase14fixture'" else null,
                    selection,""",
)
replace(
    observer,
    "                    val mediaStoreId = cursor.getLong(idIdx)",
    """                    val mediaStoreId = cursor.getLong(idIdx)
                    check(mediaStoreId in exactIds)
                    if (context.packageName == publisher) {
                        check(cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.OWNER_PACKAGE_NAME)) == publisher)
                    } else {
                        val registered = ContentUris.withAppendedId(collectionUri, mediaStoreId).toString()
                        check(verified[registered] == cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.GENERATION_ADDED)))
                    }""",
)
shutil.copyfile(src / "tests/FixtureActions.kt", out / fixture / "FixtureActions.kt")
replace(
    "app/src/main/kotlin/com/memento/app/MementoApplication.kt",
    "        super.onCreate()",
    """        super.onCreate()
        check(android.os.Process.myUserHandle() == android.os.UserHandle.getUserHandleForUid(1100000))
        scope.launch(Dispatchers.IO) {
            val db = MementoDatabase.getInstance(this@MementoApplication)
            com.memento.data.MediaRepository(db).observeMediaItems().collect { rows ->
                traceCapture("snapshot count=" + rows.size + " pending=" + rows.count { it.isNewlyDetected })
                for (row in rows) {
                    traceCapture("fixture id=" + row.mediaStoreId + " version=" + row.lifecycleVersion +
                        " keep=" + row.keepForever + " expiry=" + row.expiresAtEpochMs)
                }
            }
        }""",
)
# Some secondary profiles do not expose application INFO events to shell logcat.
app = "app/src/main/kotlin/com/memento/app/MementoApplication.kt"
replace(
    app,
    "internal fun traceCapture(stage: String) {",
    """private lateinit var probeFile: java.io.File

@Synchronized
internal fun traceCapture(stage: String) {
    if (::probeFile.isInitialized) probeFile.appendText(
        System.currentTimeMillis().toString() + " " + android.os.SystemClock.elapsedRealtime() + " " + stage + "\\n"
    )""",
)
replace(
    app,
    "        super.onCreate()",
    """        super.onCreate()
        probeFile = java.io.File(filesDir, "phase14.log")""",
)
for target in (publisher, t, fixture + "FixtureActions.kt"):
    path = out / target
    code = path.read_text(encoding="utf8")
    code = code.replace('android.util.Log.i("MementoFixture", ', "fixtureTrace(")
    code = code.replace('Log.i("MementoFixture", ', "fixtureTrace(")
    path.write_text(code, encoding="utf8")
(out / fixture / "FixtureTrace.kt").write_text(
    """package com.memento.media

internal fun fixtureTrace(stage: String) {
    val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
    check(android.os.Process.myUserHandle() == android.os.UserHandle.getUserHandleForUid(1100000))
    java.io.File(ctx.filesDir, "phase14.log").appendText(
        System.currentTimeMillis().toString() + " " + android.os.SystemClock.elapsedRealtime() + " " + stage + "\\n"
    )
}
""",
    encoding="utf8",
)
replace(
    observer,
    "        if (exactIds.isEmpty()) return VolumeDiscoveryResult(",
    """        fun timing(message: String) {
            if (context.packageName != publisher) java.io.File(context.filesDir, "phase14.log").appendText(
                System.currentTimeMillis().toString() + " " + android.os.SystemClock.elapsedRealtime() + " " + message + "\\n"
            )
        }
        timing("registry total=" + fixtures.size + " type=" + mediaType + " exact=" + exactIds + " since=" + lastGeneration)
        if (exactIds.isEmpty()) return VolumeDiscoveryResult(""",
)
replace(
    observer,
    "                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)",
    """                timing("cursor rows=" + cursor.count)
                if (lastGeneration == 0L && cursor.count == 0 && context.packageName != publisher) {
                    for (id in exactIds) {
                        val uri = ContentUris.withAppendedId(collectionUri, id)
                        resolver.query(uri, arrayOf(MediaStore.MediaColumns.OWNER_PACKAGE_NAME),
                            "_id = ?", arrayOf(id.toString()), null)?.use { one ->
                            val state = when {
                                !one.moveToFirst() -> "invisible"
                                one.isNull(0) -> "redacted"
                                one.getString(0) == publisher -> "verified"
                                else -> "mismatch"
                            }
                            timing("item id=" + id + " ownerCheck=" + state)
                        }
                    }
                }
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)""",
)
print(out)
