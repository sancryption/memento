package com.memento.app

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.MementoType
import com.memento.media.MediaPermissionInspector

internal fun overlaySettings(context: Context) = Intent(
    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
    Uri.fromParts("package", context.packageName, null),
)

private fun Context.alertsAllowed() = getSystemService(NotificationManager::class.java).areNotificationsEnabled()

internal fun Context.captureAccessComplete() = MediaPermissionInspector.inspect(this).let {
    it.hasImages && it.hasVideos && alertsAllowed() && overlayAllowed()
}

internal fun Context.syncFloatingAccess() {
    val prefs = getSharedPreferences(FLOATING_PREFS, 0)
    val allowed = overlayAllowed()
    // Preserve a deliberate switch-off while access remains granted.
    val waitingForGrant = prefs.getBoolean("needsGrant", false)
    if (!prefs.contains("enabled") || (allowed && waitingForGrant) ||
        (!allowed && (!waitingForGrant || prefs.getBoolean("enabled", false)))
    ) {
        prefs.edit {
            putBoolean("enabled", allowed)
            putBoolean("needsGrant", !allowed)
        }
    }
}

@Composable
internal fun CapturePermissionSetup(
    requestMedia: () -> Unit,
    requestNotifications: () -> Unit,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MementoTheme.colors
    androidx.activity.compose.BackHandler { }
    val prefs = remember { context.getSharedPreferences(FLOATING_PREFS, 0) }
    var floating by remember { mutableStateOf(false) }
    var media by remember { mutableStateOf(MediaPermissionInspector.inspect(context)) }
    var alerts by remember { mutableStateOf(context.alertsAllowed()) }
    var overlay by remember { mutableStateOf(context.overlayAllowed()) }
    var unavailable by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        media = MediaPermissionInspector.inspect(context)
        alerts = context.alertsAllowed()
        overlay = context.overlayAllowed()
        floating = overlay && prefs.getBoolean("enabled", false)
        onPauseOrDispose {}
    }

    @Composable
    fun permission(title: String, status: String, detail: String?, label: String?, click: () -> Unit) {
        Column(Modifier.fillMaxWidth().background(colors.moduleSoft, RoundedCornerShape(20.dp)).padding(16.dp)) {
            Text(title, style = MementoType.rowTitle, color = colors.ink)
            Text(status, style = MementoType.bodySecondary, color = colors.ink)
            if (detail != null) Text(detail, style = MementoType.bodySecondary, color = colors.inkMetadata)
            if (label != null) TextButton(onClick = click, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(label, color = colors.ink, style = MementoType.button)
            }
        }
    }

    Column(Modifier.fillMaxSize().background(colors.canvas).safeDrawingPadding().padding(20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Set up Memento", style = MementoType.screenTitle, color = colors.ink)
            Text("Choose how Memento finds new captures and reminds you about them.",
                style = MementoType.bodySecondary, color = colors.ink)
            val full = media.hasImages && media.hasVideos
            permission("Photos and videos", when {
                full -> "Granted"
                media.canQueryImages || media.canQueryVideos -> "Limited access"
                else -> "Needed"
            }, null, if (full) null else "Grant access", requestMedia)
            permission("Notifications", if (alerts) "Granted" else "Needed", null,
                if (alerts) null else "Allow notifications", requestNotifications)
            permission("Display over other apps", if (overlay) "Granted" else "Needed",
                when {
                    floating -> "Floating prompts are on."
                    overlay -> "Floating prompts are off."
                    unavailable -> "Floating prompts are off. Android settings are unavailable."
                    else -> "Floating prompts are off. Allow Memento to ask how long to keep a new capture. Choose Memento in Android settings and turn on access." +
                        if (alerts) " Until then, reminders appear in notifications." else ""
                }, when {
                    !overlay -> "Allow floating prompts"
                    !floating -> "Turn on floating prompts"
                    else -> null
                }) {
                if (overlay && context.overlayAllowed()) {
                    prefs.edit { putBoolean("enabled", true) }
                    floating = true
                } else {
                    unavailable = runCatching { context.startActivity(overlaySettings(context)) }.isFailure
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("setup_done"),
            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk)) {
            Text("Continue", style = MementoType.button)
        }
    }
}
