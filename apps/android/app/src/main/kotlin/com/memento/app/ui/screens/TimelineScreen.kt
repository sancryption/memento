package com.memento.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.memento.app.ui.components.HairlineDivider
import com.memento.app.ui.components.MementoIcons
import com.memento.app.ui.components.PresentationFormatters
import com.memento.app.ui.components.QuietStatusText
import com.memento.app.ui.components.RoundIconButton
import com.memento.app.ui.components.ThumbnailImage
import com.memento.app.ui.state.MementoUiState
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.MementoType
import com.memento.domain.ExpirationResolver
import com.memento.domain.ExpirationStatus
import com.memento.domain.MediaItem
import com.memento.media.ThumbnailLoader
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Strict Timeline vertical order per DESIGN.md v2.0.0 §6:
 * 1. Soft-greige rounded calendar module (26dp)
 * 2. 2x2 legend (Selected, Today, Scheduled, Review required)
 * 3. Clear date heading & count
 * 4. Compact horizontal soft-greige media rows (56x56 left thumb, title, status · size, chevron, hairline divider)
 */
@Composable
fun TimelineScreen(
    state: MementoUiState,
    thumbnailLoader: ThumbnailLoader,
    onChangeMonth: (Long) -> Unit,
    onSelectDate: (LocalDate?) -> Unit,
    onOpenPreview: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    val monthFormatter = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US) }

    val zone = ZoneId.systemDefault()
    val today = remember(state.now, zone) { state.now.atZone(zone).toLocalDate() }
    val groupsByDate = remember(state.timelineGroups) { state.timelineGroups.associateBy { it.date } }

    val activeDayItems = remember(state.timelineGroups, state.calendarMonth, state.selectedCalendarDate) {
        val selected = state.selectedCalendarDate
        if (selected != null) {
            groupsByDate[selected]?.items.orEmpty()
        } else {
            state.timelineGroups.filter { java.time.YearMonth.from(it.date) == state.calendarMonth }
                .flatMap { it.items }
        }
    }
    val activeHeading = state.selectedCalendarDate?.let {
        PresentationFormatters.formatTimelineDateHeading(it, today)
    } ?: state.calendarMonth.format(monthFormatter)
    val reviewCountOnList = remember(activeDayItems, state.now) {
        activeDayItems.count {
            ExpirationResolver.computeExpirationStatus(it, state.now) == ExpirationStatus.ELIGIBLE_FOR_CLEANUP
        }
    }
    val countLabel = when {
        activeDayItems.isEmpty() -> "Nothing scheduled"
        reviewCountOnList == activeDayItems.size -> "$reviewCountOnList review required"
        reviewCountOnList > 0 -> "${activeDayItems.size - reviewCountOnList} scheduled · $reviewCountOnList review required"
        else -> "${activeDayItems.size} scheduled"
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("timeline_screen")
            .background(colors.canvas),
        contentPadding = PaddingValues(bottom = 124.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp)) {
                Text(
                    text = "${state.pendingCaptures.size} pending · ${state.counts.keptForever} kept forever",
                    style = MementoType.metadata,
                    color = colors.inkMetadata,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Timeline",
                    style = MementoType.screenTitle,
                    color = colors.ink,
                )
            }
        }

        // 1 & 2. Soft-greige rounded calendar module + 2x2 legend
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.module)
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 14.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 0.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = state.calendarMonth.format(monthFormatter),
                        style = MementoType.calendarMonth,
                        modifier = Modifier.weight(1f),
                        color = colors.ink,
                    )
                    Row {
                        RoundIconButton(
                            icon = MementoIcons.ChevronLeft,
                            contentDescription = "Previous month",
                            onClick = { onChangeMonth(-1) },
                            backgroundColor = colors.controlSubtle,
                        )
                        RoundIconButton(
                            icon = MementoIcons.ChevronRight,
                            contentDescription = "Next month",
                            onClick = { onChangeMonth(1) },
                            backgroundColor = colors.controlSubtle,
                        )
                    }
                }

                // Keep weekday labels and touch targets aligned on narrow displays.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val daySize = 48.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val gridWidth = maxOf(maxWidth, daySize * 7)
                    val scroll = rememberScrollState()
                    val showScrollHint = gridWidth > maxWidth
                    Column {
                        if (showScrollHint) {
                            Text(
                                if (scroll.value == 0) "Swipe left for more days" else "Swipe to see more days",
                                style = MementoType.metadata, color = colors.inkMetadata,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        Row(Modifier.horizontalScroll(scroll)) {
                            Column(Modifier.width(gridWidth)) {
                                // Weekday headers
                                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                                    listOf("M", "T", "W", "T", "F", "S", "S").forEach { d ->
                                        Text(
                                            text = d,
                                            style = MementoType.metadataSmall,
                                            color = colors.inkMetadata,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }

                                val firstDay = state.calendarMonth.atDay(1)
                                val leadingBlanks = (firstDay.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
                                val daysInMonth = state.calendarMonth.lengthOfMonth()
                                val cells = List<LocalDate?>(leadingBlanks) { null } +
                                    (1..daysInMonth).map { state.calendarMonth.atDay(it) }
                                val padded = if (cells.size % 7 == 0) cells else cells + List(7 - (cells.size % 7)) { null }

                                padded.chunked(7).forEach { week ->
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        week.forEach { date ->
                                            if (date == null) {
                                                Spacer(modifier = Modifier.weight(1f).height(48.dp))
                                            } else {
                                                val group = groupsByDate[date]
                                                val dayItems = group?.items.orEmpty()
                                                val hasOverdue = group?.isOverdue == true ||
                                                    dayItems.any { ExpirationResolver.computeExpirationStatus(it, state.now) == ExpirationStatus.ELIGIBLE_FOR_CLEANUP }
                                                val hasSched = dayItems.any {
                                                    ExpirationResolver.computeExpirationStatus(it, state.now) != ExpirationStatus.ELIGIBLE_FOR_CLEANUP
                                                }
                                                val isSel = state.selectedCalendarDate == date
                                                val isToday = date == today

                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(daySize + 2.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable { onSelectDate(date) }
                                                        .semantics {
                                                            selected = isSel
                                                            contentDescription = buildString {
                                                                append("${date.dayOfMonth} ")
                                                                append(state.calendarMonth.month.name.lowercase().replaceFirstChar { it.uppercase() })
                                                                if (isToday) append(", today")
                                                                append(", ${dayItems.size} scheduled")
                                                                if (hasOverdue) append(", review required")
                                                            }
                                                        },
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center,
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(daySize - 16.dp)
                                                            .clip(CircleShape)
                                                            .background(if (isSel) colors.accent else Color.Transparent),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Text(
                                                            text = date.dayOfMonth.toString(),
                                                            style = if (dayItems.isNotEmpty() || isToday || isSel) {
                                                                MementoType.rowTitle
                                                            } else {
                                                                MementoType.bodySecondary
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
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HairlineDivider()
                Spacer(modifier = Modifier.height(10.dp))

                // 2. 2x2 Legend
                Column(
                    modifier = Modifier.padding(horizontal = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        LegendItem(modifier = Modifier.weight(1f), label = "Selected") {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent),
                            )
                        }
                        LegendItem(modifier = Modifier.weight(1f), label = "Today") {
                            Box(
                                modifier = Modifier
                                    .width(12.dp)
                                    .height(1.5.dp)
                                    .background(colors.ink),
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        LegendItem(modifier = Modifier.weight(1f), label = "Scheduled") {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(colors.accentDot),
                            )
                        }
                        LegendItem(modifier = Modifier.weight(1f), label = "Review required") {
                            Icon(
                                imageVector = MementoIcons.AlertCircle,
                                contentDescription = null,
                                tint = colors.reviewWarning,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
            }
        }

        item {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp)) {
                Text(
                    text = activeHeading,
                    style = MementoType.sectionTitle,
                    color = colors.ink,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = countLabel,
                        style = MementoType.metadata,
                        color = colors.inkMetadata,
                    )
                    if (state.selectedCalendarDate != null) {
                        Text(
                            text = "Show month",
                            style = MementoType.metadataStrong,
                            color = colors.ink,
                            textDecoration = TextDecoration.Underline,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable { onSelectDate(null) }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        // 4. Compact horizontal soft-greige media rows
        if (activeDayItems.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.module)
                        .padding(horizontal = 18.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (state.isLoading) "Loading timeline…" else "Nothing scheduled",
                        style = MementoType.sectionTitle,
                        color = colors.ink,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (state.isLoading) "Checking local dates." else "Set an expiration in Library to see it here.",
                        style = MementoType.metadata,
                        color = colors.inkMetadata,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.module),
                ) {
                    activeDayItems.forEachIndexed { idx, item ->
                        val status = PresentationFormatters.itemStatus(item, state.now)
                        val sizeText = PresentationFormatters.formatBytes(item.byteSize)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenPreview(item) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .semantics {
                                    contentDescription = "${item.displayName}, ${status.label}, $sizeText"
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(13.dp),
                        ) {
                            ThumbnailImage(
                                uriString = item.previewUri,
                                mediaType = item.mediaType,
                                durationMs = item.durationMs,
                                thumbnailLoader = thumbnailLoader,
                                privacyHidden = state.preferences.privacyBlurThumbnails,
                                contentDescription = item.displayName,
                                maxSizePx = 180,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = MementoType.rowTitle,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                item.expiresAtEpochMs?.let { instant ->
                                    Text(
                                        text = PresentationFormatters.formatLocalInstant(instant, zone.id),
                                        style = MementoType.metadata,
                                        color = colors.inkMetadata,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    QuietStatusText(status = status)
                                    Text(
                                        text = "· $sizeText",
                                        style = MementoType.metadata,
                                        color = colors.inkMetadata,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Icon(
                                imageVector = MementoIcons.ChevronRight,
                                contentDescription = null,
                                tint = colors.inkMetadata,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (idx < activeDayItems.lastIndex) {
                            HairlineDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendItem(
    label: String,
    modifier: Modifier = Modifier,
    marker: @Composable () -> Unit,
) {
    val colors = MementoTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier.width(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            marker()
        }
        Text(
            text = label,
            style = MementoType.metadataSmall,
            color = colors.inkMetadata,
        )
    }
}
