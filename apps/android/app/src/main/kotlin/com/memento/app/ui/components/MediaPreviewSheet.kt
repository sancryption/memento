package com.memento.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.memento.app.ui.theme.MementoMotion
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.MementoType
import com.memento.domain.ExpirationResolver
import com.memento.domain.MediaItem
import com.memento.domain.PreviewState
import com.memento.media.ThumbnailLoader
import java.time.Instant

/**
 * Approved v2.0.0 Media Preview:
 * - Upper dark media stage respecting mutually exclusive states
 *   (Loading, Available, PrivacyHidden, Unsupported, Missing, PermissionDenied, Failed)
 * - Rounded-top 26dp canvas sheet with drag handle, title, quiet status + size/type,
 *   one yellow primary action ("Choose an expiration") + quiet greige ("Keep forever"),
 *   flat hairline metadata rows, and "No files will change".
 */
@Composable
fun MediaPreviewSheet(
    state: PreviewState,
    now: Instant,
    thumbnailLoader: ThumbnailLoader,
    onClose: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSetExpiration: (MediaItem) -> Unit,
    onKeepForever: (MediaItem) -> Unit,
    onTogglePrivacy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state is PreviewState.None) return

    BackHandler(onBack = onClose)

    val colors = MementoTheme.colors
    val reducedMotion = MementoTheme.reducedMotion
    val slideOffset by animateFloatAsState(
        targetValue = 0f,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else MementoMotion.SHEET_ENTER_MS,
            easing = MementoMotion.Editorial,
        ),
        label = "preview_enter",
    )

    val currentItem: MediaItem? = when (state) {
        is PreviewState.Available -> state.item
        is PreviewState.PrivacyHidden -> state.item
        is PreviewState.Unsupported -> state.item
        is PreviewState.Missing -> state.item
        is PreviewState.PermissionDenied -> state.item
        is PreviewState.Failed -> state.item
        is PreviewState.Loading -> null
        PreviewState.None -> null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("media_preview_sheet")
            .background(colors.previewStageBg)
            .graphicsLayer { translationY = slideOffset },
    ) {
        // Upper dark stage
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.46f)
                .background(colors.previewStageBg),
        ) {
            when (state) {
                is PreviewState.Available -> {
                    ThumbnailImage(
                        uriString = state.item.previewUri,
                        mediaType = state.item.mediaType,
                        durationMs = state.item.durationMs,
                        thumbnailLoader = thumbnailLoader,
                        privacyHidden = false,
                        contentDescription = state.item.displayName,
                        maxSizePx = 1080,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                is PreviewState.Loading -> {
                    DarkStageMessage("Loading preview", "Reading local metadata…")
                }
                is PreviewState.PermissionDenied -> {
                    DarkStageMessage(
                        "Permission required",
                        "Allow access to preview this file.",
                        showLock = true,
                    )
                }
                is PreviewState.Missing -> {
                    DarkStageMessage(
                        "Missing on device",
                        "This file is no longer present locally. History is preserved.",
                    )
                }
                is PreviewState.Unsupported -> {
                    DarkStageMessage("Unsupported media", state.reason)
                }
                is PreviewState.Failed -> {
                    DarkStageMessage("Preview unavailable", state.message)
                }
                is PreviewState.PrivacyHidden -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = MementoIcons.EyeOff,
                            contentDescription = null,
                            tint = Color(0xFFF1F0EA),
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Hidden",
                            style = MementoType.sectionTitle,
                            color = Color(0xFFF1F0EA),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Hide thumbnails is turned on in Settings.",
                            style = MementoType.bodySecondary,
                            color = Color(0xFFBDBBB2),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        MementoTextAction(
                            text = "Show previews",
                            onClick = onTogglePrivacy,
                            color = Color(0xFFF1F0EA),
                        )
                    }
                }
                PreviewState.None -> Unit
            }

            // Floating dark overlay navigation bar (back + prev/next)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                RoundIconButton(
                    icon = MementoIcons.ChevronLeft,
                    contentDescription = "Close preview",
                    onClick = onClose,
                    backgroundColor = Color(0xC7191917),
                    iconTint = Color(0xFFF1F0EA),
                    modifier = Modifier.testTag("preview_close_button"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    RoundIconButton(
                        icon = MementoIcons.ChevronLeft,
                        contentDescription = "Previous media item",
                        onClick = onPrevious,
                        backgroundColor = Color(0xC7191917),
                        iconTint = Color(0xFFF1F0EA),
                    )
                    RoundIconButton(
                        icon = MementoIcons.ChevronRight,
                        contentDescription = "Next media item",
                        onClick = onNext,
                        backgroundColor = Color(0xC7191917),
                        iconTint = Color(0xFFF1F0EA),
                    )
                }
            }
        }

        // Rounded-top canvas inspector sheet
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.54f)
                .offset(y = (-24).dp)
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(colors.canvas)
                .clickable(enabled = false) {}
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(34.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.ruleStrong),
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (currentItem != null) {
                Text(
                    text = currentItem.displayName,
                    style = MementoType.sheetTitle,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    QuietStatusText(
                        status = PresentationFormatters.itemStatus(currentItem, now),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${PresentationFormatters.formatBytes(currentItem.byteSize)} · ${currentItem.mediaType.name.lowercase().replaceFirstChar { it.uppercase() }}",
                        style = MementoType.metadata,
                        color = colors.inkMetadata,
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                val modifiable = ExpirationResolver.canModifyExpiration(currentItem)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MementoButton(
                        text = "Choose an expiration",
                        onClick = { onSetExpiration(currentItem) },
                        variant = MementoButtonVariant.ACCENT,
                        enabled = modifiable,
                        modifier = Modifier.weight(1.25f),
                    )
                    MementoButton(
                        text = if (currentItem.keepForever) "Kept forever" else "Keep forever",
                        onClick = { onKeepForever(currentItem) },
                        variant = MementoButtonVariant.QUIET,
                        enabled = modifiable && !currentItem.keepForever,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))
                HairlineDivider()

                MetadataRow(
                    label = "Scheduled",
                    value = when {
                        currentItem.keepForever -> "Kept forever"
                        currentItem.expiresAtEpochMs != null ->
                            PresentationFormatters.formatLocalInstant(currentItem.expiresAtEpochMs!!, currentItem.decisionTimezone)
                        else -> "Not set"
                    },
                )
                if (currentItem.relativePath != null) {
                    MetadataRow("Folder", currentItem.relativePath!!)
                }
                if (currentItem.widthPx != null && currentItem.heightPx != null) {
                    MetadataRow("Dimensions", "${currentItem.widthPx} × ${currentItem.heightPx}")
                }
                MetadataRow(
                    label = "Sync",
                    value = "${PresentationFormatters.syncStatusLabel(currentItem.syncStatus)} · v${currentItem.lifecycleVersion}",
                )
                if (currentItem.expiresAtEpochMs != null && !currentItem.keepForever) {
                    MetadataRow(
                        label = "UTC",
                        value = PresentationFormatters.formatUtcInstant(currentItem.expiresAtEpochMs!!),
                        technical = true,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    MementoTextAction(
                        text = "Close",
                        onClick = onClose,
                    )
                    Text(
                        text = "No files will change",
                        style = MementoType.metadata,
                        color = colors.inkMetadata,
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun DarkStageMessage(
    title: String,
    detail: String,
    showLock: Boolean = false,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (showLock) {
            Icon(
                imageVector = MementoIcons.Lock,
                contentDescription = null,
                tint = Color(0xFFF1F0EA),
                modifier = Modifier.size(28.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
        Text(
            text = title,
            style = MementoType.sectionTitle,
            color = Color(0xFFF1F0EA),
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = detail,
            style = MementoType.bodySecondary,
            color = Color(0xFFBDBBB2),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MetadataRow(
    label: String,
    value: String,
    technical: Boolean = false,
) {
    val colors = MementoTheme.colors
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = label,
                style = MementoType.bodySecondary,
                color = colors.inkMetadata,
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = value,
                style = if (technical) MementoType.technicalMono else MementoType.rowTitle,
                color = colors.ink,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        HairlineDivider()
    }
}
