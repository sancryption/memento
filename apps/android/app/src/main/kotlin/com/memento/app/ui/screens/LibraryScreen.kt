package com.memento.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.memento.app.ui.components.MementoButton
import com.memento.app.ui.components.MementoButtonVariant
import com.memento.app.ui.components.MementoIcons
import com.memento.app.ui.components.MementoTextAction
import com.memento.app.ui.components.PresentationFormatters
import com.memento.app.ui.components.QuietStatusText
import com.memento.app.ui.components.ThumbnailImage
import com.memento.app.ui.state.MementoUiState
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.MementoType
import com.memento.domain.LibraryCollectionFilter
import com.memento.domain.LibrarySortMode
import com.memento.domain.MediaItem
import com.memento.domain.PermissionAccessLevel
import com.memento.media.ThumbnailLoader
import java.time.ZoneId

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    state: MementoUiState,
    thumbnailLoader: ThumbnailLoader,
    onSelectCollection: (LibraryCollectionFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (LibrarySortMode) -> Unit,
    onOpenPreview: (MediaItem) -> Unit,
    onToggleSelect: (String) -> Unit,
    onClearSelection: () -> Unit,
    onBulkKeepForever: () -> Unit,
    onAssignExpiration: (MediaItem) -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenPhotoPicker: () -> Unit,
    onNavigateToReview: () -> Unit,
    onReconcileNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    val density = androidx.compose.ui.platform.LocalDensity.current
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val columns = if (with(density) { window.width.toDp() } >= 680.dp && density.fontScale <= 1.2f) 2 else 1
    val intakeQueue = if (state.captureReady) state.pendingCaptures else emptyList()

    Box(modifier = modifier.fillMaxSize().background(colors.canvas)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("library_screen"),
            contentPadding = PaddingValues(bottom = 124.dp),
        ) {
            // Date kicker + Library title
            item {
                Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp)) {
                    Text(
                        text = "On this device",
                        style = MementoType.metadata,
                        color = colors.inkMetadata,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Library",
                        style = MementoType.screenTitle,
                        color = colors.ink,
                    )
                }
            }

            // Quiet review-required strip when items need review
            if (state.counts.reviewQueue > 0) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.module)
                            .clickable(onClick = onNavigateToReview)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = MementoIcons.AlertCircle,
                            contentDescription = null,
                            tint = colors.reviewWarning,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "${state.counts.reviewQueue} review required",
                            style = MementoType.bodySecondary,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = MementoIcons.ChevronRight,
                            contentDescription = null,
                            tint = colors.inkMetadata,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            // Honest permission-required module (never requests MANAGE_EXTERNAL_STORAGE)
            if (state.permissionSnapshot.accessLevel != PermissionAccessLevel.FULL_ACCESS) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(colors.module)
                            .padding(16.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = MementoIcons.Lock,
                                contentDescription = null,
                                tint = colors.ink,
                                modifier = Modifier.size(17.dp),
                            )
                            Text(
                                text = if (state.allItems.isEmpty() && state.permissionSnapshot.accessLevel == PermissionAccessLevel.DENIED)
                                    "No items yet" else state.permissionSnapshot.statusTitle,
                                style = MementoType.moduleLabel,
                                color = colors.ink,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (state.allItems.isEmpty() && state.permissionSnapshot.accessLevel == PermissionAccessLevel.DENIED)
                                "Choose a photo or video and set a date to review it. Allow access to find new captures."
                            else state.permissionSnapshot.statusDescription,
                            style = MementoType.bodySecondary,
                            color = colors.inkSecondary,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            MementoButton(
                                modifier = Modifier.fillMaxWidth(),
                                text = if (state.permissionSnapshot.accessLevel == PermissionAccessLevel.SELECTED_MEDIA_ONLY) {
                                    "Manage access"
                                } else {
                                    "Grant access"
                                },
                                onClick = onRequestPermissions,
                                variant = MementoButtonVariant.ACCENT,
                            )
                            MementoButton(
                                text = "Choose photos and videos",
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onOpenPhotoPicker,
                                variant = MementoButtonVariant.SUBTLE,
                            )
                        }
                    }
                }
            }

            // Quiet newly-detected intake prompt (in-app, honest)
            if (intakeQueue.isNotEmpty()) {
                val singleCapture = intakeQueue.singleOrNull()
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 12.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.moduleSoft)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (intakeQueue.size == 1) "1 pending capture" else "${intakeQueue.size} pending captures",
                                style = MementoType.rowTitle,
                                color = colors.ink,
                            )
                            Text(
                                text = "Choose an expiration when ready.",
                                style = MementoType.metadata,
                                color = colors.inkMetadata,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        MementoTextAction(
                            text = if (singleCapture == null) "Review" else "Choose",
                            onClick = {
                                if (singleCapture == null) onNavigateToReview() else onAssignExpiration(singleCapture)
                            },
                        )
                    }
                }
            }

            if (state.allItems.isNotEmpty() || state.searchQuery.isNotEmpty()) {
                // Flat search well (moduleSoft, 14dp radius)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.moduleSoft)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = MementoIcons.Search,
                            contentDescription = null,
                            tint = colors.inkMetadata,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (state.searchQuery.isEmpty()) {
                                Text(
                                    text = "Search your library",
                                    style = MementoType.bodyBase,
                                    color = colors.inkMetadata,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchChange,
                                singleLine = true,
                                textStyle = MementoType.bodyBase.copy(color = colors.ink),
                                cursorBrush = SolidColor(colors.ink),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("library_search_input")
                                    .semantics { contentDescription = "Search media" },
                            )
                        }
                        if (state.searchQuery.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable { onSearchChange("") }
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = "Clear search"
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(MementoIcons.Close, null, tint = colors.inkMetadata, modifier = Modifier.size(16.dp))
                            }
                        } else {
                            val nextSort = LibrarySortMode.entries[(state.sortMode.ordinal + 1) % LibrarySortMode.entries.size]
                            Text(
                                text = state.sortMode.label,
                                style = MementoType.metadata,
                                color = colors.inkMetadata,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) { onSortChange(nextSort) }
                                    .padding(horizontal = 6.dp, vertical = 12.dp),
                            )
                        }
                    }
                }

                // Quiet horizontal text tabs with slim yellow active underline (zero pill soup)
                item {
                    val tabs = listOf(
                        LibraryCollectionFilter.ALL to "All",
                        LibraryCollectionFilter.REVIEW_QUEUE to "Review",
                        LibraryCollectionFilter.EXPIRING_SOON to "Expiring soon",
                        LibraryCollectionFilter.TEMPORARY to "Temporary",
                        LibraryCollectionFilter.KEPT_FOREVER to "Kept forever",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        tabs.forEach { (filter, label) ->
                            val active = state.selectedCollection == filter
                            Column(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("collection_row_${filter.name.lowercase()}")
                                    .clickable { onSelectCollection(filter) }
                                    .semantics {
                                        role = Role.Tab
                                        selected = active
                                        contentDescription = label
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = if (active) MementoType.rowTitle else MementoType.bodySecondary,
                                    color = if (active) colors.ink else colors.inkMetadata,
                                    maxLines = 1,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .width(28.dp)
                                        .height(2.5.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (active) colors.accent else Color.Transparent),
                                )
                            }
                        }
                    }
                }

            }

            // Empty / Populated 2-column soft-greige media grid
            if (state.filteredItems.isEmpty() && state.allItems.isEmpty() &&
                state.permissionSnapshot.accessLevel == PermissionAccessLevel.DENIED
            ) return@LazyColumn
            if (state.filteredItems.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(colors.module)
                            .padding(horizontal = 20.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = MementoIcons.Check,
                            contentDescription = null,
                            tint = colors.ink,
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (state.isLoading || state.isReconciling) "Checking local media" else if (state.allItems.isEmpty()) "No items yet" else "No matches",
                            style = MementoType.sectionTitle,
                            color = colors.ink,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = when {
                                state.searchQuery.isNotEmpty() -> "Try another word or clear search."
                                state.allItems.isEmpty() -> "Choose photos or a folder to start. Set a date and Memento will bring each item back for review."
                                else -> "No items match this view."
                            },
                            style = MementoType.bodySecondary,
                            color = colors.inkMetadata,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        if (state.searchQuery.isNotEmpty()) {
                            MementoButton(
                                text = "Clear search",
                                onClick = { onSearchChange("") },
                                variant = MementoButtonVariant.PRIMARY,
                            )
                        } else if (state.allItems.isEmpty()) {
                            MementoButton(
                                text = if (state.permissionSnapshot.accessLevel == PermissionAccessLevel.DENIED) {
                                    "Grant access"
                                } else {
                                    "Refresh"
                                },
                                onClick = {
                                    if (state.permissionSnapshot.accessLevel == PermissionAccessLevel.DENIED) {
                                        onRequestPermissions()
                                    } else {
                                        onReconcileNow()
                                    }
                                },
                                variant = MementoButtonVariant.ACCENT,
                            )
                        }
                    }
                }
            } else {
                val rows = state.filteredItems.chunked(columns)
                items(rows.size) { rowIndex ->
                    val pair = rows[rowIndex]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        pair.forEach { item ->
                            val isSelected = state.selectedItemIds.contains(item.id)
                            GalleryModuleCard(
                                item = item,
                                isSelected = isSelected,
                                privacyHidden = state.preferences.privacyBlurThumbnails,
                                now = state.now,
                                thumbnailLoader = thumbnailLoader,
                                onTap = {
                                    if (state.selectedItemIds.isNotEmpty()) {
                                        onToggleSelect(item.id)
                                    } else {
                                        onOpenPreview(item)
                                    }
                                },
                                onLongPress = { onToggleSelect(item.id) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size < columns) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

        }

        // Selection bar floating cleanly above the charcoal navigation dock
        if (state.selectedItemIds.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 96.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.chromeDark)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "${state.selectedItemIds.size} selected",
                    style = MementoType.metadataStrong,
                    color = colors.chromeDarkInk,
                )
                Text(
                    text = "Keep forever",
                    style = MementoType.button,
                    color = colors.accentOnDark,
                    modifier = Modifier
                        .heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onBulkKeepForever)
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                )
                Text(
                    text = "Clear",
                    style = MementoType.button,
                    color = colors.chromeDarkMuted,
                    modifier = Modifier
                        .heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClearSelection)
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryModuleCard(
    item: MediaItem,
    isSelected: Boolean,
    privacyHidden: Boolean,
    now: java.time.Instant,
    thumbnailLoader: ThumbnailLoader,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    val status = PresentationFormatters.itemStatus(item, now)

    Row(
        modifier = modifier
            .testTag("gallery_tile_${item.id}")
            .clip(RoundedCornerShape(18.dp))
            .background(colors.module)
            .then(
                if (isSelected) Modifier.border(2.dp, colors.ink, RoundedCornerShape(18.dp))
                else Modifier,
            )
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 11.dp)
            .semantics {
                selected = isSelected
                contentDescription = "${item.displayName}, ${status.label}"
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ThumbnailImage(
            uriString = item.previewUri,
            mediaType = item.mediaType,
            durationMs = item.durationMs,
            thumbnailLoader = thumbnailLoader,
            privacyHidden = privacyHidden,
            contentDescription = item.displayName,
            maxSizePx = 480,
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(12.dp)),
        )
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = item.displayName,
                style = MementoType.rowTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            QuietStatusText(status = status)
            Text(
                text = PresentationFormatters.captureDetails(item) + "\n" +
                    PresentationFormatters.availability(item) +
                    (item.expiresAtEpochMs?.let {
                        "\nExpires " + PresentationFormatters.formatLocalInstant(it, ZoneId.systemDefault().id)
                    } ?: ""),
                style = MementoType.metadata,
                color = colors.inkMetadata,
            )
        }
    }
}
