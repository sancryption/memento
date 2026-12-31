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
import androidx.compose.foundation.layout.heightIn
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
import com.memento.media.MediaPermissionInspector

/**
 * Memento Phase 7 native Android application entry point.
 * - API 33+ granular permissions & API 34+ selected-media access supported cleanly.
 * - Zero MANAGE_EXTERNAL_STORAGE, zero cleanup execution, zero personal media uploads.
 */
class MainActivity : ComponentActivity() {
    private val viewModel: MementoViewModel by viewModels()
    private val refreshCaptures: (String?) -> Unit = { viewModel.onCaptureQueueReady(it) }

    private var suggestion by mutableStateOf<Pair<String?, String?>>(null to null)
    private fun reviewIntent(intent: Intent) {
        suggestion = intent.getStringExtra("capture") to intent.getStringExtra("suggestion")
        reviewRequested = intent.action == CaptureNotifications.REVIEW
    }

    private var reviewRequested by mutableStateOf(false)
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* The local queue works with or without notifications. */ }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        reviewIntent(intent)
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

        if (savedInstanceState == null) reviewIntent(intent)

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
            var setup by rememberSaveable { mutableStateOf(false) }
            var launching by rememberSaveable { mutableStateOf(intent.action == Intent.ACTION_MAIN) }
            val opening = state.showOpeningOverlay || launching
            val systemDark = isSystemInDarkTheme()
            val isDark = when (state.preferences.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            // The app theme can differ from Android's system theme.
            androidx.compose.runtime.SideEffect {
                val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !isDark
                // The opening wave uses the opposite surface from the rest of the screen.
                bars.isAppearanceLightNavigationBars = if (opening) isDark else !isDark
            }
            MementoTheme(
                themeMode = state.preferences.themeMode,
                reducedMotionOverride = state.preferences.reducedMotionOverride,
            ) {
                if (!state.openingReady) {
                    androidx.activity.compose.BackHandler { }
                    Box(Modifier.fillMaxSize().background(MementoTheme.colors.canvas))
                    return@MementoTheme
                }
                if (opening) {
                    OpeningSequenceOverlay(autoEnter = !state.showOpeningOverlay, onOpenLibrary = {
                        launching = false
                        setup = state.showOpeningOverlay || !captureAccessComplete()
                        if (state.showOpeningOverlay) viewModel.completeOnboarding()
                    })
                    return@MementoTheme
                }
                if (setup) {
                    CapturePermissionSetup(
                        requestMedia = { mediaPermissionLauncher.launch(MediaPermissionInspector.requiredPermissions()) },
                        requestNotifications = { notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) },
                        onDone = { setup = false },
                    )
                    return@MementoTheme
                }
                MementoAppShell(
                    viewModel = viewModel,
                    reviewRequested = reviewRequested,
                    suggestion = suggestion,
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
        (application as MementoApplication).attach(refreshCaptures)
    }

    override fun onResume() {
        super.onResume()
        syncFloatingAccess()
        viewModel.refreshPermissionsAndReconcile(forceFull = true)
    }

    override fun onStop() {
        (application as MementoApplication).detach(refreshCaptures)
        super.onStop()
    }
}

