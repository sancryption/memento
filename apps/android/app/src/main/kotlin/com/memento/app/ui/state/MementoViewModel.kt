package com.memento.app.ui.state

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.memento.core.SecureCredentialStore
import com.memento.data.AppPreferences
import com.memento.data.IncomingObservation
import com.memento.data.MediaRepository
import com.memento.data.MementoBackendClient
import com.memento.data.SyncCoordinator
import com.memento.data.ThemeMode
import com.memento.data.VolumeCheckpointInput
import com.memento.data.db.DeviceStateEntity
import com.memento.data.db.MementoDatabase
import com.memento.data.db.ObservationCheckpointEntity
import com.memento.data.db.SyncOutboxEntity
import com.memento.domain.AndroidDeviceCapabilities
import com.memento.domain.ExpirationPreset
import com.memento.domain.LibraryCollectionFilter
import com.memento.domain.LibraryCounts
import com.memento.domain.LibraryProjector
import com.memento.domain.LibrarySortMode
import com.memento.domain.MediaItem
import com.memento.domain.PermissionAccessLevel
import com.memento.domain.PreviewState
import com.memento.domain.TimelineDayGroup
import com.memento.media.MediaPermissionInspector
import com.memento.media.MediaPermissionSnapshot
import com.memento.media.MediaStoreObserver
import com.memento.media.ThumbnailLoader
import com.memento.workers.ReconciliationScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

data class MementoUiState(
    val cleanupResults: List<com.memento.data.db.CleanupEntry> = emptyList(),
    val isLoading: Boolean = true,
    val showOpeningOverlay: Boolean = true,
    val openingReplayKey: Int = 0,
    val preferences: AppPreferences = AppPreferences(),
    val permissionSnapshot: MediaPermissionSnapshot = MediaPermissionInspector.classify(
        sdkInt = Build.VERSION.SDK_INT,
        imagesGranted = false,
        videosGranted = false,
        userSelectedGranted = false,
    ),
    val allItems: List<MediaItem> = emptyList(),
    val filteredItems: List<MediaItem> = emptyList(),
    val counts: LibraryCounts = LibraryCounts(0, 0, 0, 0, 0),
    val timelineGroups: List<TimelineDayGroup> = emptyList(),
    val selectedCollection: LibraryCollectionFilter = LibraryCollectionFilter.ALL,
    val searchQuery: String = "",
    val sortMode: LibrarySortMode = LibrarySortMode.NEWEST_FIRST,
    val selectedItemIds: Set<String> = emptySet(),
    val previewState: PreviewState = PreviewState.None,
    val savingExpiration: Boolean = false,
    val expirationError: String? = null,
    val expirationTargetItem: MediaItem? = null,
    val calendarMonth: YearMonth = YearMonth.now(),
    val selectedCalendarDate: LocalDate? = null,
    val deviceState: DeviceStateEntity? = null,
    val checkpoints: List<ObservationCheckpointEntity> = emptyList(),
    val pendingOutboxCount: Int = 0,
    val conflictCount: Int = 0,
    val conflictReview: com.memento.data.ConflictReview? = null,
    val failedOutboxCount: Int = 0,
    val outboxIssues: List<SyncOutboxEntity> = emptyList(),
    val isSignedIn: Boolean = false,
    val signedInUserId: String? = null,
    val deviceRegistered: Boolean = false,
    val promptId: String? = null,
    val captureReady: Boolean = false,
    val pendingCaptures: List<MediaItem> = emptyList(),
    val isReconciling: Boolean = false,
    val isSyncing: Boolean = false,
    val isAuthenticating: Boolean = false,
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val capabilities: List<String> = AndroidDeviceCapabilities.PHASE_7_CAPABILITIES,
    val now: Instant = Instant.now(),
)

class MementoViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {
    private val db = MementoDatabase.getInstance(application)
    val switchLibrary = MutableStateFlow(false)
    val repository = MediaRepository(db)
    val credentials = SecureCredentialStore(application)
    val backendClient = MementoBackendClient(credentials)
    internal val cleanup = CleanupReviewCoordinator(application, db, repository, credentials, backendClient)
    val syncCoordinator = SyncCoordinator(db, credentials, backendClient)
    private val selected = com.memento.media.SelectedMediaSource(application, checkNotNull(db.storageName))

