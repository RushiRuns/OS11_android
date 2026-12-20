package com.os11.app.ui.features.settings.sync

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.data.sync.SyncMessages
import com.os11.app.data.sync.SyncResult
import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.app.data.sync.visibleResult
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSConfirmDialog
import com.os11.app.ui.components.OSListHeader
import com.os11.app.ui.theme.OS11Theme
import java.time.Instant

/**
 * Pairing with a computer, and per computer a status line, "Sync now" and unpair (Phase 5, S2c to S2f). Syncing also
 * runs by itself in the background; the line shows how the latest attempt ended, whoever started it. The row that
 * leads here is still marked as a preview.
 *
 * The camera permission is asked only when the person taps Scan (SYSTEM.md), and the camera is open only while the
 * scanner is showing.
 */
@Composable
fun SettingsSyncScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsSyncViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val desktops by viewModel.desktops.collectAsStateWithLifecycle()
    val lookups by viewModel.lookups.collectAsStateWithLifecycle()
    val syncStates by viewModel.syncStates.collectAsStateWithLifecycle()
    var unpairing by remember { mutableStateOf<PairedDesktop?>(null) }
    var sendingEverything by remember { mutableStateOf<PairedDesktop?>(null) }
    var gettingEverything by remember { mutableStateOf<PairedDesktop?>(null) }
    val snapshotMessage by viewModel.snapshotMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = OS11Theme.colors

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.startScan() else viewModel.cameraDenied()
    }
    val scan = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.startScan() else permission.launch(Manifest.permission.CAMERA)
    }

    BackHandler(enabled = state == PairUiState.Scanning) { viewModel.cancel() }

    unpairing?.let { computer ->
        OSConfirmDialog(
            title = "Unpair ${computer.name}?",
            message = "This phone forgets the computer and stops syncing with it. What was already synced stays on " +
                "this phone. To sync again, pair with a new code.",
            confirmLabel = "Unpair",
            onConfirm = {
                viewModel.unpair(computer.deviceId)
                unpairing = null
            },
            onDismiss = { unpairing = null },
        )
    }

    sendingEverything?.let { computer ->
        OSConfirmDialog(
            title = "Send everything to ${computer.name}?",
            message = "This sends every task, project and tag on this phone, including ones from before it was " +
                "paired with this computer. If this phone still has test data in it, remove that first: it would be " +
                "sent too. Sending twice changes nothing.",
            confirmLabel = "Send everything",
            onConfirm = {
                viewModel.sendEverything(computer)
                sendingEverything = null
            },
            onDismiss = { sendingEverything = null },
        )
    }

    gettingEverything?.let { computer ->
        OSConfirmDialog(
            title = "Get everything from ${computer.name}?",
            message = "This asks the computer to send every task, project and tag it has, including ones this phone " +
                "already has. Nothing is deleted, and what is the same changes nothing. It can take a minute.",
            confirmLabel = "Get everything",
            onConfirm = {
                viewModel.getEverything(computer)
                gettingEverything = null
            },
            onDismiss = { gettingEverything = null },
        )
    }

    // Look for the paired computers when the screen opens or the list of them changes, not while the camera is open.
    val pairedIds = desktops.map { it.deviceId }
    LaunchedEffect(pairedIds, state == PairUiState.Scanning) {
        if (state != PairUiState.Scanning) viewModel.lookFor(desktops)
    }

    Column(modifier = modifier.fillMaxSize().background(colors.surfaceGroup)) {
        OSListHeader(
            title = "Sync (preview)",
            onBack = if (state == PairUiState.Scanning) viewModel::cancel else onNavigateBack,
        )
        if (state == PairUiState.Scanning) {
            ScanPanel(onCode = viewModel::onCode, onCancel = viewModel::cancel)
        } else {
            PairedList(
                desktops = desktops,
                lookups = lookups,
                syncStates = syncStates,
                onSyncNow = viewModel::syncNow,
                onUnpair = { unpairing = it },
                onSendEverything = { sendingEverything = it },
                onGetEverything = { gettingEverything = it },
                snapshotMessage = snapshotMessage,
                onDismissSnapshotMessage = viewModel::dismissSnapshotMessage,
                state = state,
                onScan = scan,
                onLookAgain = { viewModel.lookFor(desktops) },
                onDismiss = viewModel::dismiss,
            )
        }
    }
}

@Composable
private fun ScanPanel(onCode: (String) -> Unit, onCancel: () -> Unit) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    Column(
        modifier = Modifier.fillMaxSize().padding(spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Text(
            text = "Point the camera at the pairing code shown in OS11 on your computer.",
            style = type.body.copy(color = colors.textSecondary),
        )
        QrScanner(
            onCode = onCode,
            modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(OS11Theme.radius.lg)),
        )
        OSButton(onClick = onCancel, variant = OSButtonVariant.Secondary, modifier = Modifier.fillMaxWidth()) {
            Text("Cancel")
        }
    }
}