@Composable
private fun MementoAppShell(
    viewModel: MementoViewModel,
    reviewRequested: Boolean,
    suggestion: Pair<String?, String?>,
    onReviewed: () -> Unit,
    isDark: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenPhotoPicker: () -> Unit,
    onOpenFolder: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = MementoTheme.colors
    var activeDestination by rememberSaveable { mutableStateOf(AppDestination.LIBRARY) }

    androidx.activity.compose.BackHandler(
        enabled = activeDestination != AppDestination.LIBRARY || state.selectedItemIds.isNotEmpty() ||
            state.previewState != com.memento.domain.PreviewState.None,
    ) {
        when {
            state.previewState != com.memento.domain.PreviewState.None -> viewModel.closePreview()
            state.selectedItemIds.isNotEmpty() -> viewModel.clearSelection()
            else -> activeDestination = AppDestination.LIBRARY
        }
    }
    val screens = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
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
                screens.SaveableStateProvider(activeDestination.name) {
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
                            onReconcileNow = { viewModel.refreshPermissionsAndReconcile() },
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
                            onChoose = viewModel::openExpirationSheet,
                        )
                        AppDestination.DEVICES -> DevicesScreen(
                            state = state,
                            onRequestPermissions = onRequestPermissions,
                            onOpenPhotoPicker = onOpenPhotoPicker,
                            onOpenFolder = onOpenFolder,
                            onReconcileNow = { viewModel.refreshPermissionsAndReconcile() },
                        )
                        AppDestination.SETTINGS -> SettingsScreen(
                            state = state,
                            onSetTheme = viewModel::setThemeMode,
                            onSetReducedMotion = viewModel::setReducedMotionOverride,
                            onSetPrivacyBlur = viewModel::setPrivacyBlur,
                            onSetTimezone = viewModel::setDecisionTimezone,
                        )
                    }
                }
            }
        }

        // Floating charcoal navigation dock overlaid cleanly over scrollable canvas
        FloatingBottomNavDock(
            active = activeDestination,
            reviewBadgeCount = state.counts.reviewQueue + if (state.captureReady) state.pendingCaptures.size else 0,
            onSelect = { activeDestination = it },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // Quiet status / error toast positioned cleanly above the floating dock
        val bannerText = state.errorMessage ?: state.statusBanner
        if (bannerText != null) {
            val isError = state.errorMessage != null
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 94.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isError) colors.danger else colors.chromeDark)
                    .heightIn(min = 48.dp)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { viewModel.clearBanner() }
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
        // Resolve only the requested capture. A backlog is never an automatic target.
        var suggestedId by rememberSaveable { mutableStateOf<String?>(null) }
        var suggestedChoice by rememberSaveable { mutableStateOf<String?>(null) }
        androidx.compose.runtime.LaunchedEffect(reviewRequested) {
            if (reviewRequested) {
                traceCapture("review.intent")
                suggestedId = suggestion.first
                suggestedChoice = suggestion.second
                activeDestination = AppDestination.REVIEW
                viewModel.clearSelection()
                viewModel.closePreview()
                viewModel.closeExpirationSheet()
                viewModel.dismissPrompt()
                onReviewed()
            }
        }
        val queue = if (state.captureReady) state.pendingCaptures else emptyList()
        fun finishPrompt() {
            suggestedId = null
            suggestedChoice = null
            viewModel.dismissPrompt()
        }
        val automatic = !reviewRequested &&
            state.previewState == com.memento.domain.PreviewState.None && state.selectedItemIds.isEmpty()
        val trigger = suggestedId ?: state.promptId
        val target = state.expirationTargetItem ?: queue.singleOrNull { it.id == trigger && automatic }
        if (target != null) {
            androidx.compose.runtime.LaunchedEffect(target.id) { traceCapture("review.sheet") }
            ExpirationSheet(
                item = target,
                suggestion = suggestedChoice.takeIf { target.isNewlyDetected && target.id == suggestedId },
                thumbnailLoader = viewModel.thumbnailLoader,
                privacyHidden = state.preferences.privacyBlurThumbnails,
                pendingCount = if (target.isNewlyDetected) queue.size else 0,
                defaultTimezone = state.preferences.decisionTimezone,
                now = state.now,
                saving = state.savingExpiration,
                saveError = state.expirationError,
                onConfirmPreset = { preset, tz, ldt ->
                    viewModel.saveSheetDecision(target, preset, tz, ldt, ::finishPrompt)
                },
                onKeepForever = {
                    viewModel.saveSheetDecision(target, null, state.preferences.decisionTimezone, null, ::finishPrompt)
                },
                onDismiss = {
                    finishPrompt()
                    viewModel.closeExpirationSheet()
                },
            )
        }
    }
}
