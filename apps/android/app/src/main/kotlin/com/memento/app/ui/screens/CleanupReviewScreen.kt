package com.memento.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.memento.app.ui.components.HairlineDivider
import com.memento.app.ui.components.MementoButton
import com.memento.app.ui.components.MementoButtonVariant
import com.memento.app.ui.components.MementoIcons
import com.memento.app.ui.components.MementoTextAction
import com.memento.app.ui.components.PresentationFormatters
import com.memento.app.ui.components.QuietStatusText
import com.memento.app.ui.components.StatusPresentation
import com.memento.app.ui.components.StatusVisualKind
import com.memento.app.ui.components.ThumbnailImage
import com.memento.app.ui.state.MementoUiState
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.MementoType
import com.memento.domain.ExpirationResolver
import com.memento.domain.ExpirationStatus
import com.memento.domain.MediaItem
import com.memento.domain.SyncStatus
import com.memento.media.ThumbnailLoader
import com.memento.data.db.*

/**
 * Approved v2.0.0 Read-only Cleanup Review screen:
 * - One calm soft-greige module with small lock icon, "Cleanup disabled",
 *   "Review only. No files will change.", and flat non-interactive gray disabled button.
 * - Flat hairline item rows offering "Inspect" and "Keep forever".
 * - Preserves `review_trash_disabled_button` testTag and fail-closed state.
 */
@Composable
fun CleanupReviewScreen(
    state: MementoUiState,
    thumbnailLoader: ThumbnailLoader,
    onOpenPreview: (MediaItem) -> Unit,
    onKeepForever: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    onChoose: (MediaItem) -> Unit = onOpenPreview,
) {
    val colors = MementoTheme.colors
    val eligibleItems = remember(state.allItems, state.now) {
        state.allItems.filter {
            ExpirationResolver.computeExpirationStatus(it, state.now) == ExpirationStatus.ELIGIBLE_FOR_CLEANUP
        }
    }

    val pending = if (state.captureReady) state.pendingCaptures else emptyList()
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("cleanup_review_screen")
            .background(colors.canvas),
        contentPadding = PaddingValues(bottom = 124.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp)) {
                Text(
                    text = "${pending.size} pending · ${eligibleItems.size} expired",
                    style = MementoType.metadata,
                    color = colors.inkMetadata,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Cleanup Review",
                    style = MementoType.screenTitle,
                    color = colors.ink,
                )
            }
        }

        if (pending.isNotEmpty()) {
            item {
                Text("Choose an expiration", style = MementoType.sectionTitle, color = colors.ink,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            items(pending, key = { "pending-" + it.id }) { capture ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Text(capture.displayName, style = MementoType.rowTitle, color = colors.ink)
                    Text(PresentationFormatters.formatBytes(capture.byteSize),
                        style = MementoType.metadata, color = colors.inkMetadata)
                    MementoTextAction("Set expiration", { onChoose(capture) },
                        modifier = Modifier.semantics { contentDescription = "Set expiration for ${capture.displayName}" })
                    HairlineDivider()
                }
            }
        }
        items(state.cleanupResults, key = { "review-" + it.reviewId }) { row ->
            val name = state.allItems.firstOrNull { it.id == row.itemId && it.identityToken == row.identityToken }
                ?.displayName ?: "Item unavailable"
            val result = when {
                row.outcome == ReceiptOutcome.UNCERTAIN -> "Result uncertain. Do not repeat."
                row.boundary == Boundary.HANDOFF && row.callback == CallbackEvidence.NONE -> "Awaiting Android approval"
                row.boundary == Boundary.HANDOFF -> "Checking the result"
                row.boundary == Boundary.CONFIRMING && row.confirmation == Confirmation.WAITING -> "Awaiting server confirmation"
                row.boundary == Boundary.CONFIRMING -> "Confirmation uncertain. Reconnect to check."
                row.outcome == ReceiptOutcome.CANCELLED -> "Cancelled"
                row.outcome == ReceiptOutcome.DENIED -> "Permission required"
                row.delivery == Delivery.BLOCKED -> "Receipt needs review"
                else -> "Review required"
            }
            Text("$name · $result", style = MementoType.bodyBase, color = colors.ink,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }

        // Calm soft-greige read-only module
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.module)
                    .padding(20.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = MementoIcons.Lock,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Cleanup disabled",
                        style = MementoType.sectionTitle,
                        color = colors.ink,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Review only. No files will change.",
                    style = MementoType.bodyBase,
                    color = colors.inkSecondary,
                )
                Text(
                    text = "Trash and restore are unavailable. Android cannot verify the same item throughout approval. Offline review is available.",
                    style = MementoType.bodyBase,
                    color = colors.inkSecondary,
                )
                Spacer(modifier = Modifier.height(16.dp))
                MementoButton(
                    text = "Move to trash · Disabled",
                    onClick = {},
                    variant = MementoButtonVariant.DISABLED,
                    enabled = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("review_trash_disabled_button")
                        .semantics { stateDescription = "Cleanup disabled" },
                )
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Waiting for review",
                    style = MementoType.sectionTitle,
                    color = colors.ink,
                )
                Text(
                    text = eligibleItems.size.toString(),
                    style = MementoType.metadata,
                    color = colors.inkMetadata,
                )
            }
        }

        if (eligibleItems.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.module)
                        .padding(horizontal = 18.dp, vertical = 26.dp),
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
                        text = if (state.isLoading) "Checking local items…" else "Nothing due",
                        style = MementoType.sectionTitle,
                        color = colors.ink,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (state.isLoading) "Loading review queue." else "No expired items need review.",
                        style = MementoType.metadata,
                        color = colors.inkMetadata,
                    )
                }
            }
        } else {
            item {
                HairlineDivider(modifier = Modifier.padding(horizontal = 20.dp))
            }
            items(eligibleItems, key = { it.id }) { item ->
                val isConflict = item.syncStatus == SyncStatus.CONFLICT
                val status = StatusPresentation(
                    label = if (isConflict) "Conflict needs review" else "Review required",
                    kind = StatusVisualKind.REVIEW_WARNING_ICON,
                )
                val sizeText = PresentationFormatters.formatBytes(item.byteSize)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenPreview(item) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                    .size(width = 64.dp, height = 50.dp)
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
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    QuietStatusText(status = status)
                                    Text(
                                        text = "· $sizeText",
                                        style = MementoType.metadata,
                                        color = colors.inkMetadata,
                                    )
                                }
                            }
                            Icon(
                                imageVector = MementoIcons.ChevronRight,
                                contentDescription = null,
                                tint = colors.inkMetadata,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 76.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            MementoTextAction(
                                text = "Inspect",
                                onClick = { onOpenPreview(item) },
                            )
                            MementoTextAction(
                                text = "Keep forever",
                                onClick = { onKeepForever(item) },
                            )
                        }
                    }
                    HairlineDivider()
                }
            }
        }
    }
}
