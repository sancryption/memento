package com.memento.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import android.content.Intent
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.heightIn
import android.provider.Settings
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.memento.app.FLOATING_PREFS
import com.memento.app.overlayAllowed
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.memento.app.ui.components.HairlineDivider
import com.memento.app.ui.components.MementoIcons
import com.memento.app.ui.state.MementoUiState
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.MementoType
import com.memento.data.ThemeMode
import java.time.ZoneId

@Composable
private fun FloatingPromptSetting() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(FLOATING_PREFS, 0) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("enabled", false)) }
    var granted by remember { mutableStateOf(context.overlayAllowed()) }
    var unavailable by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        granted = context.overlayAllowed()
        enabled = granted && prefs.getBoolean("enabled", false)
        onPauseOrDispose {}
    }
    val colors = MementoTheme.colors
    Column(Modifier.padding(horizontal = 20.dp).clip(RoundedCornerShape(22.dp))
        .background(colors.moduleSoft).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().toggleable(enabled, enabled = granted, role = Role.Switch) {
            enabled = it
            prefs.edit().putBoolean("enabled", it).apply()
        }, verticalAlignment = Alignment.CenterVertically) {
            Text("Floating capture prompt", Modifier.weight(1f), color = colors.ink, style = MementoType.button)
            Switch(checked = enabled, onCheckedChange = null, modifier = Modifier.height(48.dp))
        }
        Text("Display over other apps lets Memento ask how long to keep a new capture while you use another app. " +
            "Only the type and count appear. Drag the heading to move it.", style = MementoType.bodySecondary, color = colors.ink)
        Column {
            Text(when {
                granted -> "Display access granted."
                unavailable -> "Display settings unavailable. Use notifications or Library."
                else -> "Display access is off. Choose Memento in Android settings to allow it."
            }, style = MementoType.bodySecondary, color = colors.inkMetadata)
            TextButton(onClick = {
                unavailable = runCatching {
                    context.startActivity(com.memento.app.overlaySettings(context))
                }.isFailure
            }) { Text("Display over other apps", color = colors.ink) }
        }
    }
}

@Composable
fun SettingsScreen(
    state: MementoUiState,
    onSetTheme: (ThemeMode) -> Unit,
    onSetReducedMotion: (Boolean) -> Unit,
    onSetPrivacyBlur: (Boolean) -> Unit,
    onSetTimezone: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    val commonZones = listOf(
        ZoneId.systemDefault().id,
        "UTC",
        "Asia/Kolkata",
        "America/New_York",
        "Europe/London",
        "Asia/Tokyo",
    ).map { if (it == "Asia/Calcutta") "Asia/Kolkata" else it }.distinct()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_screen")
            .background(colors.canvas),
        contentPadding = PaddingValues(bottom = 124.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp)) {
                Text(
                    text = "Settings",
                    style = MementoType.screenTitle,
                    color = colors.ink,
                )
            }
        }

        item {
            SettingsGroupLabel("Capture review")
            FloatingPromptSetting()
            val context = androidx.compose.ui.platform.LocalContext.current
            TextButton(
                modifier = Modifier.padding(horizontal = 12.dp),
                onClick = {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                },
            ) { Text("Manage notifications", color = colors.ink) }
            Text(
                text = "Allow photo and video access for prompts. Android may delay alerts. You can always check Review.",
                style = MementoType.bodySecondary,
                color = colors.inkMetadata,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        // Appearance grouped module
        item {
            SettingsGroupLabel("Appearance")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.module),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Theme", style = MementoType.rowTitle, color = colors.ink)
                    Column {
                        ThemeMode.entries.forEach { mode ->
                            val active = state.preferences.themeMode == mode
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth().heightIn(min = 48.dp)
                                    .selectable(active, role = Role.RadioButton) { onSetTheme(mode) }
                                    .padding(vertical = 8.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = mode.label,
                                    style = if (active) MementoType.metadataStrong else MementoType.metadata,
                                    color = if (active) colors.ink else colors.inkMetadata,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Box(
                                    modifier = Modifier
                                        .width(24.dp)
                                        .height(2.5.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (active) colors.accent else Color.Transparent),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Privacy & motion grouped module
        item {
            SettingsGroupLabel("Privacy & motion")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.module),
            ) {
                SettingsSwitchRow(
                    icon = MementoIcons.EyeOff,
                    title = "Hide thumbnails",
                    hint = "Show media details without previews.",
                    checked = state.preferences.privacyBlurThumbnails,
                    onCheckedChange = onSetPrivacyBlur,
                )
                HairlineDivider()
                SettingsSwitchRow(
                    icon = MementoIcons.Clock,
                    title = "Reduce motion",
                    hint = "Limit animation when opening Memento.",
                    checked = state.preferences.reducedMotionOverride,
                    onCheckedChange = onSetReducedMotion,
                )
            }
        }

        // Expiration dates grouped module
        item {
            SettingsGroupLabel("Expiration dates")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.module),
            ) {
                val nextZoneIdx = (commonZones.indexOf(state.preferences.decisionTimezone) + 1) % commonZones.size
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .clickable { onSetTimezone(commonZones[nextZoneIdx]) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = MementoIcons.Globe,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(19.dp),
                    )
                    Text(
                        text = "Timezone",
                        style = MementoType.rowTitle,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = state.preferences.decisionTimezone,
                        style = MementoType.metadataStrong,
                        color = colors.inkMetadata,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupLabel(text: String) {
    val colors = MementoTheme.colors
    Text(
        text = text,
        style = MementoType.metadataStrong,
        color = colors.inkMetadata,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 7.dp),
    )
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    hint: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MementoTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.ink,
            modifier = Modifier.size(19.dp),
        )
        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
            Text(title, style = MementoType.rowTitle, color = colors.ink)
            Text(hint, style = MementoType.metadata, color = colors.inkMetadata)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.accentOnDark,
                checkedTrackColor = colors.ink,
                checkedBorderColor = colors.ink,
                uncheckedThumbColor = colors.inkSecondary,
                uncheckedTrackColor = colors.controlSubtle,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}
