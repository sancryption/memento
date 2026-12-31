package com.memento.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.memento.app.ui.components.MementoButton
import com.memento.app.ui.components.MementoTextAction
import com.memento.app.ui.state.MementoUiState
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.MementoType

@Composable
fun DevicesScreen(
    state: MementoUiState,
    onRequestPermissions: () -> Unit,
    onOpenPhotoPicker: () -> Unit,
    onOpenFolder: () -> Unit,
    onReconcileNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("devices_screen"),
        contentPadding = PaddingValues(20.dp, 6.dp, 20.dp, 124.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { Text("Devices", style = MementoType.screenTitle, color = colors.ink) }
        item {
            Column(
                Modifier.fillMaxWidth().background(colors.module, RoundedCornerShape(22.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("This device", style = MementoType.sectionTitle, color = colors.ink)
                Text("Photos and videos stay on your phone. You can set and review expirations offline.",
                    style = MementoType.bodyBase, color = colors.ink)
                Text("Sync unavailable", style = MementoType.metadataStrong, color = colors.inkMetadata)
                if (state.pendingOutboxCount > 0) {
                    Text("Waiting to sync · ${state.pendingOutboxCount}", style = MementoType.metadata, color = colors.inkMetadata)
                }
                if (state.failedOutboxCount > 0 || state.conflictCount > 0) {
                    Text("Some changes need attention when you reconnect.", color = colors.ink)
                }
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().background(colors.module, RoundedCornerShape(22.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Media access", style = MementoType.sectionTitle, color = colors.ink)
                Text(state.permissionSnapshot.statusTitle, style = MementoType.rowTitle, color = colors.ink)
                Text(state.permissionSnapshot.statusDescription, style = MementoType.bodySecondary, color = colors.inkMetadata)
                MementoButton(text = "Manage access", onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth())
                MementoTextAction("Choose photos and videos", onOpenPhotoPicker)
                MementoTextAction("Choose a folder", onOpenFolder)
                MementoTextAction(if (state.isReconciling) "Checking…" else "Refresh library", onReconcileNow)
            }
        }
    }
}
