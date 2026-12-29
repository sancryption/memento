package com.memento.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import android.content.Intent
import com.memento.app.ui.brand.OpeningSequenceOverlay
import com.memento.app.ui.components.AppDestination
import com.memento.app.ui.components.ExpirationSheet
import com.memento.app.ui.components.FloatingBottomNavDock
import com.memento.app.ui.components.MediaPreviewSheet
import com.memento.app.ui.components.TopAppBarEditorial
import com.memento.app.ui.screens.CleanupReviewScreen
import com.memento.app.ui.screens.DevicesScreen
import com.memento.app.ui.screens.LibraryScreen
import com.memento.app.ui.screens.SettingsScreen
import com.memento.app.ui.screens.TimelineScreen
import com.memento.app.ui.state.MementoViewModel
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.MementoType
import com.memento.data.ThemeMode
import com.memento.media.MediaContentChangeMonitor
import com.memento.media.MediaPermissionInspector

/**
 * Memento Phase 7 native Android application entry point.
 * - API 33+ granular permissions & API 34+ selected-media access supported cleanly.
 * - Zero MANAGE_EXTERNAL_STORAGE, zero cleanup execution, zero personal media uploads.
 */
class MainActivity : ComponentActivity() {
    private val viewModel: MementoViewModel by viewModels()
    private var changeMonitor: MediaContentChangeMonitor? = null

