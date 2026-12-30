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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextDecoration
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
import com.memento.domain.ExpirationResolver
import com.memento.domain.ExpirationStatus
import com.memento.domain.LibraryCollectionFilter
import com.memento.domain.LibrarySortMode
import com.memento.domain.MediaItem
import com.memento.domain.PermissionAccessLevel
import com.memento.media.ThumbnailLoader
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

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
    val zone = remember(state.preferences.decisionTimezone) {
        runCatching { ZoneId.of(state.preferences.decisionTimezone) }.getOrDefault(ZoneId.systemDefault())
    }
    val today = remember(state.now, zone) { state.now.atZone(zone).toLocalDate() }
    var selectedStripDate by remember(today) { mutableStateOf(today) }

    val stripDates = remember(today) {
        (-2L..4L).map { today.plusDays(it) }
    }
    val groupsByDate = remember(state.timelineGroups) {
        state.timelineGroups.associateBy { it.date }
    }
    val selectedDateGroup = groupsByDate[selectedStripDate]
    val selectedDateCount = selectedDateGroup?.items?.size ?: 0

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
                        text = PresentationFormatters.formatDayKicker(selectedStripDate, today),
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

            // Shared 7-day calendar strip (solid yellow circle = selected, thin underline = today, dot = scheduled, terracotta icon = review required)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    stripDates.forEach { date ->
                        val group = groupsByDate[date]
                        val dayItems = group?.items.orEmpty()
                        val hasOverdue = group?.isOverdue == true ||
                            dayItems.any { ExpirationResolver.computeExpirationStatus(it, state.now) == ExpirationStatus.ELIGIBLE_FOR_CLEANUP }
                        val hasSched = dayItems.any {
                            ExpirationResolver.computeExpirationStatus(it, state.now) != ExpirationStatus.ELIGIBLE_FOR_CLEANUP
                        }
                        val isSel = date == selectedStripDate
                        val isToday = date == today
                        val weekdayShort = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US).take(2)

                        Column(
                            modifier = Modifier
                                .width(48.dp)
                                .height(68.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { selectedStripDate = date }
                                .semantics {
                                    selected = isSel
                                    contentDescription = buildString {
                                        append(date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US))
                                        append(" ")
                                        append(date.month.getDisplayName(TextStyle.FULL, Locale.US))
                                        append(" ")
                                        append(date.dayOfMonth)
                                        if (isToday) append(", today")
                                        append(", ${dayItems.size} scheduled")
                                        if (hasOverdue) append(", review required")
                                    }
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = weekdayShort,
                                style = MementoType.navLabel,
                                color = colors.inkMetadata,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (isSel) colors.accent else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = date.dayOfMonth.toString(),
                                    style = if (dayItems.isNotEmpty() || isToday || isSel) {
                                        MementoType.rowTitle
                                    } else {
                                        MementoType.bodyBase
                                    },
                                    color = when {
                                        isSel -> colors.accentInk
                                        hasOverdue -> colors.reviewWarning
                                        isToday || dayItems.isNotEmpty() -> colors.ink
                                        else -> colors.inkQuiet
                                    },
                                    textDecoration = if (isToday && !isSel) TextDecoration.Underline else TextDecoration.None,
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Row(
                                modifier = Modifier.height(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (hasOverdue) {
                                    Icon(
                                        imageVector = MementoIcons.AlertCircle,
                                        contentDescription = null,
                                        tint = if (isSel) colors.reviewWarningOnAccent else colors.reviewWarning,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                                if (hasSched) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.5.dp)
                                            .clip(CircleShape)
                                            .background(if (isSel) colors.accentInk else colors.accentDot),
                                    )
                                }
                            }
                        }
                    }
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
                            text = "${state.counts.reviewQueue} review required · Cleanup disabled",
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
                                text = state.permissionSnapshot.statusTitle,
                                style = MementoType.moduleLabel,
                                color = colors.ink,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = state.permissionSnapshot.statusDescription,
                            style = MementoType.bodySecondary,
                            color = colors.inkSecondary,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MementoButton(
                                text = if (state.permissionSnapshot.accessLevel == PermissionAccessLevel.SELECTED_MEDIA_ONLY) {
                                    "Manage access"
                                } else {
                                    "Grant access"
                                },
                                onClick = onRequestPermissions,
                                variant = MementoButtonVariant.ACCENT,
                            )
                            MementoButton(
                                text = "Open photo picker",
                                onClick = onOpenPhotoPicker,
                                variant = MementoButtonVariant.SUBTLE,
                            )
                        }
                    }
                }
            }

            // Asymmetric soft-greige modules: 1 large hero module + 2 supporting modules
            item {
                Column(
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(colors.module)
                            .clickable(onClick = onNavigateToReview)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = MementoIcons.Timeline,
                                contentDescription = null,
                                tint = colors.ink,
                                modifier = Modifier.size(23.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(colors.controlSubtle),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = MementoIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = colors.ink,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column {
                                Text(
                                    text = PresentationFormatters.formatDayKicker(selectedStripDate, today),
                                    style = MementoType.moduleLabel,
                                    color = colors.ink,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (selectedDateCount > 0) "Scheduled on this date" else "Nothing due",
                                    style = MementoType.metadata,
                                    color = colors.inkMetadata,
                                )
                            }
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = selectedDateCount.toString(),
                                    style = MementoType.heroCount,
                                    color = colors.ink,
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (selectedDateCount == 1) "item" else "items",
                                    style = MementoType.metadata,
                                    color = colors.inkMetadata,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SmallSummaryModule(
                            icon = MementoIcons.Clock,
                            trailingIcon = MementoIcons.Plus,
                            title = "Expiring soon",
                            subtitle = if (state.counts.expiringSoon > 0) {
                                "${state.counts.expiringSoon} scheduled"
                            } else {
                                "Nothing due"
                            },
                            onClick = { onSelectCollection(LibraryCollectionFilter.EXPIRING_SOON) },
                            modifier = Modifier.weight(1f),
                        )
                        SmallSummaryModule(
                            icon = MementoIcons.Lock,
                            trailingIcon = MementoIcons.ChevronRight,
                            title = "Kept forever",
                            subtitle = "${state.counts.keptForever} protected",
                            onClick = { onSelectCollection(LibraryCollectionFilter.KEPT_FOREVER) },
                            modifier = Modifier.weight(1f),
                        )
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

            // Flat search well (moduleSoft, 14dp radius)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp)
                        .height(48.dp)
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
                                text = "Search photos, screenshots, videos",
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
                                .clickable { onSortChange(nextSort) }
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
                                .height(48.dp)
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

            // Empty / Populated 2-column soft-greige media grid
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
                            text = if (state.isLoading || state.isReconciling) "Checking local media" else "Nothing due",
                            style = MementoType.sectionTitle,
                            color = colors.ink,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = when {
                                state.searchQuery.isNotEmpty() -> "Try another word or clear search."
                                state.allItems.isEmpty() -> "Allow photo access or choose a folder to start."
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
                                    "Reconcile"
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
                val rows = state.filteredItems.chunked(2)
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
                        pair.forEachIndexed { colIndex, item ->
                            val tall = (rowIndex + colIndex) % 3 == 1
                            val isSelected = state.selectedItemIds.contains(item.id)
                            GalleryModuleCard(
                                item = item,
                                isSelected = isSelected,
                                aspectRatio = if (tall) 4f / 5f else 4f / 3f,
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
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // Calm bottom soft-greige Cleanup Review module (no loud inverted black slab)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.module)
                        .clickable(onClick = onNavigateToReview)
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = MementoIcons.Review,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.counts.reviewQueue > 0) {
                                "${state.counts.reviewQueue} ready for review"
                            } else {
                                "Nothing due"
                            },
                            style = MementoType.moduleLabel,
                            color = colors.ink,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Cleanup disabled. No files will change.",
                            style = MementoType.metadata,
                            color = colors.inkMetadata,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.controlSubtle),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = MementoIcons.ChevronRight,
                            contentDescription = "Open Cleanup Review",
                            tint = colors.ink,
                            modifier = Modifier.size(18.dp),
                        )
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
                        .clickable(onClick = onBulkKeepForever)
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                )
                Text(
                    text = "Clear",
                    style = MementoType.button,
                    color = colors.chromeDarkMuted,
                    modifier = Modifier
                        .clickable(onClick = onClearSelection)
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun SmallSummaryModule(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(colors.module)
            .clickable(onClick = onClick)
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.ink,
                modifier = Modifier.size(21.dp),
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.controlSubtle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Column {
            Text(
                text = title,
                style = MementoType.moduleLabel,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MementoType.metadata,
                color = colors.inkMetadata,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryModuleCard(
    item: MediaItem,
    isSelected: Boolean,
    aspectRatio: Float,
    privacyHidden: Boolean,
    now: java.time.Instant,
    thumbnailLoader: ThumbnailLoader,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    val status = PresentationFormatters.itemStatus(item, now)

    Column(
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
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
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(RoundedCornerShape(12.dp)),
        )
        Column(
            modifier = Modifier.padding(horizontal = 4.dp),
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
                text = PresentationFormatters.formatBytes(item.byteSize),
                style = MementoType.metadata,
                color = colors.inkMetadata,
            )
        }
    }
}
