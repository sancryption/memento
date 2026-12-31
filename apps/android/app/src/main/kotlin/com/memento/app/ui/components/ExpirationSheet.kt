package com.memento.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.heightIn
import com.memento.domain.captureLabel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import java.time.ZoneId
import java.time.format.FormatStyle
import java.util.TimeZone
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.MementoType
import com.memento.domain.ExpirationPreset
import com.memento.domain.ExpirationResolutionResult
import com.memento.domain.ExpirationResolver
import com.memento.domain.MediaItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpirationSheet(
    item: MediaItem,
    defaultTimezone: String,
    now: Instant,
    onConfirmPreset: (ExpirationPreset, String, LocalDateTime?) -> Unit,
    onKeepForever: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    pendingCount: Int = 0,
    thumbnailLoader: com.memento.media.ThumbnailLoader? = null,
    privacyHidden: Boolean = true,
    suggestion: String? = null,
    saving: Boolean = false,
    saveError: String? = null,
) {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.compose.runtime.LaunchedEffect(item.id) { focus.clearFocus(force = true) }
    BackHandler { if (!saving) onDismiss() }

    val colors = MementoTheme.colors
    var selectedPreset by rememberSaveable(item.id, item.lifecycleVersion, suggestion) {
        mutableStateOf(when (suggestion) {
            "Tonight" -> ExpirationPreset.TONIGHT
            "7 days" -> ExpirationPreset.SEVEN_DAYS
            "Custom" -> ExpirationPreset.CUSTOM
            else -> ExpirationPreset.TOMORROW
        })
    }
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.of(defaultTimezone)
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
    val use24 = DateFormat.is24HourFormat(context)
    val timeFormat = DateTimeFormatter.ofPattern(
        DateFormat.getBestDateTimePattern(locale, if (use24) "Hm" else "hm"), locale,
    )
    var customDate by rememberSaveable(item.id, item.lifecycleVersion) { mutableStateOf(now.atZone(zone).toLocalDate().plusDays(2)) }
    var customTime by rememberSaveable(item.id, item.lifecycleVersion) { mutableStateOf(LocalTime.of(18, 0)) }
    val parsedCustomLdt = LocalDateTime.of(customDate, customTime)
    val previewResolution = remember(selectedPreset, defaultTimezone, parsedCustomLdt, now) {
        ExpirationResolver.resolve(
            preset = selectedPreset,
            decisionTimezone = defaultTimezone,
            now = now,
            localDateTime = parsedCustomLdt.takeIf { selectedPreset == ExpirationPreset.CUSTOM },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("expiration_sheet")
            .background(colors.scrim)
            .semantics { paneTitle = "Expiration" },
    ) {
        Box(Modifier.matchParentSize().clickable(enabled = !saving, onClickLabel = "Decide later", onClick = onDismiss))
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(colors.canvas)
                .clickable(enabled = false) {}
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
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

            if (pendingCount > 0 && thumbnailLoader != null && !privacyHidden) {
                ThumbnailImage(
                    item.previewUri, item.mediaType, item.durationMs, thumbnailLoader,
                    privacyHidden = false,
                    contentDescription = item.captureLabel() + " preview",
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                        .size(112.dp).clip(RoundedCornerShape(16.dp)),
                )
                Spacer(Modifier.height(12.dp))
            }
            Text(
                text = if (pendingCount > 0) "How long should you keep this?" else "Choose an expiration",
                modifier = Modifier.semantics { heading() },
                style = MementoType.sheetTitle,
                color = colors.ink,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = (if (pendingCount > 0) "${item.captureLabel()} · $pendingCount pending\n" else "") +
                    (if (privacyHidden && pendingCount > 0) "Preview hidden" else item.displayName),
                style = MementoType.bodySecondary,
                color = colors.inkMetadata,
            )

            Spacer(modifier = Modifier.height(16.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExpirationPreset.entries.forEach { preset ->
                    val isSelected = preset == selectedPreset
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) colors.accent else colors.module)
                            .semantics { stateDescription = if (isSelected) "Selected" else "Not selected" }
                            .selectable(selected = isSelected, enabled = !saving, role = Role.RadioButton) {
                                selectedPreset = preset
                            }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = preset.label,
                            style = MementoType.button,
                            color = if (isSelected) colors.accentInk else colors.ink,
                        )
                    }
                }
            }

            if (selectedPreset == ExpirationPreset.CUSTOM) {
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedButton(
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth().testTag("expiration_date"),
                    onClick = {
                        DatePickerDialog(context, { _, year, month, day ->
                            customDate = LocalDate.of(year, month + 1, day)
                        }, customDate.year, customDate.monthValue - 1, customDate.dayOfMonth).show()
                    },
                ) { Text("Date - ${customDate.format(dateFormat)}", color = colors.ink) }
                OutlinedButton(
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth().testTag("expiration_time"),
                    onClick = {
                        TimePickerDialog(context, { _, hour, minute ->
                            customTime = LocalTime.of(hour, minute)
                        }, customTime.hour, customTime.minute, use24).show()
                    },
                ) { Text("Time - ${customTime.format(timeFormat)}", color = colors.ink) }
            }

            Spacer(modifier = Modifier.height(14.dp))
            when (val res = previewResolution) {
                is ExpirationResolutionResult.Success -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.module)
                            .padding(14.dp),
                    ) {
                        val local = res.resolved.expiresAt.atZone(zone)
                        Text(
                            text = "${local.format(dateFormat)}, ${local.format(timeFormat)}",
                            style = MementoType.rowTitle,
                            color = colors.ink,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = TimeZone.getTimeZone(zone).getDisplayName(
                                zone.rules.isDaylightSavings(local.toInstant()), TimeZone.LONG, locale,
                            ),
                            style = MementoType.bodySecondary,
                            color = colors.inkMetadata,
                        )
                    }
                }
                is ExpirationResolutionResult.Error -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = MementoIcons.AlertCircle,
                            contentDescription = null,
                            tint = colors.danger,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = res.message,
                            style = MementoType.metadataStrong,
                            color = colors.danger,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Expiration adds this item to review. It won’t delete the file.",
                style = MementoType.bodySecondary,
                color = colors.inkMetadata,
            )

            saveError?.let { Text(it, color = colors.ink, style = MementoType.bodySecondary) }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                MementoButton(
                    text = "Decide later",
                    enabled = !saving,
                    onClick = onDismiss,
                    variant = MementoButtonVariant.QUIET,
                    modifier = Modifier.weight(1f),
                )
                MementoButton(
                    text = if (saving) "Saving…" else "Save schedule",
                    onClick = {
                        if (previewResolution is ExpirationResolutionResult.Success) {
                            onConfirmPreset(
                                selectedPreset,
                                defaultTimezone,
                                if (selectedPreset == ExpirationPreset.CUSTOM) parsedCustomLdt else null,
                            )
                        }
                    },
                    variant = MementoButtonVariant.PRIMARY,
                    enabled = !saving && previewResolution is ExpirationResolutionResult.Success,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(enabled = !saving, role = Role.Button, onClick = onKeepForever),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (suggestion == "Keep forever") "Confirm keep forever" else "Keep forever",
                    style = MementoType.button,
                    color = colors.inkSecondary,
                )
            }
        }
    }
}
