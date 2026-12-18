/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant.ui

import android.Manifest
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.madhumangal.assistant.AssistantProxyActivity
import com.madhumangal.assistant.AssistantSlot
import com.madhumangal.assistant.BuildConfig
import com.madhumangal.assistant.DefaultAssistantStatusResolver
import com.madhumangal.assistant.EcosystemDirectory
import com.madhumangal.assistant.ScreenShareHandoff
import com.madhumangal.assistant.VoiceCaptureClient
import com.madhumangal.assistant.VoiceCaptureEvent

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HubTabScreen(
    snapshot: HubSnapshot,
    onToggleAttachForSlot: (AssistantSlot) -> Unit,
    onOpenSlotsTab: () -> Unit,
) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    var showOverlayPreview by remember { mutableStateOf(false) }
    var voiceStatus by remember { mutableStateOf("Tap Voice Test to check ${snapshot.voiceRoute.displayLabel()}") }
    var voiceTranscript by remember { mutableStateOf<String?>(null) }
    var isVoiceListening by remember { mutableStateOf(false) }

    val voiceClient = remember(context) {
        VoiceCaptureClient(context) { event ->
            when (event) {
                is VoiceCaptureEvent.Listening -> {
                    isVoiceListening = true
                    voiceStatus = event.routeLabel
                }
                is VoiceCaptureEvent.Partial -> voiceTranscript = event.transcript
                is VoiceCaptureEvent.Final -> {
                    isVoiceListening = false
                    voiceTranscript = event.transcript
                    voiceStatus = "Captured via ${event.routeLabel}"
                }
                is VoiceCaptureEvent.PermissionNeeded -> {
                    isVoiceListening = false
                    voiceStatus = event.message
                }
                is VoiceCaptureEvent.Failed -> {
                    isVoiceListening = false
                    voiceStatus = event.message
                }
                VoiceCaptureEvent.Idle -> {
                    isVoiceListening = false
                    if (voiceTranscript == null) {
                        voiceStatus = "Voice capture idle"
                    }
                }
            }
        }
    }

    DisposableEffect(voiceClient) {
        onDispose { voiceClient.release() }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            voiceClient.startListening()
        } else {
            voiceStatus = "Microphone permission denied."
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Readiness Banner
        ElevatedCard(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Madhu Assistant Manager",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} • Zero bundled models",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusPillChip(
                        label = if (snapshot.isDefaultAssistant) "Active Default" else "Not Default",
                        containerColor = when {
                            snapshot.isDefaultAssistant && dark -> HubStatusColors.activeBgDark
                            snapshot.isDefaultAssistant -> HubStatusColors.activeBgLight
                            dark -> HubStatusColors.warnBgDark
                            else -> HubStatusColors.warnBgLight
                        },
                        contentColor = when {
                            snapshot.isDefaultAssistant && dark -> HubStatusColors.activeFgDark
                            snapshot.isDefaultAssistant -> HubStatusColors.activeFgLight
                            dark -> HubStatusColors.warnFgDark
                            else -> HubStatusColors.warnFgLight
                        },
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusPillChip(
                        label = "Voice: ${snapshot.voiceRoute.displayLabel()}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    StatusPillChip(
                        label = snapshot.shizukuState.humanLabel(),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(DefaultAssistantStatusResolver.buildDefaultAssistantSettingsIntent(context))
                            }.onFailure {
                                Toast.makeText(context, "Open Settings -> Default Digital Assistant", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (snapshot.isDefaultAssistant) "Assistant Settings" else "Set Default")
                    }
                    FilledTonalButton(
                        onClick = { showOverlayPreview = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Overlay Preview")
                    }
                }
            }
        }

        // Quick Pinned Assistants Dock
        ElevatedCard(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (snapshot.pinnedSlots.isNotEmpty()) {
                            "Pinned Assistants (${snapshot.pinnedSlots.size})"
                        } else {
                            "Quick Assistants Dock"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(onClick = onOpenSlotsTab) {
                        Text("Manage")
                    }
                }

                val dockSlots = snapshot.pinnedSlots.ifEmpty { snapshot.discoveredTier1.take(4) }
                if (dockSlots.isEmpty()) {
                    Text(
                        text = "No external assistants or plugins detected yet. Open Slots & Plugins to add Tier 2 or Shizuku targets.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    dockSlots.forEach { slot ->
                        DockSlotCard(
                            slot = slot,
                            isPinned = snapshot.pinnedSlots.any { it.id == slot.id },
                            onRun = { launchAssistantSlot(context, slot) },
                            onToggleAttach = { onToggleAttachForSlot(slot) },
                        )
                    }
                }
            }
        }

        // Quick Ecosystem Actions
        ElevatedCard(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Quick Ecosystem Actions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = {
                            val qrPkg = EcosystemDirectory.resolvePreferredQrPackage(context)
                            val qrIntent = ScreenShareHandoff.buildQrScanIntent(pipeUri = null, targetPackage = qrPkg)
                            runCatching {
                                context.startActivity(qrIntent)
                            }.onFailure {
                                Toast.makeText(context, "Install Madhu QR for screen QR scan", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Scan Screen QR", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            if (voiceClient.hasRecordAudioPermission()) {
                                voiceClient.startListening()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (isVoiceListening) "Stop Mic" else "Voice Test")
                    }
                }
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            Intent(context, AssistantProxyActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Launch Proxy Chooser Sheet")
                }
                Text(
                    text = voiceStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                voiceTranscript?.let { text ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Transcript: $text",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }
    }

    if (showOverlayPreview) {
        val previewSlots = snapshot.pinnedSlots.ifEmpty { snapshot.discoveredTier1.take(4) }
        ModalBottomSheet(onDismissRequest = { showOverlayPreview = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Overlay Sheet Preview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    StatusPillChip(
                        label = snapshot.voiceRoute.displayLabel(),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    "Same-screen overlay shows Voice Listen, Copy Text, Screen QR, and your pinned assistants.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                previewSlots.forEach { slot ->
                    DockSlotCard(
                        slot = slot,
                        isPinned = true,
                        onRun = {
                            showOverlayPreview = false
                            launchAssistantSlot(context, slot)
                        },
                        onToggleAttach = { onToggleAttachForSlot(slot) },
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}
