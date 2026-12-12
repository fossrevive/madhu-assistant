/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SlotManagerSection() {
    val context = LocalContext.current
    val repository = remember { AssistantSlotRepository(SharedPrefsSlotStorage(context)) }
    var pinnedSlots by remember { mutableStateOf(repository.loadSlots()) }
    var discoveredTier1 by remember { mutableStateOf(ExternalAssistantRegistry.discoverTier1Assistants(context)) }
    var attachScreen by remember { mutableStateOf(repository.isAttachScreenEnabled()) }
    var shizukuScreencap by remember { mutableStateOf(repository.isShizukuScreencapFallbackEnabled()) }
    var showTier2Dialog by remember { mutableStateOf(false) }
    var showTier3Dialog by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0F141C),
        border = BorderStroke(1.dp, Color(0xFF222F3E)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Multi-Assistant Hub Slots", fontWeight = FontWeight.Bold, color = Color(0xFFF8FAFC))
                OutlinedButton(onClick = {
                    discoveredTier1 = ExternalAssistantRegistry.discoverTier1Assistants(context)
                    pinnedSlots = repository.loadSlots()
                }) {
                    Text("Rescan", fontSize = 11.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Attach Screen on handoff (FileProvider / Pipe)", fontSize = 12.sp, color = Color(0xFFE2E8F0))
                Switch(
                    checked = attachScreen,
                    onCheckedChange = {
                        attachScreen = it
                        repository.setAttachScreenEnabled(it)
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Optional Shizuku screencap fallback", fontSize = 12.sp, color = Color(0xFFE2E8F0))
                Switch(
                    checked = shizukuScreencap,
                    onCheckedChange = {
                        shizukuScreencap = it
                        repository.setShizukuScreencapFallbackEnabled(it)
                    },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { showTier2Dialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFA78BFA)),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("+ Tier 2 Target", color = Color(0xFF07090E), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { showTier3Dialog = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("+ Tier 3 Shizuku", fontSize = 12.sp)
                }
            }

            Text("Pinned Quick Slots (${pinnedSlots.size})", fontWeight = FontWeight.SemiBold, color = Color(0xFFA78BFA), fontSize = 13.sp)
            if (pinnedSlots.isEmpty()) {
                Text(
                    "No pinned slots yet. Pin a discovered Tier 1 assistant below or add a Tier 2 / Tier 3 target.",
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8),
                )
            } else {
                pinnedSlots.forEach { slot ->
                    PinnedSlotRow(
                        slot = slot,
                        onLaunch = { launchSlotFromSettings(context, slot) },
                        onToggleAttach = {
                            pinnedSlots = repository.upsertSlot(slot.copy(attachScreenDefault = !slot.attachScreenDefault))
                        },
                        onRemove = {
                            pinnedSlots = repository.removeSlot(slot.id)
                        },
                    )
                }
            }

            Text("Discovered Tier 1 Assistants (${discoveredTier1.size})", fontWeight = FontWeight.SemiBold, color = Color(0xFF38BDF8), fontSize = 13.sp)
            if (discoveredTier1.isEmpty()) {
                Text(
                    "No external ASSIST / VOICE_COMMAND / SEND targets found.",
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8),
                )
            } else {
                val pinnedIds = pinnedSlots.map { it.id }.toSet()
                discoveredTier1.forEach { candidate ->
                    val isPinned = candidate.id in pinnedIds
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(candidate.displayName, fontSize = 12.sp, color = Color(0xFFE2E8F0), fontWeight = FontWeight.Medium)
                            Text(
                                "${candidate.packageName} • ${candidate.launchAction.name}",
                                fontSize = 10.sp,
                                color = Color(0xFF94A3B8),
                            )
                        }
                        Row {
                            TextButton(onClick = { launchSlotFromSettings(context, candidate) }) {
                                Text("Test", fontSize = 11.sp)
                            }
                            TextButton(onClick = {
                                pinnedSlots = if (isPinned) {
                                    repository.removeSlot(candidate.id)
                                } else {
                                    repository.upsertSlot(candidate.copy(pinned = true))
                                }
                            }) {
                                Text(if (isPinned) "Unpin" else "Pin", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTier2Dialog) {
        val tier2Candidates = remember { ExternalAssistantRegistry.discoverTier2ExportedTargets(context) }
        AddTier2SlotDialog(
            discoveredTargets = tier2Candidates,
            onDismiss = { showTier2Dialog = false },
            onSave = { slot ->
                pinnedSlots = repository.upsertSlot(slot)
                showTier2Dialog = false
            },
        )
    }

    if (showTier3Dialog) {
        val tiles = remember { ExternalAssistantRegistry.discoverQuickSettingsTiles(context) }
        AddTier3ShizukuDialog(
            discoveredTiles = tiles,
            onDismiss = { showTier3Dialog = false },
            onSave = { slot ->
                pinnedSlots = repository.upsertSlot(slot)
                showTier3Dialog = false
            },
        )
    }
}

@Composable
private fun PinnedSlotRow(
    slot: AssistantSlot,
    onLaunch: () -> Unit,
    onToggleAttach: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFF141B26),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(slot.displayName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFF8FAFC))
                Text(
                    "${slot.tier.name} • ${slot.normalizedComponent()}",
                    fontSize = 10.sp,
                    color = Color(0xFF94A3B8),
                )
            }
            Row {
                if (slot.tier != AssistantTier.TIER3_SHIZUKU_BRIDGE) {
                    TextButton(onClick = onToggleAttach) {
                        Text(if (slot.attachScreenDefault) "Screen:ON" else "Screen:OFF", fontSize = 10.sp)
                    }
                }
                TextButton(onClick = onLaunch) { Text("Run", fontSize = 11.sp) }
                TextButton(onClick = onRemove) { Text("Del", fontSize = 11.sp, color = Color(0xFFF87171)) }
            }
        }
    }
}

private fun launchSlotFromSettings(context: Context, slot: AssistantSlot) {
    if (slot.tier == AssistantTier.TIER3_SHIZUKU_BRIDGE) {
        when (val outcome = ShizukuAssistantBridge.forContext(context).launchTier3Slot(slot)) {
            is ShizukuBridgeOutcome.Launched -> Toast.makeText(context, "Ran ${outcome.command}", Toast.LENGTH_SHORT).show()
            ShizukuBridgeOutcome.Unavailable -> Toast.makeText(context, "Shizuku / Shizuku-Next / Porter not running", Toast.LENGTH_SHORT).show()
            ShizukuBridgeOutcome.PermissionRequested -> Toast.makeText(context, "Grant Shizuku permission and tap again", Toast.LENGTH_SHORT).show()
            is ShizukuBridgeOutcome.Stopped, is ShizukuBridgeOutcome.NotInstalled -> Unit // Toast already emitted by ShizukuAvailabilityResolver
            is ShizukuBridgeOutcome.Failed -> Toast.makeText(context, outcome.reason, Toast.LENGTH_SHORT).show()
        }
        return
    }
    val intent = ExternalAssistantRegistry.buildLaunchIntent(context, slot, attachScreen = false)
    if (intent == null) {
        Toast.makeText(context, "Cannot build launch intent for ${slot.displayName}", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Unable to launch ${slot.displayName}", Toast.LENGTH_SHORT).show()
    }
}
