/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant.ui

import android.widget.Toast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.sp
import com.madhumangal.assistant.AddTier2SlotDialog
import com.madhumangal.assistant.AddTier3ShizukuDialog
import com.madhumangal.assistant.AssistantSlotRepository
import com.madhumangal.assistant.EcosystemDirectory
import com.madhumangal.assistant.ExternalAssistantRegistry

@Composable
fun SlotsPluginsTabScreen(
    snapshot: HubSnapshot,
    repository: AssistantSlotRepository,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    var showTier2Dialog by remember { mutableStateOf(false) }
    var showTier3Dialog by remember { mutableStateOf(false) }

    val companionPackages = remember(snapshot.companionStatuses) {
        snapshot.companionStatuses.mapNotNull { it.installedPackage }.toSet()
    }
    val thirdPartyPlugins = remember(snapshot.discoveredPlugins, companionPackages) {
        snapshot.discoveredPlugins.filterNot { it.packageName in companionPackages }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Pinned Slot Manager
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
                        text = "Pinned Assistant Slots (${snapshot.pinnedSlots.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedButton(onClick = onRefresh) {
                        Text("Rescan", fontSize = 12.sp)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { showTier2Dialog = true }, modifier = Modifier.weight(1f)) {
                        Text("+ Tier 2 Target", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { showTier3Dialog = true }, modifier = Modifier.weight(1f)) {
                        Text("+ Tier 3 Shizuku", fontSize = 12.sp)
                    }
                }

                if (snapshot.pinnedSlots.isEmpty()) {
                    Text(
                        text = "No pinned slots yet. Pin a discovered assistant below or add a Tier 2 / Tier 3 target.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    snapshot.pinnedSlots.forEach { slot ->
                        val sameTier = snapshot.pinnedSlots.filter { it.tier == slot.tier }
                        val idxInTier = sameTier.indexOfFirst { it.id == slot.id }
                        PinnedSlotManageRow(
                            slot = slot,
                            canMoveUp = idxInTier > 0,
                            canMoveDown = idxInTier in 0 until sameTier.lastIndex,
                            onMoveUp = {
                                repository.moveSlot(slot.id, moveUp = true)
                                onRefresh()
                            },
                            onMoveDown = {
                                repository.moveSlot(slot.id, moveUp = false)
                                onRefresh()
                            },
                            onToggleAttach = {
                                repository.upsertSlot(slot.copy(attachScreenDefault = !slot.attachScreenDefault))
                                onRefresh()
                            },
                            onLaunch = { launchAssistantSlot(context, slot) },
                            onRemove = {
                                repository.removeSlot(slot.id)
                                onRefresh()
                            },
                        )
                    }
                }
            }
        }

        // Discovered Tier 1 Assistants
        ElevatedCard(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Discovered Assistants & Tools (${snapshot.discoveredTier1.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (snapshot.discoveredTier1.isEmpty()) {
                    Text(
                        text = "No external ASSIST / VOICE_COMMAND / SEND targets found.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val pinnedIds = snapshot.pinnedSlots.map { it.id }.toSet()
                    snapshot.discoveredTier1.forEach { candidate ->
                        val isPinned = candidate.id in pinnedIds
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AppIconThumbnail(candidate.packageName, candidate.displayName)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        candidate.displayName,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${candidate.launchAction.humanLabel()} • ${candidate.packageName}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                TextButton(onClick = { launchAssistantSlot(context, candidate) }) {
                                    Text("Test", fontSize = 12.sp)
                                }
                                TextButton(onClick = {
                                    if (isPinned) {
                                        repository.removeSlot(candidate.id)
                                    } else {
                                        repository.upsertSlot(candidate.copy(pinned = true))
                                    }
                                    onRefresh()
                                }) {
                                    Text(if (isPinned) "Unpin" else "Pin", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // FOSSRevive Modular Plugins Directory
        ElevatedCard(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "FOSSRevive Modular Plugins",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Zero-PR companion ecosystem status across Release, Beta, and Dev installs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                snapshot.companionStatuses.forEach { companion ->
                    CompanionPluginCard(
                        status = companion,
                        dark = dark,
                        onLaunch = {
                            val launchIntent = EcosystemDirectory.buildLaunchIntent(context, companion)
                            if (launchIntent == null) {
                                Toast.makeText(
                                    context,
                                    "${companion.spec.displayName} is ready in background IPC",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                runCatching { context.startActivity(launchIntent) }.onFailure {
                                    Toast.makeText(context, "Unable to open ${companion.spec.displayName}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    )
                }

                if (thirdPartyPlugins.isNotEmpty()) {
                    Text(
                        text = "Third-Party Contract Plugins (${thirdPartyPlugins.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    thirdPartyPlugins.forEach { plugin ->
                        Text(
                            text = "${plugin.displayName} (${plugin.capability.key}) • ${plugin.packageName}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                repository.upsertSlot(slot)
                showTier2Dialog = false
                onRefresh()
            },
        )
    }

    if (showTier3Dialog) {
        val tiles = remember { ExternalAssistantRegistry.discoverQuickSettingsTiles(context) }
        AddTier3ShizukuDialog(
            discoveredTiles = tiles,
            onDismiss = { showTier3Dialog = false },
            onSave = { slot ->
                repository.upsertSlot(slot)
                showTier3Dialog = false
                onRefresh()
            },
        )
    }
}