    fun retainSelected(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val failures = selected.retain(uris)
            reconcileMedia(forceFull = true)
            if (failures > 0) _uiState.update { it.copy(errorMessage = "Some selections could not be retained.") }
        }
    }

    val mediaObserver = MediaStoreObserver(application)
    val thumbnailLoader = ThumbnailLoader(application)

    private val _uiState = MutableStateFlow(
        MementoUiState(
            // Pending rows can arrive before the persisted privacy preference.
            preferences = AppPreferences(privacyBlurThumbnails = true),
            showOpeningOverlay = savedStateHandle.get<Boolean>(KEY_INTRO_DISMISSED) != true,
            selectedCollection = runCatching {
                LibraryCollectionFilter.valueOf(savedStateHandle.get<String>(KEY_COLLECTION) ?: "ALL")
            }.getOrDefault(LibraryCollectionFilter.ALL),
            calendarMonth = savedStateHandle.get<String>(KEY_MONTH)?.let { YearMonth.parse(it) } ?: YearMonth.now(),
            selectedCalendarDate = savedStateHandle.get<String>(KEY_DATE)?.let { LocalDate.parse(it) },
            searchQuery = savedStateHandle.get<String>(KEY_SEARCH).orEmpty(),
        ),
    )
    val uiState: StateFlow<MementoUiState> = _uiState.asStateFlow()

    private val selectedPreviewId = MutableStateFlow<String?>(savedStateHandle.get(KEY_PREVIEW_ID))
    private val activeFilterState = MutableStateFlow(
        Triple(
            _uiState.value.selectedCollection,
            _uiState.value.searchQuery,
            _uiState.value.sortMode,
        ),
    )

    init {
        viewModelScope.launch {
            db.cleanupJournal().observe().collect { rows ->
                _uiState.update { it.copy(cleanupResults = rows.distinctBy { row -> row.itemId }) }
            }
        }
        viewModelScope.launch {
            val savedTokens = credentials.loadAuthTokens()
            if (savedTokens != null && !credentials.isDeviceRegistered()) {
                credentials.clearAuthTokens()
                switchLibrary.value = true
                return@launch
            }
            val identity = credentials.getOrCreateDeviceIdentity()
            repository.ensureDeviceState(identity.deviceId, identity.keyId, identity.fingerprint)
            if (savedTokens != null && repository.getPreferences().backendBaseUrl != savedTokens.origin) {
                repository.savePreferences(repository.getPreferences().copy(backendBaseUrl = savedTokens.origin))
            }
            val prefs = repository.getPreferences()
            val perm = MediaPermissionInspector.inspect(application)

            _uiState.update {
                it.copy(
                    preferences = prefs,
                    statusBanner = if (MementoDatabase.hasQuarantinedLibrary(application))
                        "Legacy library quarantined. Its account could not be verified." else null,
                    permissionSnapshot = perm,
                    isSignedIn = savedTokens != null,
                    signedInUserId = savedTokens?.userId,
                    deviceRegistered = credentials.isDeviceRegistered(),
                    showOpeningOverlay = if (savedStateHandle.get<Boolean>(KEY_INTRO_DISMISSED) == true) {
                        false
                    } else {
                        !prefs.introCompleted
                    },
                )
            }

            // Activity resume already requests the initial full scan.
            ReconciliationScheduler.schedulePeriodic(application)
        }

        // Refresh eligibility without requiring another media or filter change.
        val projectionClock = MutableStateFlow(Instant.now())
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(60_000L)
                projectionClock.value = Instant.now()
                repository.refreshDueItems()
            }
        }
        // A notification tap must not wait for sorting the entire Library and Timeline.
        viewModelScope.launch {
            repository.observeCaptures().collect { queue ->
                _uiState.update { it.copy(pendingCaptures = queue) }
            }
        }
        // Reactive Room + filter/preview projection pipeline
        viewModelScope.launch {
            combine(
                repository.observeMediaItems(),
                repository.observePreferences(),
                activeFilterState,
                combine(selectedPreviewId, uiState.map { it.permissionSnapshot }.distinctUntilChanged()) { id, access ->
                    id to access.accessLevel
                },
                projectionClock,
            ) { items, prefs, filters, preview, now ->
                val (previewId, accessLevel) = preview
                val (collection, query, sortMode) = filters
                val zone = runCatching { ZoneId.of(prefs.decisionTimezone) }.getOrDefault(ZoneId.systemDefault())
                val counts = LibraryProjector.computeCounts(items, now)
                val filtered = LibraryProjector.filterAndSort(items, collection, query, sortMode, now)
                val timeline = LibraryProjector.groupByExpirationDate(items, zone, now)
                val previewItem = previewId?.let { id -> items.firstOrNull { it.id == id } }
                val previewState = LibraryProjector.resolvePreviewState(
                    selectedItem = previewItem,
                    permissionAccess = accessLevel,
                    privacyHidden = prefs.privacyBlurThumbnails,
                    isLoading = false,
                )
                TupleProjection(items, prefs, collection, query, sortMode, counts, filtered, timeline, previewState, now)
            }.collect { p ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        allItems = p.items,
                        preferences = p.prefs,
                        selectedCollection = p.collection,
                        searchQuery = p.query,
                        sortMode = p.sortMode,
                        counts = p.counts,
                        filteredItems = p.filtered,
                        timelineGroups = p.timeline,
                        previewState = p.previewState,
                        now = p.now,
                    )
                }
            }
        }

        viewModelScope.launch {
            combine(
                repository.observeDeviceState(),
                repository.observePendingOutboxCount(),
                repository.observeConflictCount(),
                repository.observeFailedOutboxCount(),
                repository.observeOutboxIssues(),
            ) { dev, pending, conflicts, failed, issues ->
                DeviceTelemetry(dev, pending, conflicts, failed, issues)
            }.collect { t ->
                _uiState.update {
                    it.copy(
                        deviceState = t.device,
                        pendingOutboxCount = t.pending,
                        conflictCount = t.conflicts,
                        failedOutboxCount = t.failed,
                        outboxIssues = t.issues,
                    )
                }
            }
        }

        viewModelScope.launch {
            repository.observeCheckpoints().collect { cps ->
                _uiState.update { it.copy(checkpoints = cps) }
            }
        }
    }

    fun dismissOpeningSequence() {
        savedStateHandle[KEY_INTRO_DISMISSED] = true
        _uiState.update { it.copy(showOpeningOverlay = false) }
        viewModelScope.launch {
            val prefs = repository.getPreferences()
            if (!prefs.introCompleted) {
                repository.savePreferences(prefs.copy(introCompleted = true))
            }
        }
    }

    fun replayOpeningSequence() {
        savedStateHandle[KEY_INTRO_DISMISSED] = false
        _uiState.update {
            it.copy(
                showOpeningOverlay = true,
                openingReplayKey = it.openingReplayKey + 1,
            )
        }
    }

    fun dismissPrompt() {
        _uiState.update { it.copy(promptId = null) }
    }

    fun onCaptureQueueReady(id: String?) {
        val snapshot = MediaPermissionInspector.inspect(getApplication())
        if (snapshot.hasImages && snapshot.hasVideos) {
            _uiState.update { state ->
                state.copy(
                    permissionSnapshot = snapshot,
                    captureReady = true,
                    promptId = state.promptId ?: id?.takeIf {
                        state.expirationTargetItem == null && !state.savingExpiration
                    },
                )
            }
        }
    }

    fun refreshPermissionsAndReconcile(forceFull: Boolean = true) {
        val snapshot = MediaPermissionInspector.inspect(getApplication())
        _uiState.update { it.copy(permissionSnapshot = snapshot, captureReady = false,
                expirationTargetItem = it.expirationTargetItem?.takeUnless { item -> item.isNewlyDetected }) }
        reconcileMedia(forceFull = forceFull)
    }

    private var rescanRequested = false

    fun reconcileMedia(forceFull: Boolean = false) {
        com.memento.app.traceCapture("scan.request")
        thumbnailLoader.clear()
        if (_uiState.value.isReconciling) {
            rescanRequested = true
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isReconciling = true, errorMessage = null) }
            try {
                val checkpoints = repository.scanCheckpoints()
                val batch = mediaObserver.discover(
                    volumeCheckpoints = checkpoints.mapValues { it.value.lastGenerationModified to it.value.lastDateModifiedSeconds },
                    versions = checkpoints.mapValues { it.value.providerVersion },
                    forceFullReconciliation = forceFull,
                )
                val prefs = repository.getPreferences()
                val grants = selected.scan()
                val incoming = (batch.results + grants).flatMap { vol ->
                    vol.records.map { r ->
                        IncomingObservation(
                            itemId = r.itemId,
                            identityToken = r.identityToken,
                            contentUri = r.contentUri,
                            volumeName = r.volumeName,
                            mediaStoreId = r.mediaStoreId,
                            displayName = r.displayName,
                            mimeType = r.mimeType,
                            mediaType = r.mediaType,
                            byteSize = r.byteSize,
                            widthPx = r.widthPx,
                            heightPx = r.heightPx,
                            durationMs = r.durationMs,
                            relativePath = r.relativePath,
                            dateAddedEpochMs = r.dateAddedEpochMs,
                            dateModifiedEpochMs = r.dateModifiedEpochMs,
                            generationAdded = r.generationAdded,
                            generationModified = r.generationModified,
                        )
                    }
                }
                val cpInputs = batch.results.map { vol ->
                    VolumeCheckpointInput(
                        volumeName = vol.volumeName,
                        lastGenerationModified = vol.highestGenerationModified,
                        lastDateModifiedSeconds = vol.highestDateModifiedSeconds,
                        permissionAccessLevel = batch.permissionSnapshot.accessLevel,
                        volumeAvailable = vol.available,
                        providerVersion = vol.providerVersion,
                        lastErrorCode = vol.errorCode,
                    )
                }
                val summary = repository.applyReconciliation(
                    expectedCheckpoints = checkpoints,
                    observations = incoming,
                    checkpoints = cpInputs,
                    activeIdentityTokens = batch.activeIdentityTokens,
                    defaultTimezone = prefs.decisionTimezone,
                )
                com.memento.app.traceCapture(if (summary.insertedCount > 0) "scan.inserted" else "scan.no_insert")
                if (batch.activeIdentityTokens != null && batch.results.isNotEmpty()) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        (getApplication<Application>() as? com.memento.workers.CaptureListener)?.onReconciled(
                            checkNotNull(db.storageName),
                            repository.pendingCaptures(), summary.freshCaptureIds,
                        )
                    }
                }
                if (summary.insertedCount + summary.updatedCount + summary.markedMissingCount > 0) schedulePendingSync()
                for (grant in grants) {
                    repository.checkGrant(grant.volumeName, grant.records.map { it.identityToken }.toSet(), grant.errorCode)
                }
                repository.refreshDueItems()
                _uiState.update {
                    it.copy(
                        permissionSnapshot = batch.permissionSnapshot,
                        captureReady = batch.activeIdentityTokens != null && batch.results.isNotEmpty(),
                        isReconciling = false,
                        isLoading = false,
                        statusBanner = if (!batch.permissionSnapshot.hasImages || !batch.permissionSnapshot.hasVideos) {
                            batch.permissionSnapshot.statusTitle
                        } else if (batch.results.isEmpty() || (batch.results + grants).any { !it.available }) {
                            "Some locations could not be checked. Review access and retry."
                        } else if (summary.insertedCount > 0 || summary.updatedCount > 0 || summary.markedMissingCount > 0) {
                            "Reconciled: +${summary.insertedCount} new, ${summary.updatedCount} updated, ${summary.markedMissingCount} missing."
                        } else {
                            "Media index up to date."
                        },
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: com.memento.data.ScanSuperseded) {
                _uiState.update { it.copy(isReconciling = false) }
                rescanRequested = true
            } catch (ex: Exception) {
                com.memento.app.traceCapture("scan.failed")
                _uiState.update {
                    it.copy(
                        isReconciling = false,
                        isLoading = false,
                        captureReady = false,
                        errorMessage = "Could not inspect media. Review access and retry.",
                    )
                }
            }
            if (rescanRequested) {
                rescanRequested = false
                reconcileMedia(forceFull = true)
            }
        }
    }

    fun selectCollection(collection: LibraryCollectionFilter) {
        savedStateHandle[KEY_COLLECTION] = collection.name
        val cur = activeFilterState.value
        activeFilterState.value = Triple(collection, cur.second, cur.third)
    }

    fun updateSearchQuery(query: String) {
        savedStateHandle[KEY_SEARCH] = query
        val cur = activeFilterState.value
        activeFilterState.value = Triple(cur.first, query, cur.third)
    }

    fun updateSortMode(sortMode: LibrarySortMode) {
        val cur = activeFilterState.value
        activeFilterState.value = Triple(cur.first, cur.second, sortMode)
    }

    fun toggleSelection(itemId: String) {
        _uiState.update {
            val next = if (it.selectedItemIds.contains(itemId)) it.selectedItemIds - itemId else it.selectedItemIds + itemId
            it.copy(selectedItemIds = next)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedItemIds = emptySet()) }
    }

    fun openPreview(item: MediaItem) {
        savedStateHandle[KEY_PREVIEW_ID] = item.id
        selectedPreviewId.value = item.id
    }

    fun closePreview() {
        savedStateHandle[KEY_PREVIEW_ID] = null
        selectedPreviewId.value = null
    }

    fun navigatePreview(delta: Int) {
        val currentId = selectedPreviewId.value ?: return
        val list = _uiState.value.filteredItems.ifEmpty { _uiState.value.allItems }
        val idx = list.indexOfFirst { it.id == currentId }
        if (idx < 0) return
        val nextIdx = (idx + delta).coerceIn(0, list.lastIndex)
        val nextId = list[nextIdx].id
        savedStateHandle[KEY_PREVIEW_ID] = nextId
        selectedPreviewId.value = nextId
    }

    fun openExpirationSheet(item: MediaItem) {
        _uiState.update { it.copy(expirationTargetItem = item, expirationError = null, errorMessage = null) }
    }

    fun closeExpirationSheet() {
        _uiState.update { it.copy(expirationTargetItem = null, expirationError = null) }
    }

    fun saveSheetDecision(
        target: MediaItem,
        preset: ExpirationPreset?,
        timezone: String,
        custom: LocalDateTime?,
        onCommitted: () -> Unit,
    ) {
        // Main-thread admission also covers two clicks before Compose recomposes.
        if (_uiState.value.savingExpiration) return
        _uiState.update { it.copy(savingExpiration = true, expirationTargetItem = target, expirationError = null) }
        viewModelScope.launch {
            val result = try {
                if (preset == null) repository.markKeepForever(target.id, expectedVersion = target.lifecycleVersion)
                else repository.assignExpiration(target.id, preset, timezone,
                    expectedVersion = target.lifecycleVersion, localDateTime = custom)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Result.failure(IllegalStateException("Could not save. Try again."))
            }
            val current = _uiState.value.expirationTargetItem
            val sameSheet = current?.id == target.id && current.lifecycleVersion == target.lifecycleVersion
            if (result.isSuccess && sameSheet) {
                onCommitted()
                closePreview()
            }
            _uiState.update { state ->
                when {
                    !sameSheet -> state.copy(savingExpiration = false)
                    result.isFailure -> state.copy(savingExpiration = false,
                        expirationError = result.exceptionOrNull()?.message ?: "Could not save. Try again.")
                    else -> state.copy(savingExpiration = false, expirationTargetItem = null,
                        pendingCaptures = state.pendingCaptures.filterNot { it.id == target.id },
                        statusBanner = if (preset == null) "Marked Keep Forever." else "Expiration saved.")
                }
            }
            if (result.isSuccess) runCatching { schedulePendingSync() }
        }
    }

    fun markKeepForever(itemId: String) {
        viewModelScope.launch {
            repository.markKeepForever(itemId).onSuccess {
                _uiState.update { it.copy(statusBanner = "Marked Keep Forever.") }
                schedulePendingSync()
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Could not update item.") }
            }
        }
    }

    fun bulkKeepForever() {
        val ids = _uiState.value.selectedItemIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val saved = ids.count { repository.markKeepForever(it).isSuccess }
            if (saved > 0) schedulePendingSync()
            _uiState.update {
                it.copy(
                    selectedItemIds = emptySet(),
                    statusBanner = "Marked $saved of ${ids.size} item(s) Keep Forever.",
                )
            }
        }
    }

    fun acknowledgeNewItems() {
        viewModelScope.launch { repository.clearNewlyDetectedFlags() }
    }

    fun changeCalendarMonth(deltaMonths: Long) {
        val month = _uiState.value.calendarMonth.plusMonths(deltaMonths)
        savedStateHandle[KEY_MONTH] = month.toString()
        savedStateHandle[KEY_DATE] = null
        _uiState.update { it.copy(calendarMonth = month, selectedCalendarDate = null) }
    }

    fun selectCalendarDate(date: LocalDate?) {
        val selected = date?.takeUnless { it == _uiState.value.selectedCalendarDate }
        savedStateHandle[KEY_DATE] = selected?.toString()
        _uiState.update { it.copy(selectedCalendarDate = selected) }
    }

    fun toggleTheme() {
        viewModelScope.launch {
            val prefs = repository.getPreferences()
            val next = when (prefs.themeMode) {
                ThemeMode.DARK -> ThemeMode.LIGHT
                ThemeMode.LIGHT -> ThemeMode.DARK
                ThemeMode.SYSTEM -> ThemeMode.DARK
            }
            repository.savePreferences(prefs.copy(themeMode = next))
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            val prefs = repository.getPreferences()
            repository.savePreferences(prefs.copy(themeMode = mode))
        }
    }

    fun setReducedMotionOverride(enabled: Boolean) {
        viewModelScope.launch {
            val prefs = repository.getPreferences()
            repository.savePreferences(prefs.copy(reducedMotionOverride = enabled))
        }
    }

    fun setPrivacyBlur(enabled: Boolean) {
        viewModelScope.launch {
            val prefs = repository.getPreferences()
            repository.savePreferences(prefs.copy(privacyBlurThumbnails = enabled))
        }
    }

    fun setDecisionTimezone(zoneId: String) {
        viewModelScope.launch {
            val prefs = repository.getPreferences()
            repository.savePreferences(prefs.copy(decisionTimezone = zoneId))
        }
    }

    fun setBackendBaseUrl(url: String) {
        if (_uiState.value.isSignedIn || _uiState.value.isAuthenticating) return
        viewModelScope.launch {
            val prefs = repository.getPreferences()
            val normalized = runCatching { com.memento.data.validatedBackendOrigin(url, com.memento.app.BuildConfig.DEBUG) }.getOrNull()
            if (normalized == null) {
                _uiState.update { it.copy(errorMessage = "Enter a valid HTTPS server origin.") }
                return@launch
            }
            repository.savePreferences(prefs.copy(backendBaseUrl = normalized))
        }
    }

    fun signInAndRegisterDevice(email: String, password: String, deviceName: String) {
        if (_uiState.value.isSignedIn || _uiState.value.isAuthenticating) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthenticating = true, errorMessage = null) }
            val baseUrl = _uiState.value.preferences.backendBaseUrl
            val loginRes = backendClient.login(baseUrl, email, password)
            if (loginRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isAuthenticating = false,
                        errorMessage = "Sign-in failed. Check the account and server.",
                    )
                }
                return@launch
            }
            val registration = backendClient.registerDevice(baseUrl, deviceName)
            if (registration.isFailure) {
                credentials.clearAuthTokens()
                _uiState.update {
                    it.copy(isAuthenticating = false, errorMessage = "Device registration failed. Sign in again.")
                }
                return@launch
            }
            switchLibrary.value = true
        }
    }

    fun signOut() {
        viewModelScope.launch {
            backendClient.logout(_uiState.value.preferences.backendBaseUrl)
            switchLibrary.value = true
        }
    }

    private fun schedulePendingSync() {
        if (credentials.isDeviceRegistered()) {
            ReconciliationScheduler.triggerImmediateSync(getApplication())
        }
    }

    fun dismissConflict() {
        _uiState.update { it.copy(conflictReview = null) }
    }

    fun reviewConflict(itemId: String) {
        if (_uiState.value.isSyncing) return
        val previous = _uiState.value.conflictReview?.takeIf { it.local.id == itemId }
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true, errorMessage = null) }
            try {
                if (previous == null) {
                    val review = syncCoordinator.inspectConflict(itemId)
                    _uiState.update { it.copy(conflictReview = review) }
                } else {
                    syncCoordinator.confirmConflict(previous)
                    dismissConflict()
                    schedulePendingSync()
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(conflictReview = null,
                    errorMessage = "Could not verify this decision. Sync and review again.") }
            } finally {
                _uiState.update { it.copy(isSyncing = false) }
            }
        }
    }

    fun triggerSyncNow() {
        if (_uiState.value.isSyncing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true, errorMessage = null) }
            val summary = syncCoordinator.runSync(_uiState.value.preferences.backendBaseUrl)
            _uiState.update {
                it.copy(
                    isSyncing = false,
                    statusBanner = summary.message,
                )
            }
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBanner = null, errorMessage = null) }
    }

    private data class TupleProjection(
        val items: List<MediaItem>,
        val prefs: AppPreferences,
        val collection: LibraryCollectionFilter,
        val query: String,
        val sortMode: LibrarySortMode,
        val counts: LibraryCounts,
        val filtered: List<MediaItem>,
        val timeline: List<TimelineDayGroup>,
        val previewState: PreviewState,
        val now: Instant,
    )

    private data class DeviceTelemetry(
        val device: DeviceStateEntity?,
        val pending: Int,
        val conflicts: Int,
        val failed: Int,
        val issues: List<SyncOutboxEntity>,
    )

    companion object {
        private const val KEY_INTRO_DISMISSED = "intro_dismissed"
        private const val KEY_COLLECTION = "selected_collection"
        private const val KEY_MONTH = "calendar_month"
        private const val KEY_DATE = "calendar_date"
        private const val KEY_SEARCH = "search_query"
        private const val KEY_PREVIEW_ID = "preview_item_id"
    }
}
