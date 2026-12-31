package com.memento.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.MementoType
import com.memento.domain.MediaType
import com.memento.media.ThumbnailLoader

enum class AppDestination(val label: String, val icon: ImageVector) {
    LIBRARY("Library", MementoIcons.Library),
    TIMELINE("Timeline", MementoIcons.Timeline),
    REVIEW("Review", MementoIcons.Review),
    DEVICES("Devices", MementoIcons.Devices),
    SETTINGS("Settings", MementoIcons.Settings),
}

enum class MementoButtonVariant {
    PRIMARY,
    ACCENT,
    QUIET,
    SUBTLE,
    DISABLED,
}

@Composable
fun HairlineDivider(modifier: Modifier = Modifier, strong: Boolean = false) {
    val colors = MementoTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(if (strong) colors.ruleStrong else colors.rule),
    )
}

@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(color),
    )
}

/**
 * Quiet inline status treatment (zero pill soup, never yellow text on light backgrounds).
 * Pairs shape/icon + explicit text for grayscale and screen-reader legibility.
 */
@Composable
fun QuietStatusText(
    status: StatusPresentation,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        when (status.kind) {
            StatusVisualKind.EXPIRING_DOT -> {
                StatusDot(colors.accentDot)
                Text(
                    text = status.label,
                    style = MementoType.metadataSmall,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusVisualKind.REVIEW_WARNING_ICON -> {
                Icon(
                    imageVector = MementoIcons.AlertCircle,
                    contentDescription = null,
                    tint = colors.reviewWarning,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = status.label,
                    style = MementoType.metadataStrong,
                    color = colors.reviewWarning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusVisualKind.DANGER_ICON -> {
                Icon(
                    imageVector = MementoIcons.AlertCircle,
                    contentDescription = null,
                    tint = colors.danger,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = status.label,
                    style = MementoType.metadataStrong,
                    color = colors.danger,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusVisualKind.ACTIVE_DOT -> {
                StatusDot(colors.success)
                Text(
                    text = status.label,
                    style = MementoType.metadataSmall,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusVisualKind.NEUTRAL_DOT -> {
                StatusDot(colors.pending)
                Text(
                    text = status.label,
                    style = MementoType.metadataSmall,
                    color = colors.inkMetadata,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusVisualKind.LOCK_ICON -> {
                Icon(
                    imageVector = MementoIcons.Lock,
                    contentDescription = null,
                    tint = colors.inkMetadata,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = status.label,
                    style = MementoType.metadataSmall,
                    color = colors.inkMetadata,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusVisualKind.PLAIN_TEXT -> {
                Text(
                    text = status.label,
                    style = MementoType.metadataSmall,
                    color = colors.inkMetadata,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Calm normal rounded-rectangle button (14dp radius, >= 48dp touch height).
 * Disabled buttons use flat disabledFill / inkDisabled — never yellow or red.
 */
@Composable
fun MementoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: MementoButtonVariant = MementoButtonVariant.PRIMARY,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
) {
    val colors = MementoTheme.colors
    val effectiveVariant = if (!enabled) MementoButtonVariant.DISABLED else variant
    val bg = when (effectiveVariant) {
        MementoButtonVariant.PRIMARY -> colors.ink
        MementoButtonVariant.ACCENT -> colors.accent
        MementoButtonVariant.QUIET -> colors.module
        MementoButtonVariant.SUBTLE -> colors.controlSubtle
        MementoButtonVariant.DISABLED -> colors.disabledFill
    }
    val fg = when (effectiveVariant) {
        MementoButtonVariant.PRIMARY -> colors.inkInverse
        MementoButtonVariant.ACCENT -> colors.accentInk
        MementoButtonVariant.QUIET -> colors.ink
        MementoButtonVariant.SUBTLE -> colors.ink
        MementoButtonVariant.DISABLED -> colors.inkDisabled
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(enabled = enabled && effectiveVariant != MementoButtonVariant.DISABLED, onClick = onClick)
            .padding(horizontal = 20.dp)
            .semantics {
                role = Role.Button
            },
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MementoType.button,
            color = fg,
        )
    }
}

@Composable
fun RoundIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backgroundColor: Color? = null,
    iconTint: Color? = null,
) {
    val colors = MementoTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(backgroundColor ?: colors.module),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint ?: colors.ink,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
fun MementoTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color? = null,
) {
    val colors = MementoTheme.colors
    val inkColor = color ?: if (enabled) colors.ink else colors.inkDisabled
    Column(
        modifier = modifier
            .width(IntrinsicSize.Max)
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp)
            .semantics { role = Role.Button },
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = text,
            style = MementoType.button,
            color = inkColor,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(if (enabled) colors.ruleStrong else colors.rule),
        )
    }
}

@Composable
fun TopAppBarEditorial(
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    onOpenPermissions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.canvas)
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Memento",
            style = MementoType.brandWordmark,
            color = colors.ink,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIconButton(
                icon = if (isDark) MementoIcons.Sun else MementoIcons.Moon,
                contentDescription = if (isDark) "Switch to light theme" else "Switch to dark theme",
                onClick = onToggleTheme,
                modifier = Modifier.testTag("theme_toggle_button"),
            )
            RoundIconButton(
                icon = MementoIcons.Shield,
                contentDescription = "Permission status",
                onClick = onOpenPermissions,
            )
        }
    }
}

/**
 * Floating charcoal pill navigation dock matching `DESIGN.md` v2.0.0 §4:
 * - `#222220` light / `#0D0D0C` dark, 64dp height, floating 16dp from edges & 20dp above nav bar
 * - Active item: compact yellow pill behind icon + yellow label
 * - Review terracotta dot shown ONLY when real review items exist and Review is not active
 */
@Composable
fun FloatingBottomNavDock(
    active: AppDestination,
    reviewBadgeCount: Int,
    onSelect: (AppDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
    ) {
        val showLabels = maxWidth >= 288.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.05f
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = RoundedCornerShape(999.dp),
                    ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.22f),
                    spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.22f),
                )
                .clip(RoundedCornerShape(999.dp))
                .background(colors.chromeDark)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            AppDestination.entries.forEach { dest ->
                val isSelected = dest == active
                val showDot = dest == AppDestination.REVIEW && reviewBadgeCount > 0 && !isSelected
                val iconTint = if (isSelected) colors.accentInk else colors.chromeDarkMuted
                val labelColor = if (isSelected) colors.accentOnDark else colors.chromeDarkMuted

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("nav_${dest.name.lowercase()}")
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onSelect(dest) }
                        .semantics {
                            role = Role.Tab
                            selected = isSelected
                            contentDescription = if (dest == AppDestination.REVIEW && reviewBadgeCount > 0) {
                                "${dest.label}, $reviewBadgeCount review required"
                            } else {
                                dest.label
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(34.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (isSelected) colors.accent else Color.Transparent),
                    ) {
                        Icon(
                            imageVector = dest.icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(18.dp),
                        )
                        if (showDot) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = (-4).dp, y = 2.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(colors.navReviewDot),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    if (showLabels) Text(
                        text = dest.label,
                        style = MementoType.navLabel,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun ThumbnailImage(
    uriString: String?,
    mediaType: MediaType,
    durationMs: Long?,
    thumbnailLoader: ThumbnailLoader,
    privacyHidden: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
    maxSizePx: Int = 480,
) {
    val colors = MementoTheme.colors
    val revision by thumbnailLoader.revision.collectAsState()
    var bitmap by remember(uriString, maxSizePx, revision, privacyHidden) {
        mutableStateOf<Bitmap?>(if (privacyHidden || uriString == null) null else thumbnailLoader.getCached(uriString, maxSizePx))
    }

    LaunchedEffect(uriString, maxSizePx, privacyHidden, revision) {
        if (!privacyHidden && uriString != null && bitmap == null) {
            bitmap = thumbnailLoader.loadThumbnail(uriString, maxSizePx)
        }
    }

    Box(
        modifier = modifier.background(colors.modulePressed),
        contentAlignment = Alignment.Center,
    ) {
        if (privacyHidden) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = MementoIcons.EyeOff,
                    contentDescription = "Preview hidden",
                    tint = colors.inkMetadata,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Hidden",
                    style = MementoType.metadataSmall,
                    color = colors.inkMetadata,
                )
            }
        } else {
            val loaded = bitmap
            if (loaded != null) {
                Image(
                    bitmap = loaded.asImageBitmap(),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = if (mediaType == MediaType.VIDEO) MementoIcons.Play else MementoIcons.Image,
                    contentDescription = contentDescription,
                    tint = colors.inkMetadata,
                    modifier = Modifier
                        .size(22.dp)
                        .alpha(0.65f),
                )
            }
            if (mediaType == MediaType.VIDEO) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(7.dp)
                        .background(Color(0xC7191917), RoundedCornerShape(999.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = MementoIcons.Play,
                        contentDescription = null,
                        tint = Color(0xFFF6F5EF),
                        modifier = Modifier.size(9.dp),
                    )
                    val label = PresentationFormatters.formatDuration(durationMs)
                    if (label.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = label,
                            style = MementoType.navLabel,
                            color = Color(0xFFF6F5EF),
                        )
                    }
                }
            }
        }
    }
}