@Composable
private fun PairedList(
    desktops: List<PairedDesktop>,
    lookups: Map<String, Lookup>,
    syncStates: Map<String, SyncUi>,
    onSyncNow: (PairedDesktop) -> Unit,
    onUnpair: (PairedDesktop) -> Unit,
    onSendEverything: (PairedDesktop) -> Unit,
    onGetEverything: (PairedDesktop) -> Unit,
    snapshotMessage: String?,
    onDismissSnapshotMessage: () -> Unit,
    state: PairUiState,
    onScan: () -> Unit,
    onLookAgain: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item(key = "status") { StatusCard(state = state, onDismiss = onDismiss) }
        if (snapshotMessage != null) {
            item(key = "snapshot_message") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(OS11Theme.radius.lg))
                        .background(colors.surfaceCard)
                        .padding(spacing.s4),
                    verticalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    Text(snapshotMessage, style = type.body.copy(color = colors.textPrimary))
                    OSButton(onClick = onDismissSnapshotMessage, variant = OSButtonVariant.Ghost) { Text("OK") }
                }
            }
        }
        item(key = "paired") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(OS11Theme.radius.lg))
                    .background(colors.surfaceCard)
                    .padding(spacing.s4),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text("Paired computers", style = type.subViewTitle.copy(color = colors.textPrimary))
                if (desktops.isEmpty()) {
                    Text(
                        text = "No computer is paired yet. Open OS11 on your computer, show its pairing code, " +
                            "then scan it here.",
                        style = type.body.copy(color = colors.textSecondary),
                    )
                }
            }
        }
        items(desktops, key = { it.deviceId }) {
            DesktopRow(
                it,
                lookups[it.deviceId],
                syncStates[it.deviceId],
                onSyncNow,
                onUnpair,
                onSendEverything,
                onGetEverything,
            )
        }
        if (desktops.isNotEmpty()) {
            item(key = "look_again") {
                OSButton(onClick = onLookAgain, variant = OSButtonVariant.Ghost) { Text("Look for it again") }
            }
        }
        item(key = "scan") {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
                OSButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) { Text("Scan pairing code") }
                Text(
                    text = "The camera is used only to read this code. Once paired, OS11 syncs by itself on Wi-Fi " +
                        "(never on mobile data). While the app is open it stays connected to your computer, so " +
                        "changes arrive within seconds. When it is closed it syncs every 15 minutes.",
                    style = type.meta.copy(color = colors.textTertiary),
                )
            }
        }
    }
}

@Composable
private fun DesktopRow(
    desktop: PairedDesktop,
    lookup: Lookup?,
    sync: SyncUi?,
    onSyncNow: (PairedDesktop) -> Unit,
    onUnpair: (PairedDesktop) -> Unit,
    onSendEverything: (PairedDesktop) -> Unit,
    onGetEverything: (PairedDesktop) -> Unit,
) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OS11Theme.radius.lg))
            .background(colors.surfaceCard)
            .padding(spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        Text(desktop.name, style = type.bodyLarge.copy(color = colors.textPrimary))
        Text(
            text = "${desktop.host}:${desktop.port}",
            style = type.meta.copy(color = colors.textSecondary),
        )
        val lastSyncedMs = desktop.lastConnectedAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
        val now = System.currentTimeMillis()
        val result = (sync as? SyncUi.Done)?.attempt.visibleResult(now)
        val failed = result != null && result !is SyncResult.Synced
        if (sync == SyncUi.Connected) {
            // what the network search found says nothing more once there is a connection
            Text(SyncMessages.CONNECTED, style = type.meta.copy(color = colors.success))
        } else {
            Text(
                text = SyncMessages.statusLine(lastSyncedMs, now, sync == SyncUi.Running, result),
                style = type.meta.copy(color = if (failed) colors.danger else colors.textSecondary),
            )
            Text(
                text = lookupText(lookup),
                style = type.meta.copy(color = if (lookup is Lookup.Found) colors.success else colors.textTertiary),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            OSButton(onClick = { onSyncNow(desktop) }, enabled = sync != SyncUi.Running) { Text("Sync now") }
            OSButton(onClick = { onUnpair(desktop) }, variant = OSButtonVariant.Ghost) { Text("Unpair") }
        }
        OSButton(onClick = { onSendEverything(desktop) }, variant = OSButtonVariant.Ghost) { Text("Send everything") }
        OSButton(onClick = { onGetEverything(desktop) }, variant = OSButtonVariant.Ghost) {
            Text("Get everything from the computer")
        }
    }
}

private fun lookupText(lookup: Lookup?): String = when (lookup) {
    null, Lookup.Searching -> "Looking for it on the network..."
    is Lookup.Found -> "Found on the network at ${lookup.host}:${lookup.port}"
    is Lookup.NotFound -> "Not found on the network. Will try ${lookup.savedHost}:${lookup.savedPort}"
}

@Composable
private fun StatusCard(state: PairUiState, onDismiss: () -> Unit) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    when (state) {
        PairUiState.Idle, PairUiState.Scanning -> Unit
        PairUiState.Pairing -> Box(
            modifier = Modifier.fillMaxWidth().clip(
                RoundedCornerShape(OS11Theme.radius.lg),
            ).background(colors.surfaceCard)
                .padding(spacing.s4),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.s2), horizontalAlignment = Alignment.Start) {
                CircularProgressIndicator(color = colors.accent)
                Text("Pairing with your computer...", style = type.body.copy(color = colors.textPrimary))
            }
        }
        is PairUiState.Done -> Message(
            text = "Paired with ${state.desktopName}.",
            color = colors.success,
            onDismiss = onDismiss,
        )
        is PairUiState.Problem -> Message(text = state.message, color = colors.danger, onDismiss = onDismiss)
    }
}

@Composable
private fun Message(text: String, color: androidx.compose.ui.graphics.Color, onDismiss: () -> Unit) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OS11Theme.radius.lg))
            .background(colors.surfaceCard)
            .padding(spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Text(text, style = type.body.copy(color = color))
        OSButton(onClick = onDismiss, variant = OSButtonVariant.Ghost) { Text("OK") }
    }
}
