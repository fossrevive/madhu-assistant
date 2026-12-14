/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddTier2SlotDialog(
    discoveredTargets: List<AssistantSlot>,
    onDismiss: () -> Unit,
    onSave: (AssistantSlot) -> Unit,
) {
    var displayName by remember { mutableStateOf("") }
    var packageName by remember { mutableStateOf("") }
    var componentName by remember { mutableStateOf("") }
    var selectedAction by remember { mutableStateOf(SlotLaunchAction.EXPORTED_ACTIVITY) }
    var attachScreenDefault by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Tier 2 Exported Target") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Zero privilege startActivity / ACTION_SEND slot (never uses Shizuku).",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (discoveredTargets.isNotEmpty()) {
                    Text("Quick Pick Installed App", fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        discoveredTargets.take(8).forEach { target ->
                            FilterChip(
                                selected = packageName == target.packageName && componentName == target.componentName,
                                onClick = {
                                    displayName = target.displayName
                                    packageName = target.packageName
                                    componentName = target.componentName
                                    attachScreenDefault = target.supportsImageShare
                                },
                                label = { Text(target.displayName, fontSize = 11.sp) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Slot Name (e.g. Translator)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it; errorMsg = null },
                    label = { Text("Package (e.g. dev.davidv.translator)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = componentName,
                    onValueChange = { componentName = it; errorMsg = null },
                    label = { Text("Activity class (optional, e.g. .MainActivity)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        SlotLaunchAction.EXPORTED_ACTIVITY to "Activity",
                        SlotLaunchAction.SEND_IMAGE to "Share Image",
                        SlotLaunchAction.PROCESS_TEXT to "Process Text",
                    ).forEach { (action, label) ->
                        FilterChip(
                            selected = selectedAction == action,
                            onClick = { selectedAction = action },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Attach screen by default", fontSize = 12.sp)
                    Switch(checked = attachScreenDefault, onCheckedChange = { attachScreenDefault = it })
                }
                errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val built = runCatching {
                    ExternalAssistantRegistry.buildTier2Slot(
                        displayName = displayName,
                        packageName = packageName,
                        componentName = componentName,
                        launchAction = selectedAction,
                        attachScreenDefault = attachScreenDefault,
                    )
                }
                built.onSuccess(onSave).onFailure { errorMsg = it.message ?: "Invalid Tier 2 target" }
            }) {
                Text("Pin Slot")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddTier3ShizukuDialog(
    discoveredTiles: List<DiscoveredQuickTile>,
    onDismiss: () -> Unit,
    onSave: (AssistantSlot) -> Unit,
) {
    var displayName by remember { mutableStateOf("") }
    var componentInput by remember { mutableStateOf("") }
    var isQsTile by remember { mutableStateOf(true) }

    val validation = remember(componentInput, isQsTile) {
        runCatching {
            if (isQsTile) {
                ShizukuCommandFormatter.buildClickTileCommandString(componentInput)
            } else {
                ShizukuCommandFormatter.buildAmStartCommandString(componentInput)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Tier 3 Shizuku Target") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "On-demand only (Shizuku / Shizuku-Next / Porter). Tier 1 & 2 never prompt Shizuku.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        isQsTile = true
                        val firstTile = discoveredTiles.firstOrNull()
                        if (firstTile != null) {
                            displayName = "${firstTile.displayName} Tile"
                            componentInput = firstTile.componentString()
                        } else {
                            displayName = "Quick Settings Assistant"
                            componentInput = "com.example.assistant/.AssistTileService"
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Preset: Quick Settings Tile Trigger")
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = isQsTile,
                        onClick = { isQsTile = true },
                        label = { Text("QS Tile (click-tile)", fontSize = 11.sp) },
                    )
                    FilterChip(
                        selected = !isQsTile,
                        onClick = { isQsTile = false },
                        label = { Text("Activity (am start -n)", fontSize = 11.sp) },
                    )
                }
                if (isQsTile && discoveredTiles.isNotEmpty()) {
                    Text("Discovered QS Tiles", fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        discoveredTiles.take(6).forEach { tile ->
                            FilterChip(
                                selected = componentInput == tile.componentString(),
                                onClick = {
                                    displayName = tile.displayName
                                    componentInput = tile.componentString()
                                },
                                label = { Text(tile.displayName, fontSize = 11.sp) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Slot Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = componentInput,
                    onValueChange = { componentInput = it },
                    label = {
                        Text(if (isQsTile) "Component (<pkg>/<TileService>)" else "Component (<pkg>/<Activity>)")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                validation.fold(
                    onSuccess = { cmd ->
                        Text("Command: $cmd", fontSize = 11.sp, color = MaterialTheme.colorScheme.tertiary)
                    },
                    onFailure = { err ->
                        if (componentInput.isNotBlank()) {
                            Text(err.message ?: "Invalid component", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                        }
                    },
                )
            }
        },
        confirmButton = {
            Button(
                enabled = validation.isSuccess,
                onClick = {
                    runCatching {
                        ExternalAssistantRegistry.buildTier3Slot(
                            displayName = displayName,
                            component = componentInput,
                            isQsTile = isQsTile,
                        )
                    }.onSuccess(onSave)
                },
            ) {
                Text("Pin Tier 3")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
