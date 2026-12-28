package com.memento.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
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
) {
    BackHandler(onBack = onDismiss)

    val colors = MementoTheme.colors
    var selectedPreset by remember(item.id) { mutableStateOf(ExpirationPreset.TOMORROW) }
    var customDate by remember(item.id) { mutableStateOf(LocalDate.now().plusDays(2).toString()) }
    var customTime by remember(item.id) { mutableStateOf("18:00") }

    val parsedCustomLdt = remember(customDate, customTime) {
        runCatching {
            val d = LocalDate.parse(customDate.trim(), DateTimeFormatter.ISO_LOCAL_DATE)
            val t = LocalTime.parse(customTime.trim(), DateTimeFormatter.ofPattern("HH:mm"))
            LocalDateTime.of(d, t)
        }.getOrNull()
    }

    val previewResolution = remember(selectedPreset, defaultTimezone, parsedCustomLdt, now) {
        if (selectedPreset == ExpirationPreset.CUSTOM) {
            if (parsedCustomLdt == null) {
                ExpirationResolutionResult.Error("INVALID_FORMAT", "Use YYYY-MM-DD and HH:mm (24-hour).")
            } else {
                ExpirationResolver.resolve(
                    preset = ExpirationPreset.CUSTOM,
                    decisionTimezone = defaultTimezone,
                    now = now,
                    localDateTime = parsedCustomLdt,
                )
            }
        } else {
            ExpirationResolver.resolve(
                preset = selectedPreset,
                decisionTimezone = defaultTimezone,
                now = now,
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("expiration_sheet")
            .background(colors.scrim)
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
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

            Text(
                text = "Choose an expiration",
                style = MementoType.sheetTitle,
                color = colors.ink,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${item.displayName} · $defaultTimezone",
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
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) colors.accent else colors.module)
                            .clickable { selectedPreset = preset }
                            .padding(horizontal = 16.dp)
                            .semantics {
                                role = Role.RadioButton
                                selected = isSelected
                            },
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = customDate,
                        onValueChange = { customDate = it },
                        label = { Text("Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1.3f),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.ink,
                            unfocusedBorderColor = colors.ruleStrong,
                            focusedTextColor = colors.ink,
                            unfocusedTextColor = colors.ink,
                            focusedContainerColor = colors.moduleSoft,
                            unfocusedContainerColor = colors.moduleSoft,
                        ),
                    )
                    OutlinedTextField(
                        value = customTime,
                        onValueChange = { customTime = it },
                        label = { Text("Time (HH:mm)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.ink,
                            unfocusedBorderColor = colors.ruleStrong,
                            focusedTextColor = colors.ink,
                            unfocusedTextColor = colors.ink,
                            focusedContainerColor = colors.moduleSoft,
                            unfocusedContainerColor = colors.moduleSoft,
                        ),
                    )
                }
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
                        Text(
                            text = PresentationFormatters.formatLocalInstant(
                                res.resolved.expiresAt.toEpochMilli(),
                                res.resolved.decisionTimezone,
                            ),
                            style = MementoType.rowTitle,
                            color = colors.ink,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "${res.resolved.decisionTimezone} (${res.resolved.resolvedOffset}) · ${PresentationFormatters.formatUtcInstant(res.resolved.expiresAt.toEpochMilli())}",
                            style = MementoType.technicalMono,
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
                text = "Review only. No files will change.",
                style = MementoType.bodySecondary,
                color = colors.inkMetadata,
            )

            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                MementoButton(
                    text = "Cancel",
                    onClick = onDismiss,
                    variant = MementoButtonVariant.QUIET,
                    modifier = Modifier.weight(1f),
                )
                MementoButton(
                    text = "Save schedule",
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
                    enabled = previewResolution is ExpirationResolutionResult.Success,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable(onClick = onKeepForever),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Keep forever",
                    style = MementoType.button,
                    color = colors.inkSecondary,
                )
            }
        }
    }
}
