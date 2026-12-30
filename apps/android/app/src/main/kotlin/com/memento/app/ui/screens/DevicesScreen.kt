package com.memento.app.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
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
    onSyncNow: () -> Unit,
    onReviewConflict: (String) -> Unit,
    onDismissConflict: () -> Unit,
    onSaveBackendUrl: (String) -> Unit,
    onSignInAndRegister: (String, String, String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    var backendUrl by remember(state.preferences.backendBaseUrl) { mutableStateOf(state.preferences.backendBaseUrl) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var deviceName by remember { mutableStateOf(Build.MODEL?.ifBlank { "Android device" } ?: "Android device") }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.ink,
        unfocusedBorderColor = colors.ruleStrong,
        focusedTextColor = colors.ink,
        unfocusedTextColor = colors.ink,
        focusedContainerColor = colors.moduleSoft,
        unfocusedContainerColor = colors.moduleSoft,
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("devices_screen")
            .background(colors.canvas),
        contentPadding = PaddingValues(bottom = 124.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp)) {
                Text(
                    text = if (state.isSignedIn) "Connected" else "On device",
                    style = MementoType.metadata,
                    color = colors.inkMetadata,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Devices & Sync",
                    style = MementoType.screenTitle,
                    color = colors.ink,
                )
            }
        }

        // One soft-greige sync summary module with normal charcoal Sync button
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.module)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = MementoIcons.Sync,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(24.dp),
                    )
                    MementoButton(
                        text = if (state.isSyncing) "Syncing…" else "Sync",
                        onClick = onSyncNow,
                        enabled = !state.isSyncing && state.isSignedIn && state.deviceRegistered,
                        variant = MementoButtonVariant.PRIMARY,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = when {
                            state.isSyncing -> "Syncing…"
                            state.conflictCount > 0 -> "Conflict needs review"
                            state.failedOutboxCount > 0 -> "Sync needs attention"
                            !state.isSignedIn -> "Local only · Signed out"
                            !state.deviceRegistered -> "Device registration required"
                            state.pendingOutboxCount > 0 -> "Waiting for sync"
                            else -> "No pending updates"
                        },
                        style = MementoType.moduleLabel,
                        color = colors.ink,
                    )
                    Text(
                        text = "${state.pendingOutboxCount} waiting for sync · ${state.conflictCount} conflicts · ${state.failedOutboxCount} failed",
                        style = MementoType.metadata,
                        color = colors.inkMetadata,
                    )
                    val lastSyncError = state.deviceState?.lastSyncError
                    if (lastSyncError != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        QuietStatusText(
                            status = StatusPresentation(lastSyncError, StatusVisualKind.REVIEW_WARNING_ICON),
                        )
                    }
                }
            }
        }

        // Devices grouped module
        item {
            GroupSectionLabel("Devices")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.module),
            ) {
                DeviceRow(
                    icon = MementoIcons.Devices,
                    title = deviceName,
                    subtitle = "Cleanup disabled",
                    trailing = {
                        QuietStatusText(
                            status = if (state.deviceRegistered) {
                                StatusPresentation("Registered", StatusVisualKind.NEUTRAL_DOT)
                            } else {
                                StatusPresentation("Local only", StatusVisualKind.NEUTRAL_DOT)
                            },
                        )
                    },
                )
                HairlineDivider()
                TechnicalDetailRow("Device ID", state.deviceState?.deviceId?.take(18)?.plus("…") ?: "Initializing…")
                HairlineDivider()
                TechnicalDetailRow("Ed25519 key", state.deviceState?.fingerprint ?: "—")
                HairlineDivider()
                TechnicalDetailRow("Capabilities", state.capabilities.joinToString(", "))
                HairlineDivider()
                TechnicalDetailRow("Sync cursor", state.deviceState?.lastSyncSequence?.let { "#$it" } ?: "#0")
                val lastSyncedMs = state.deviceState?.lastSyncedAtEpochMs
                if (lastSyncedMs != null) {
                    HairlineDivider()
                    TechnicalDetailRow(
                        "Last sync",
                        PresentationFormatters.formatLocalInstant(lastSyncedMs, state.preferences.decisionTimezone),
                    )
                }
            }
        }

        // Queue & Conflict Review
        if (state.conflictReview != null || (state.isSignedIn && !state.isSyncing && state.outboxIssues.isNotEmpty())) {
            item {
                GroupSectionLabel("Conflict review")
                val review = state.conflictReview
                if (review != null) {
                    val local = review.local
                    val decision = review.decision
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (state.preferences.privacyBlurThumbnails) "Selected item. No file will change."
                            else "${local.displayName}. No file will change.",
                            style = MementoType.bodySecondary,
                            color = colors.inkSecondary,
                        )
                        if (review.kind == "LIFECYCLE" && decision != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ConflictModuleCard(
                                    label = "This phone",
                                    value = local.expiresAtEpochMs?.let {
                                        PresentationFormatters.formatLocalInstant(it, local.decisionTimezone)
                                    } ?: if (local.keepForever) "Kept forever" else local.lifecycleState,
                                    meta = "Version ${local.lifecycleVersion}",
                                    chosen = false,
                                    onClick = onDismissConflict,
                                    modifier = Modifier.weight(1f),
                                )
                                ConflictModuleCard(
                                    label = "Server",
                                    value = decision.expiresAtIso ?: decision.state,
                                    meta = "Version ${decision.version}",
                                    chosen = true,
                                    onClick = { onReviewConflict(local.id) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            MementoButton(
                                text = "Use server version",
                                onClick = { onReviewConflict(local.id) },
                                variant = MementoButtonVariant.PRIMARY,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            MementoButton(
                                text = "Cancel",
                                onClick = onDismissConflict,
                                variant = MementoButtonVariant.QUIET,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(colors.module)
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                QuietStatusText(
                                    status = StatusPresentation("Conflict needs review", StatusVisualKind.REVIEW_WARNING_ICON),
                                )
                                Text(
                                    text = "Replace ${review.affectedCount} queued update(s) with current local availability against server version ${review.observationVersion}. No file will change.",
                                    style = MementoType.bodySecondary,
                                    color = colors.inkSecondary,
                                )
                                MementoButton(
                                    text = "Queue current metadata",
                                    onClick = { onReviewConflict(local.id) },
                                    variant = MementoButtonVariant.PRIMARY,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                MementoButton(
                                    text = "Cancel",
                                    onClick = onDismissConflict,
                                    variant = MementoButtonVariant.QUIET,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(colors.module),
                    ) {
                        val issues = state.outboxIssues.distinctBy { it.itemId }
                        issues.forEachIndexed { idx, issue ->
                            val name = if (state.preferences.privacyBlurThumbnails) null
                            else state.allItems.firstOrNull { it.id == issue.itemId }?.displayName
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onReviewConflict(issue.itemId) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = MementoIcons.AlertCircle,
                                    contentDescription = null,
                                    tint = colors.reviewWarning,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Review ${name ?: issue.itemId.take(8)}",
                                        style = MementoType.rowTitle,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Conflict needs review",
                                        style = MementoType.metadata,
                                        color = colors.reviewWarning,
                                    )
                                }
                                Icon(
                                    imageVector = MementoIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = colors.inkMetadata,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            if (idx < issues.lastIndex) HairlineDivider()
                        }
                    }
                }
            }
        }

        // Media access grouped module
        item {
            GroupSectionLabel("Media access")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.module)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.permissionSnapshot.statusTitle,
                            style = MementoType.rowTitle,
                            color = colors.ink,
                        )
                        Text(
                            text = state.permissionSnapshot.statusDescription,
                            style = MementoType.metadata,
                            color = colors.inkMetadata,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MementoButton(
                        text = "Permissions",
                        onClick = onRequestPermissions,
                        variant = MementoButtonVariant.SUBTLE,
                        modifier = Modifier.weight(1f),
                    )
                    MementoButton(
                        text = if (state.isReconciling) "Scanning…" else "Reconcile",
                        onClick = onReconcileNow,
                        enabled = !state.isReconciling,
                        variant = MementoButtonVariant.PRIMARY,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    MementoTextAction("Open photo picker", onClick = onOpenPhotoPicker)
                    MementoTextAction("Choose a folder", onClick = onOpenFolder)
                }
                Text(
                    text = "Background checks run when Android allows, not to the exact second.",
                    style = MementoType.metadata,
                    color = colors.inkMetadata,
                )
            }
        }

        // Account & local backend
        item {
            GroupSectionLabel("Account & server")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.module)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = backendUrl,
                    onValueChange = { backendUrl = it },
                    label = { Text("Server URL") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors,
                )
                if (!state.isSignedIn) {
                    MementoTextAction("Save URL", onClick = { onSaveBackendUrl(backendUrl) })
                    OutlinedTextField(
                        value = deviceName,
                        onValueChange = { deviceName = it },
                        label = { Text("Device name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = fieldColors,
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth(),
                        colors = fieldColors,
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                        colors = fieldColors,
                    )
                    MementoButton(
                        text = if (state.isAuthenticating) "Signing in…" else "Sign in & register device",
                        onClick = { onSignInAndRegister(email, password, deviceName) },
                        enabled = !state.isAuthenticating && backendUrl == state.preferences.backendBaseUrl && backendUrl.isNotBlank() && email.isNotBlank() && password.isNotBlank(),
                        variant = MementoButtonVariant.PRIMARY,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        text = "Signed in · Device registered: ${if (state.deviceRegistered) "Yes" else "Pending"}",
                        style = MementoType.bodySecondary,
                        color = colors.ink,
                    )
                    MementoButton(
                        text = "Sign out",
                        onClick = onSignOut,
                        variant = MementoButtonVariant.PRIMARY,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupSectionLabel(text: String) {
    val colors = MementoTheme.colors
    Text(
        text = text,
        style = MementoType.metadataStrong,
        color = colors.inkMetadata,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 7.dp),
    )
}

@Composable
private fun DeviceRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit,
) {
    val colors = MementoTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = colors.ink, modifier = Modifier.size(19.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MementoType.rowTitle, color = colors.ink)
            Text(text = subtitle, style = MementoType.metadata, color = colors.inkMetadata)
        }
        trailing()
    }
}

@Composable
private fun TechnicalDetailRow(label: String, value: String) {
    val colors = MementoTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MementoType.metadata, color = colors.inkMetadata)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MementoType.technicalMono,
            color = colors.ink,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ConflictModuleCard(
    label: String,
    value: String,
    meta: String,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MementoTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(colors.module)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 16.dp)
            .semantics {
                role = Role.RadioButton
                selected = chosen
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, style = MementoType.metadataStrong, color = colors.inkMetadata)
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(if (chosen) colors.accent else androidx.compose.ui.graphics.Color.Transparent)
                    .border(
                        width = 1.5.dp,
                        color = if (chosen) colors.ink else colors.inkQuiet,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (chosen) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(colors.accentInk),
                    )
                }
            }
        }
        Text(
            text = value,
            style = MementoType.moduleLabel,
            color = colors.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = meta,
            style = MementoType.metadata,
            color = colors.inkMetadata,
        )
    }
}