    private var reviewRequested by mutableStateOf(false)
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* The local queue works with or without notifications. */ }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == CaptureNotifications.REVIEW) reviewRequested = true
    }

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.refreshPermissionsAndReconcile(forceFull = true)
    }

    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50),
    ) {
        viewModel.retainSelected(it)
    }

    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        viewModel.retainSelected(listOfNotNull(it))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) reviewRequested = intent.action == CaptureNotifications.REVIEW
        changeMonitor = MediaContentChangeMonitor(
            context = this,
            scope = lifecycleScope,
            onMediaChanged = { viewModel.reconcileMedia(forceFull = true) },
        )

        setContent {
            val switching by viewModel.switchLibrary.collectAsStateWithLifecycle()
            if (switching) {
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    startActivity(android.content.Intent(this@MainActivity, MainActivity::class.java))
                    finish()
                }
                return@setContent
            }
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(state.captureReady, state.showOpeningOverlay) {
                if (state.captureReady && !state.showOpeningOverlay) {
                    val prefs = getSharedPreferences("capture_alerts", MODE_PRIVATE)
                    if (!prefs.getBoolean("asked", false) &&
                        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        prefs.edit().putBoolean("asked", true).apply()
                        notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            val systemDark = isSystemInDarkTheme()
            val isDark = when (state.preferences.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            MementoTheme(
                themeMode = state.preferences.themeMode,
                reducedMotionOverride = state.preferences.reducedMotionOverride,
            ) {
                MementoAppShell(
                    viewModel = viewModel,
                    reviewRequested = reviewRequested,
                    onReviewed = { reviewRequested = false },
                    isDark = isDark,
                    onRequestPermissions = {
                        mediaPermissionLauncher.launch(MediaPermissionInspector.requiredPermissions())
                    },
                    onOpenFolder = { folderPicker.launch(null) },
                    onOpenPhotoPicker = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                        )
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as MementoApplication).setVisible(true)
        changeMonitor?.start()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionsAndReconcile(forceFull = true)
    }

    override fun onStop() {
        changeMonitor?.stop()
        (application as MementoApplication).setVisible(false)
        super.onStop()
    }
}

@Composable
private fun MementoAppShell(
    viewModel: MementoViewModel,
    reviewRequested: Boolean,
    onReviewed: () -> Unit,
    isDark: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenPhotoPicker: () -> Unit,
    onOpenFolder: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = MementoTheme.colors
    var activeDestination by rememberSaveable { mutableStateOf(AppDestination.LIBRARY) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBarEditorial(
                isDark = isDark,
                onToggleTheme = { viewModel.toggleTheme() },
                onOpenPermissions = { activeDestination = AppDestination.DEVICES },
            )

            Box(modifier = Modifier.weight(1f)) {
                when (activeDestination) {
                    AppDestination.LIBRARY -> LibraryScreen(
                        state = state,
                        thumbnailLoader = viewModel.thumbnailLoader,
                        onSelectCollection = viewModel::selectCollection,
                        onSearchChange = viewModel::updateSearchQuery,
                        onSortChange = viewModel::updateSortMode,
                        onOpenPreview = viewModel::openPreview,
                        onToggleSelect = viewModel::toggleSelection,
                        onClearSelection = viewModel::clearSelection,
                        onBulkKeepForever = viewModel::bulkKeepForever,
                        onAssignExpiration = viewModel::openExpirationSheet,
                        onRequestPermissions = onRequestPermissions,
                        onOpenPhotoPicker = onOpenPhotoPicker,
                        onNavigateToReview = { activeDestination = AppDestination.REVIEW },
                        onReconcileNow = { viewModel.reconcileMedia(forceFull = true) },
                    )
                    AppDestination.TIMELINE -> TimelineScreen(
                        state = state,
                        thumbnailLoader = viewModel.thumbnailLoader,
                        onChangeMonth = viewModel::changeCalendarMonth,
                        onSelectDate = viewModel::selectCalendarDate,
                        onOpenPreview = viewModel::openPreview,
                    )
                    AppDestination.REVIEW -> CleanupReviewScreen(
                        state = state,
                        thumbnailLoader = viewModel.thumbnailLoader,
                        onOpenPreview = viewModel::openPreview,
                        onKeepForever = { viewModel.markKeepForever(it.id) },
                    )
                    AppDestination.DEVICES -> DevicesScreen(
                        state = state,
                        onRequestPermissions = onRequestPermissions,
                        onOpenPhotoPicker = onOpenPhotoPicker,
                        onOpenFolder = onOpenFolder,
                        onReconcileNow = { viewModel.reconcileMedia(forceFull = true) },
                        onSyncNow = viewModel::triggerSyncNow,
                        onReviewConflict = viewModel::reviewConflict,
                        onDismissConflict = viewModel::dismissConflict,
                        onSaveBackendUrl = viewModel::setBackendBaseUrl,
                        onSignInAndRegister = viewModel::signInAndRegisterDevice,
                        onSignOut = viewModel::signOut,
                    )
                    AppDestination.SETTINGS -> SettingsScreen(
                        state = state,
                        onSetTheme = viewModel::setThemeMode,
                        onSetReducedMotion = viewModel::setReducedMotionOverride,
                        onSetPrivacyBlur = viewModel::setPrivacyBlur,
                        onSetTimezone = viewModel::setDecisionTimezone,
                        onReplayIntro = viewModel::replayOpeningSequence,
                    )
                }
            }
        }

        // Floating charcoal navigation dock overlaid cleanly over scrollable canvas
        FloatingBottomNavDock(
            active = activeDestination,
            reviewBadgeCount = state.counts.reviewQueue,
            onSelect = { activeDestination = it },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // Quiet status / error toast positioned cleanly above the floating dock
        val bannerText = state.errorMessage ?: state.statusBanner
        if (bannerText != null && !state.showOpeningOverlay) {
            val isError = state.errorMessage != null
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 94.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isError) colors.danger else colors.chromeDark)
                    .clickable { viewModel.clearBanner() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = bannerText,
                    style = MementoType.metadataStrong,
                    color = if (isError) colors.inkInverse else colors.chromeDarkInk,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Dismiss",
                    style = MementoType.metadata,
                    color = if (isError) colors.inkInverse else colors.chromeDarkMuted,
                )
            }
        }

        // Mutually exclusive full-screen Media Preview overlay
        MediaPreviewSheet(
            state = state.previewState,
            now = state.now,
            thumbnailLoader = viewModel.thumbnailLoader,
            onClose = viewModel::closePreview,
            onPrevious = { viewModel.navigatePreview(-1) },
            onNext = { viewModel.navigatePreview(1) },
            onSetExpiration = { viewModel.openExpirationSheet(it) },
            onKeepForever = { viewModel.markKeepForever(it.id) },
            onTogglePrivacy = { viewModel.setPrivacyBlur(!state.preferences.privacyBlurThumbnails) },
        )

        // Expiration assignment bottom sheet
        // One queue, one sheet. Back pauses automatic presentation for this session.
        var paused by rememberSaveable { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(reviewRequested) {
            if (reviewRequested) {
                activeDestination = AppDestination.LIBRARY
                viewModel.clearSelection()
                viewModel.closePreview()
                viewModel.closeExpirationSheet()
                paused = false
                onReviewed()
            }
        }
        val queue = androidx.compose.runtime.remember(state.allItems, state.captureReady) {
            if (state.captureReady) com.memento.domain.LibraryProjector.intakeQueue(state.allItems)
            else emptyList()
        }
        val automatic = !paused && activeDestination == AppDestination.LIBRARY &&
            !state.showOpeningOverlay && state.previewState == com.memento.domain.PreviewState.None &&
            state.selectedItemIds.isEmpty()
        val target = state.expirationTargetItem ?: queue.firstOrNull()?.takeIf { automatic }
        if (target != null) {
            ExpirationSheet(
                item = target,
                pendingCount = if (target.isNewlyDetected) queue.size else 0,
                defaultTimezone = java.time.ZoneId.systemDefault().id,
                now = state.now,
                onConfirmPreset = { preset, tz, ldt ->
                    viewModel.assignExpiration(
                        itemId = target.id,
                        expectedVersion = target.lifecycleVersion,
                        preset = preset,
                        decisionTimezone = tz,
                        localDateTime = ldt,
                    )
                },
                onKeepForever = { viewModel.markKeepForever(target.id, target.lifecycleVersion) },
                onDismiss = {
                    if (target.isNewlyDetected) paused = true
                    viewModel.closeExpirationSheet()
                },
            )
        }

        // Approved opening sequence overlay
        if (state.showOpeningOverlay) {
            OpeningSequenceOverlay(
                replayKey = state.openingReplayKey,
                onCompleted = viewModel::dismissOpeningSequence,
            )
        }
    }
}
