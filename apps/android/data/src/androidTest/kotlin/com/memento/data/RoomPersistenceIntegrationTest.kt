package com.memento.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.data.db.*
import com.memento.domain.LocalAction
import com.memento.domain.ExpirationPreset
import com.memento.domain.LifecycleState
import com.memento.domain.MediaType
import com.memento.domain.ObservationAvailability
import com.memento.domain.PermissionAccessLevel
import com.memento.domain.SyncStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RoomPersistenceIntegrationTest {
    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        MementoDatabase::class.java,
    )

    private lateinit var db: MementoDatabase
    private lateinit var repository: MediaRepository

    @Test
    fun captureBaselineBurstAndOfflineDecisionSurviveReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val run = InstrumentationRegistry.getArguments().getString("captureRun")?.let { UUID.fromString(it) }
        val name = "capture-${UUID.randomUUID()}.db"
        migrationHelper.createDatabase(name, 4).close()
        fun open() = Room.databaseBuilder(context, MementoDatabase::class.java, name).build()
        suspend fun withStore(block: suspend (MementoDatabase) -> Unit) {
            val store = open()
            try { block(store) } finally { store.close() }
        }
        fun row(n: Long) = IncomingObservation(UUID.randomUUID().toString(), "token-$n",
            "content://test/$n", "test", n, "fixture.png", "image/png", MediaType.IMAGE,
            1, 1, 1, null, null, n * 1000, n * 1000, n, n)
        val old = row(1)
        // The provider hid row 2 during a scan, then published it at generation 3.
        val burst = listOf(row(2).copy(generationModified = 3), row(3))
        val cp = VolumeCheckpointInput("test", 1, 1, PermissionAccessLevel.FULL_ACCESS, true, null, "v1")
        suspend fun MediaRepository.pending() =
            com.memento.domain.LibraryProjector.intakeQueue(observeMediaItems().first())
        try {
            suspend fun exerciseBurst(store: MementoDatabase) {
                val repo = MediaRepository(store)
                repo.applyReconciliation(listOf(old), listOf(cp), null, "UTC")
                assertTrue(repo.pending().isEmpty())
                repo.applyReconciliation(listOf(old), listOf(cp.copy(lastGenerationModified = 2)), null, "UTC")
                val beforeBurst = repo.scanCheckpoints()
                repeat(2) {
                    repo.applyReconciliation(burst + old.copy(generationModified = 3),
                        listOf(cp.copy(lastGenerationModified = 3)), null, "UTC")
                }
                assertEquals(burst.map { it.itemId }, repo.pending().map { it.id })
                assertEquals(repo.pending(), repo.pendingCaptures())
                val stale = runCatching {
                    repo.applyReconciliation(emptyList(), listOf(cp), emptySet(), "UTC",
                        expectedCheckpoints = beforeBurst)
                }
                assertTrue(stale.exceptionOrNull() is ScanSuperseded)
                assertEquals(burst.map { it.itemId }, repo.pendingCaptures().map { it.id })
                val first = repo.pending().first()
                suspend fun save() = repo.assignExpiration(first.id, ExpirationPreset.SEVEN_DAYS,
                    "UTC", expectedVersion = first.lifecycleVersion)
                assertEquals(SyncStatus.PENDING_SYNC, save().getOrThrow().syncStatus)
                assertTrue(save().isFailure)
                assertTrue(store.cleanupJournal().observe().first().isEmpty())
                assertEquals(burst.last().itemId, repo.pending().single().id)
                repo.applyReconciliation(listOf(row(4)), listOf(cp.copy(lastGenerationModified = 4,
                    providerVersion = "v2")), null, "UTC")
                assertEquals(burst.last().itemId, repo.pending().single().id)
            }
            withStore { exerciseBurst(it) }
            if (run != null) exerciseBurst(captureStore(run))
            withStore { store ->
                val repo = MediaRepository(store)
                assertEquals(burst.last().itemId, repo.pending().single().id)
                val saved = repo.observeMediaItems().first().single { it.id == burst.first().itemId }
                assertEquals(SyncStatus.PENDING_SYNC, saved.syncStatus)
                assertNotNull(saved.expiresAtEpochMs)
                assertTrue(store.cleanupJournal().observe().first().isEmpty())
            }
        } finally {
            if (InstrumentationRegistry.getArguments().getString("retainFixture") != "true") {
                context.deleteDatabase(name)
            }
        }
    }

    // Use the production owner guard and a stable, fixture-only device identity.
    private fun captureStore(run: UUID): MementoDatabase {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val context = object : android.content.ContextWrapper(target) {
            override fun getSharedPreferences(name: String, mode: Int) =
                target.getSharedPreferences("$run-$name", mode)
        }
        return MementoDatabase.getInstance(context)
    }

    // Run in a second instrumentation process with the retained synthetic captureRun.
    @Test
    fun captureDecisionSurvivesProcessRestart() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        org.junit.Assume.assumeTrue(args.containsKey("captureRun"))
        val run = UUID.fromString(args.getString("captureRun"))
        val store = captureStore(run)
        val repo = MediaRepository(store)
        val saved = repo.observeMediaItems().first().single { it.identityToken == "token-2" }
        assertNotNull(saved.expiresAtEpochMs)
        assertEquals(SyncStatus.PENDING_SYNC, saved.syncStatus)
        assertEquals("token-3", repo.pendingCaptures().single().identityToken)
        assertTrue(store.cleanupJournal().observe().first().isEmpty())
    }

    @Test
    fun migrationFromThreeKeepsExistingUncertainReceipt() = runBlocking {
        val name = "journal-${UUID.randomUUID()}.db"
        migrationHelper.createDatabase(name, 3).use { old ->
            old.execSQL("""INSERT INTO cleanup_journal
                (operationId,scopeAccount,scopeOrigin,scopeDevice,reviewId,referenceId,itemId,action,
                reviewedVersion,frozenVersion,observationVersion,identityToken,evidenceDigest,acceptedUntil,
                createdAt,activeItem,activeIdentity,boundary,callback,handedAt,reconciledAt,receiptId,outcome,delivery,attempts)
                VALUES ('op','a','o','d','review','batch','item','TRASH',3,4,1,'token','digest',50,1,
                'item','token','RECONCILED','LOST',2,51,'receipt','UNCERTAIN','QUEUED',1)""")
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val upgraded = Room.databaseBuilder(context, MementoDatabase::class.java, name).build()
        try {
            val entry = upgraded.cleanupJournal().queued().single()
            assertEquals("receipt", entry.receiptId)
            assertNull(entry.confirmation)
            assertEquals("token", entry.activeIdentity)
        } finally {
            upgraded.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun lostConfirmationAndMixedDeliveryRemainScoped() = runBlocking {
        val journal = db.cleanupJournal()
        val pending = CleanupEntry("review", db.owner, "review", "batch", "item", LocalAction.TRASH,
            3, 4, 1, "identity", "digest", 0, 1)
        journal.begin(pending)
        journal.recoverExpired(500)
        assertTrue(journal.busy("item", "identity"))
        assertTrue(journal.queued().isEmpty())
        val other = CleanupEntry("other", db.owner, "second", "batch", "two", LocalAction.TRASH,
            3, 4, 1, "other-token", "digest", 50, 1)
        journal.prepare(other)
        journal.markHandoff("other", 2)
        var online = false
        val recovery = CleanupRecovery(journal, db.owner, {
            if (!online) throw java.io.IOException()
            ReviewStatus(Confirmation.EXPIRED, if (it.itemId == "two") "other" else "server", 50)
        }, { LocalCheck.IDENTITY_CHANGED }, {
            if (!online) throw java.io.IOException()
            if (it.itemId == "two") throw ApiError(409, "STALE_VERSION", "fixture")
        })
        assertTrue(recovery.run(501))
        val receipt = journal.find("other")!!.receiptId
        assertEquals(Confirmation.UNKNOWN, journal.byReview("review")!!.confirmation)
        online = true
        assertFalse(recovery.run(502))
        journal.resolve("review", Confirmation.ACCEPTED, "server", 50, null, 503)
        assertEquals(Delivery.ACKNOWLEDGED, journal.find("server")!!.delivery)
        assertEquals(ReceiptOutcome.UNAVAILABLE, journal.find("server")!!.outcome)
        assertEquals(0, journal.markHandoff("server", 3))
        val uncertain = journal.find("other")!!
        assertEquals(receipt, uncertain.receiptId)
        assertEquals(LocalCheck.IDENTITY_CHANGED, uncertain.localCheck)
        assertEquals(Delivery.BLOCKED, uncertain.delivery)
        assertTrue(journal.busy("two", "other-token"))
        assertEquals(ReceiptOutcome.UNCERTAIN, uncertain.outcome)
    }

    @Test
    fun conflictBlocksDependentEventsButAllowsUnrelatedItems() = runBlocking {
        val first = IncomingObservation(
            UUID.randomUUID().toString(), "one", "content://test/1", "test", 1, "one.png", "image/png",
            MediaType.IMAGE, 1L, 1, 1, null, null, 1000L, 1000L, 1L,
        )
        val second = first.copy(itemId = UUID.randomUUID().toString(), identityToken = "two",
            contentUri = "content://test/2", mediaStoreId = 2)
        repository.applyReconciliation(listOf(first, second), emptyList(), null, "UTC")
        val queue = db.syncOutboxDao()
        val head = queue.getPending().first { it.itemId == first.itemId }
        val dependent = head.copy(clientEventId = UUID.randomUUID().toString(),
            idempotencyKey = UUID.randomUUID().toString(), createdAtEpochMs = head.createdAtEpochMs - 1)
        assertTrue(queue.insertIgnore(dependent) != -1L)
        assertEquals(head.clientEventId, queue.nextSendable()?.clientEventId)
        queue.markResult(head.clientEventId, "CONFLICT", "STALE_VERSION", 2000L)
        assertEquals(second.itemId, queue.nextSendable()?.itemId)
        assertTrue(queue.hasIssues())
        assertTrue(queue.getPending().contains(dependent))
        queue.markResult(head.clientEventId, "ACCEPTED", null, 3000L)
        assertTrue(queue.getPending().contains(dependent))
    }

    @Test
    fun unavailableGrantRetainsMappingAndDecisionUntilRegrant() = runBlocking {
        val fixture = IncomingObservation(
            UUID.randomUUID().toString(), "grant-token", "content://test/grant", "grant-fixture", 0,
            "test.png", "image/png", MediaType.IMAGE, 10, 1, 1, null, null, 1000, 1000, null,
        )
        repository.applyReconciliation(listOf(fixture), emptyList(), null, "UTC")
        repository.markKeepForever(fixture.itemId).getOrThrow()
        for ((error, status) in listOf(
            "GRANT_REVOKED" to ObservationAvailability.PERMISSION_REQUIRED,
            "GRANT_UNAVAILABLE" to ObservationAvailability.UNAVAILABLE,
        )) {
            repository.checkGrant(fixture.volumeName, emptySet(), error)
            val item = repository.observeMediaItems().first().single()
            assertTrue(item.keepForever)
            assertEquals(status, item.availability)
        }
        repository.applyReconciliation(listOf(fixture.copy(itemId = UUID.randomUUID().toString())), emptyList(), null, "UTC")
        val again = repository.observeMediaItems().first().single()
        assertTrue(again.keepForever)
        assertEquals(fixture.itemId, again.id)
        assertEquals(ObservationAvailability.AVAILABLE, again.availability)
    }

    @Test
    fun providerResetDoesNotTransferAProtectedDecisionToReusedCoordinates() = runBlocking {
        val original = IncomingObservation(
            UUID.randomUUID().toString(), "provider-1", "content://test/1", "test", 1, "same.png", "image/png",
            MediaType.IMAGE, 1L, 1, 1, null, null, 1000L, 1000L, 1L,
        )
        val cp = VolumeCheckpointInput("test", 1, 1, PermissionAccessLevel.FULL_ACCESS, true, null)
        repository.applyReconciliation(listOf(original), listOf(cp), setOf("provider-1"), "UTC")
        repository.markKeepForever(original.itemId).getOrThrow()
        val replacement = original.copy(itemId = UUID.randomUUID().toString(), identityToken = "provider-2")
        repository.applyReconciliation(listOf(replacement), emptyList(), null, "UTC")
        val paused = checkNotNull(db.observedMediaDao().getById(original.itemId))
        assertEquals("UNAVAILABLE", paused.availability)
        assertTrue(paused.keepForever)
        repository.applyReconciliation(listOf(replacement), listOf(cp), setOf("provider-2"), "UTC")
        val old = checkNotNull(db.observedMediaDao().getById(original.itemId))
        assertTrue(old.keepForever)
        assertEquals("MISSING", old.availability)
        val fresh = checkNotNull(db.observedMediaDao().getById(replacement.itemId))
        assertFalse(fresh.keepForever)
        // A reused coordinate without generation evidence is not a verified new capture.
        assertFalse(fresh.isNewlyDetected)
        assertEquals("AWAITING_DECISION", fresh.lifecycleState)
        repository.applyReconciliation(listOf(replacement.copy(itemId = UUID.randomUUID().toString())),
            listOf(cp), setOf("provider-2"), "UTC")
        assertEquals(2, db.observedMediaDao().countAll())
    }

    @Test
    fun largeLibraryRescanPreservesMappingsAcrossQueryBatches() = runBlocking {
        val rows = (1L..5000L).map { index ->
            IncomingObservation(UUID.randomUUID().toString(), "fixture-$index", "content://test/$index",
                "test", index, "fixture.png", "image/png", MediaType.IMAGE, 1, 1, 1, null, null, 1000, 1000, 1)
        }
        val start = android.os.SystemClock.elapsedRealtime()
        val initial = repository.applyReconciliation(rows, emptyList(), null, "UTC", enqueueOutbox = false)
        val inserted = android.os.SystemClock.elapsedRealtime()
        val repeated = repository.applyReconciliation(rows.reversed(), emptyList(), null, "UTC", enqueueOutbox = false)
        val elapsed = android.os.SystemClock.elapsedRealtime()
        InstrumentationRegistry.getInstrumentation().sendStatus(2, android.os.Bundle().apply {
            putString("stream", "5000 items, insert ${inserted-start} ms, rescan ${elapsed-inserted} ms")
        })
        assertEquals(5000, initial.insertedCount)
        assertEquals(0, repeated.updatedCount + repeated.insertedCount)
        assertEquals(5000, db.observedMediaDao().countAll())
    }

    @Test
    fun serverDecisionRequiresAnUnchangedReviewAndPreservesAudit() = runBlocking {
        val item = IncomingObservation(UUID.randomUUID().toString(), "fixture", "content://test/1", "test", 1,
            "fixture.png", "image/png", MediaType.IMAGE, 1, 1, 1, null, null, 1000, 1000, 1)
        repository.applyReconciliation(listOf(item), emptyList(), null, "UTC", enqueueOutbox = false)
        repository.assignExpiration(item.itemId, ExpirationPreset.ONE_HOUR, "UTC").getOrThrow()
        val queue = db.syncOutboxDao()
        val head = checkNotNull(queue.nextSendable())
        queue.markResult(head.clientEventId, "CONFLICT", "STALE_VERSION", 2000)
        val event = PulledLifecycleEvent("server", "3", item.itemId, 4, "KEPT_FOREVER", null, "UTC")
        val stale = db.reviewSnapshot(item.itemId, event, null)
        repository.assignExpiration(item.itemId, ExpirationPreset.SEVEN_DAYS, "UTC").getOrThrow()
        assertTrue(runCatching { db.applyReviewedConflict(stale) }.isFailure)
        assertTrue(queue.hasIssues())
        assertNull(queue.nextSendable())
        val renewed = db.reviewSnapshot(item.itemId, event, null)
        assertEquals(2, renewed.affectedCount)
        db.applyReviewedConflict(renewed)
        assertFalse(queue.hasUnresolved(item.itemId))
        assertTrue(checkNotNull(db.observedMediaDao().getById(item.itemId)).keepForever)
        assertTrue(runCatching { db.applyReviewedConflict(renewed) }.isFailure)
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sync_outbox WHERE status='SUPERSEDED'").use {
            assertTrue(it.moveToFirst())
            assertEquals(2, it.getInt(0))
        }
    }

    @Test fun migrationAndInterruptedHandoff() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "cleanup-${UUID.randomUUID()}.db"
        migrationHelper.createDatabase(name, 2).close()
        fun open() = Room.databaseBuilder(context, MementoDatabase::class.java, name).build()
        suspend fun withOpenDatabase(block: suspend (MementoDatabase) -> Unit) {
            val database = open()
            try { block(database) } finally { database.close() }
        }
        val row = CleanupEntry("op", db.owner, "review", "batch", "item", LocalAction.TRASH,
            3, 4, 2, "token", "digest", 100, 1)
        withOpenDatabase { database ->
            val journal = database.cleanupJournal()
            assertTrue(journal.queued().isEmpty())
            journal.prepare(row)
            journal.prepare(row)
            assertTrue(runCatching { journal.prepare(row.copy(operationId = "other", reviewId = "other")) }.isFailure)
            assertEquals(1, journal.markHandoff("op", 20))
            assertEquals(0, journal.markHandoff("op", 21))
        }
        withOpenDatabase { database ->
            val journal = database.cleanupJournal()
            journal.recoverExpired(101)
            val receipt = journal.queued().single()
            assertEquals(ReceiptOutcome.UNCERTAIN, receipt.outcome)
            assertEquals(CallbackEvidence.LOST, receipt.callback)
            assertEquals(0, journal.callback("op", CallbackEvidence.APPROVED))
            journal.reconcile("op", 102)
            assertEquals(receipt, journal.queued().single())
            journal.delivered(requireNotNull(receipt.receiptId), Delivery.ACKNOWLEDGED)
            assertTrue(journal.queued().isEmpty())
            assertEquals("item", journal.find("op")?.activeItem)
        }
        context.deleteDatabase(name)
        Unit
    }

    @Test fun independentCallbacksCannotClaimBatchSuccess() = runBlocking {
        val journal = db.cleanupJournal()
        for (signal in CallbackEvidence.entries) {
            val id = signal.name
            journal.prepare(CleanupEntry(id, db.owner, id, "batch", id, LocalAction.RESTORE,
                3, 3, 2, id, "digest", 100, 1))
            if (signal != CallbackEvidence.NONE) {
                journal.markHandoff(id, 5)
                repeat(2) { journal.callback(id, signal) }
            }
        }
        journal.recoverExpired(101)
        assertEquals(CallbackEvidence.entries.size, journal.queued().size)
        assertEquals(1, journal.queued().count { it.outcome == ReceiptOutcome.UNAVAILABLE })
        assertTrue(journal.queued().filter { it.handedAt != null }.all { it.outcome == ReceiptOutcome.UNCERTAIN })
    }

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, MementoDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MediaRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun pendingEventsSurviveSwitchesWithoutCrossingLibraries() = runBlocking {
        val namespace = UUID.randomUUID()
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val context = object : android.content.ContextWrapper(target) {
            override fun getSharedPreferences(name: String, mode: Int) =
                target.getSharedPreferences("$namespace-$name", mode)
        }
        val credentials = com.memento.core.SecureCredentialStore(context)
        val a = UUID.randomUUID().toString()
        val b = UUID.randomUUID().toString()
        val firstServer = "https://a.example.invalid"
        val secondServer = "https://b.example.invalid"
        fun login(user: String, server: String): MementoDatabase {
            val tokens = com.memento.core.SecureCredentialStore.StoredAuthTokens(
                UUID.randomUUID().toString(), "2030-01-01T00:00:00Z", user, UUID.randomUUID().toString(), server,
            )
            credentials.saveAuthTokens(tokens)
            credentials.getOrCreateDeviceIdentity()
            if (!credentials.isDeviceRegistered()) credentials.completeRegistration(UUID.randomUUID().toString(), tokens)
            return MementoDatabase.getInstance(context)
        }
        val library = login(a, firstServer)
        val itemId = UUID.randomUUID().toString()
        val observation = IncomingObservation(
            itemId, "fixture", "content://test/1", "external_primary", 1, "test.png", "image/png",
            MediaType.IMAGE, 1L, 1, 1, null, null, 1000L, 1000L, 1L,
        )
        MediaRepository(library).applyReconciliation(listOf(observation), emptyList(), null, "UTC")
        val event = library.syncOutboxDao().getPending().single()
        credentials.clearAuthTokens()
        assertTrue(MementoDatabase.getInstance(context).syncOutboxDao().getPending().isEmpty())
        for ((user, origin) in listOf(b to firstServer, a to secondServer)) {
            val other = login(user, origin)
            assertTrue(other.syncOutboxDao().getPending().isEmpty())
            assertNull(other.observedMediaDao().getById(itemId))
            other.syncOutboxDao().markResult(event.clientEventId, "ACCEPTED", null, 2000L)
            credentials.clearAuthTokens()
        }
        assertEquals(event, login(a, firstServer).syncOutboxDao().getPending().single())
        credentials.clearAuthTokens()
    }

    @Test
    fun unownedV1StaysQuarantinedWhileAFreshLibraryCanScan() {
        val dbName = "schema-v1-verify-${UUID.randomUUID()}.db"
        val created = migrationHelper.createDatabase(dbName, 1)
        assertTrue(created.isOpen)
        val legacyId = UUID.randomUUID().toString()
        created.execSQL("INSERT INTO inbox_events VALUES (?, '1', 'LIFECYCLE_TRANSITION', 1000)", arrayOf(legacyId))
        created.close()
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val context = object : android.content.ContextWrapper(target) {
            override fun getDatabasePath(name: String) =
                target.getDatabasePath(if (name == MementoDatabase.DATABASE_NAME) dbName else name)
            override fun getSharedPreferences(name: String, mode: Int) =
                target.getSharedPreferences("$legacyId-$name", mode)
        }
        assertTrue(MementoDatabase.hasQuarantinedLibrary(context))
        val fresh = MementoDatabase.getInstance(context)
        assertFalse(fresh.storageName == dbName)
        runBlocking {
            assertFalse(fresh.inboxEventDao().exists(legacyId))
            val item = IncomingObservation(UUID.randomUUID().toString(), "fresh", "content://test/1",
                "test", 1, "fixture.png", "image/png", MediaType.IMAGE, 1, 1, 1, null, null, 1000, 1000, 1)
            MediaRepository(fresh).applyReconciliation(listOf(item), emptyList(), null, "UTC")
            assertEquals(1, fresh.observedMediaDao().countAll())
        }
        android.database.sqlite.SQLiteDatabase.openDatabase(target.getDatabasePath(dbName).path, null,
            android.database.sqlite.SQLiteDatabase.OPEN_READONLY).use { legacy ->
            assertEquals(1, legacy.version)
            legacy.rawQuery("SELECT eventId FROM inbox_events", null).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(legacyId, cursor.getString(0))
            }
        }
    }

    @Test
    fun reconciliationWritesMetadataOnlyOutboxAndTracksCheckpointsAndMissing() = runBlocking {
        val itemId = UUID.randomUUID().toString().lowercase()
        val nowMs = 1_800_000_000_000L
        val obs = IncomingObservation(
            itemId = itemId,
            identityToken = "external_primary:42:1700000000",
            contentUri = "content://media/external_primary/images/media/42",
            volumeName = "external_primary",
            mediaStoreId = 42L,
            displayName = "memento_secret_filename_fixture.png",
            mimeType = "image/png",
            mediaType = MediaType.IMAGE,
            byteSize = 2048L,
            widthPx = 640,
            heightPx = 480,
            durationMs = null,
            relativePath = "Pictures/MementoTest/",
            dateAddedEpochMs = nowMs - 60_000L,
            dateModifiedEpochMs = nowMs - 10_000L,
            generationModified = 7L,
        )
        val cp = VolumeCheckpointInput(
            volumeName = "external_primary",
            lastGenerationModified = 7L,
            lastDateModifiedSeconds = (nowMs - 10_000L) / 1000L,
            permissionAccessLevel = PermissionAccessLevel.FULL_ACCESS,
            volumeAvailable = true,
            lastErrorCode = null,
        )

        val summary1 = repository.applyReconciliation(
            observations = listOf(obs),
            checkpoints = listOf(cp),
            activeIdentityTokens = setOf(obs.identityToken),
            defaultTimezone = "UTC",
            nowMs = nowMs,
        )
        assertEquals(1, summary1.insertedCount)
        assertEquals(0, summary1.updatedCount)
        assertEquals(0, summary1.markedMissingCount)

        // Verify observation outbox payload excludes private filename, URI, path, and mediaStoreId
        val outbox = db.syncOutboxDao().getPending(limit = 10)
        assertEquals(1, outbox.size)
        val entry = outbox.single()
        assertEquals("OBSERVATION", entry.eventKind)
        assertEquals(0, entry.baseVersion)
        assertFalse(entry.payloadJson.contains("memento_secret_filename_fixture"))
        assertFalse(entry.payloadJson.contains("content://"))
        assertFalse(entry.payloadJson.contains("Pictures/MementoTest"))
        val json = JSONObject(entry.payloadJson)
        assertEquals(itemId, json.getString("itemId"))
        val obsJson = json.getJSONObject("observation")
        assertEquals("IMAGE", obsJson.getString("mediaType"))
        assertEquals("2048", obsJson.getString("byteSize"))
        assertEquals("AVAILABLE", obsJson.getString("availability"))

        assertEquals(db.owner, entry.owner)
        assertEquals(db.owner, db.observedMediaDao().getById(itemId)?.owner)
        assertTrue(db.syncOutboxDao().hasUnresolved(itemId))
        assertFalse(db.syncOutboxDao().hasUnresolved(UUID.randomUUID().toString()))
        val repeat = repository.applyReconciliation(
            listOf(obs.copy(itemId = UUID.randomUUID().toString(), displayName = "renamed.png")),
            listOf(cp), setOf(obs.identityToken), "UTC", nowMs + 1,
        )
        assertEquals(0, repeat.insertedCount)
        assertEquals(itemId, db.observedMediaDao().getByIdentityToken(obs.identityToken)?.id)

        // Verify checkpoint persisted
        val checkpoints = repository.getVolumeCheckpoints()
        assertEquals(7L, checkpoints["external_primary"]?.first)

        for (incomplete in listOf(
            cp.copy(permissionAccessLevel = PermissionAccessLevel.SELECTED_MEDIA_ONLY),
            cp.copy(volumeAvailable = false),
            cp.copy(lastErrorCode = "QUERY_FAILED"),
            cp.copy(volumeName = "other_volume"),
        )) {
            val partial = repository.applyReconciliation(
                emptyList(), listOf(incomplete), emptySet(), "UTC", nowMs + 1000L,
            )
            assertEquals(0, partial.markedMissingCount)
        }

        // Second reconciliation with empty active set marks missing without deleting row
        val summary2 = repository.applyReconciliation(
            observations = emptyList(),
            checkpoints = listOf(cp.copy(lastGenerationModified = 8L)),
            activeIdentityTokens = emptySet(),
            defaultTimezone = "UTC",
            nowMs = nowMs + 5_000L,
        )
        assertEquals(1, summary2.markedMissingCount)
        val afterMissing = repository.observeMediaItems().first().single()
        assertEquals(ObservationAvailability.MISSING, afterMissing.availability)
        val missing = db.syncOutboxDao().getPending().last()
        assertEquals(1, missing.baseVersion)
        assertEquals("MISSING", JSONObject(missing.payloadJson).getJSONObject("observation").getString("availability"))
        repository.applyReconciliation(listOf(obs), listOf(cp), setOf(obs.identityToken), "UTC", nowMs + 6000)
        val restored = db.syncOutboxDao().getPending().last()
        assertEquals(2, restored.baseVersion)
        assertEquals(itemId, restored.itemId)
        assertEquals("AVAILABLE", JSONObject(restored.payloadJson).getJSONObject("observation").getString("availability"))
        assertEquals(LifecycleState.AWAITING_DECISION, afterMissing.lifecycleState)
    }

    @Test
    fun expirationAssignmentKeepForeverAndDueRefreshPersistTransactionally() = runBlocking {
        val itemId = UUID.randomUUID().toString().lowercase()
        val now = Instant.parse("2026-12-25T10:00:00Z")
        val obs = IncomingObservation(
            itemId = itemId,
            identityToken = "external_primary:99:1700000000",
            contentUri = "content://media/external_primary/images/media/99",
            volumeName = "external_primary",
            mediaStoreId = 99L,
            displayName = "fixture_receipt.png",
            mimeType = "image/png",
            mediaType = MediaType.IMAGE,
            byteSize = 4096L,
            widthPx = 800,
            heightPx = 600,
            durationMs = null,
            relativePath = "Pictures/MementoTest/",
            dateAddedEpochMs = now.toEpochMilli(),
            dateModifiedEpochMs = now.toEpochMilli(),
            generationModified = 1L,
        )
        repository.applyReconciliation(
            observations = listOf(obs),
            checkpoints = emptyList(),
            activeIdentityTokens = setOf(obs.identityToken),
            defaultTimezone = "UTC",
            nowMs = now.toEpochMilli(),
            enqueueOutbox = false,
        )

        // Assign 1-hour expiration
        val scheduled = repository.assignExpiration(
            itemId = itemId,
            preset = ExpirationPreset.ONE_HOUR,
            decisionTimezone = "UTC",
            now = now,
        ).getOrThrow()
        assertEquals(LifecycleState.ACTIVE, scheduled.lifecycleState)
        assertEquals(2, scheduled.lifecycleVersion)
        assertNotNull(scheduled.expiresAtEpochMs)
        assertEquals(SyncStatus.PENDING_SYNC, scheduled.syncStatus)

        repository.assignExpiration(itemId, ExpirationPreset.ONE_HOUR, decisionTimezone = "UTC", now = now.plusSeconds(5)).getOrThrow()
        val actions = db.syncOutboxDao().getPending(10).map { JSONObject(it.payloadJson).getString("action") }
        assertEquals(listOf("SCHEDULE", "SCHEDULE"), actions)

        // Refresh past due marks item EXPIRED (ready for review) — never deletes
        val dueCount = repository.refreshDueItems(nowMs = now.plusSeconds(7200).toEpochMilli())
        assertEquals(1, dueCount)
        val expired = db.observedMediaDao().getById(itemId)!!
        assertEquals(LifecycleState.EXPIRED.name, expired.lifecycleState)

        // Keep Forever returns EXPIRED item to protected KEPT_FOREVER
        val kept = repository.markKeepForever(itemId = itemId, now = now.plusSeconds(7201)).getOrThrow()
        assertEquals(LifecycleState.KEPT_FOREVER, kept.lifecycleState)
        assertTrue(kept.keepForever)
        assertNull(kept.expiresAtEpochMs)
        assertEquals(4, kept.lifecycleVersion)

        assertEquals(kept, repository.markKeepForever(itemId, now.plusSeconds(7202)).getOrThrow())
        val outbox = db.syncOutboxDao().getPending(limit = 10)
        assertEquals(3, outbox.size)
        assertEquals(listOf("LIFECYCLE", "LIFECYCLE", "LIFECYCLE"), outbox.map { it.eventKind })
    }

    @Test
    fun preferencesPersistAcrossReads() = runBlocking {
        val custom = AppPreferences(
            themeMode = ThemeMode.DARK,
            reducedMotionOverride = true,
            privacyBlurThumbnails = true,
            decisionTimezone = "Asia/Kolkata",
            introCompleted = true,
            backendBaseUrl = "http://10.0.2.2:3001/",
        )
        repository.savePreferences(custom)
        val loaded = repository.getPreferences()
        assertEquals(ThemeMode.DARK, loaded.themeMode)
        assertTrue(loaded.reducedMotionOverride)
        assertTrue(loaded.privacyBlurThumbnails)
        assertEquals("Asia/Kolkata", loaded.decisionTimezone)
        assertTrue(loaded.introCompleted)
        assertEquals("http://10.0.2.2:3001", loaded.backendBaseUrl)
    }
}
