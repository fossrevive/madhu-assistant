/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.madhumangal.assistant.AssistantSlot
import com.madhumangal.assistant.AssistantTier
import com.madhumangal.assistant.CompanionAppStatus

@Composable
internal fun PinnedSlotManageRow(
    slot: AssistantSlot,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleAttach: () -> Unit,
    onLaunch: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconThumbnail(slot.packageName, slot.displayName)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(slot.displayName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${slot.tier.shortBadge} • ${slot.normalizedComponent()}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusPillChip(
                    label = slot.tier.shortBadge,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onMoveUp, enabled = canMoveUp) { Text("Up", fontSize = 11.sp) }
                TextButton(onClick = onMoveDown, enabled = canMoveDown) { Text("Down", fontSize = 11.sp) }
                if (slot.tier != AssistantTier.TIER3_SHIZUKU_BRIDGE) {
                    TextButton(onClick = onToggleAttach) {
                        Text(if (slot.attachScreenDefault) "Screen:ON" else "Screen:OFF", fontSize = 11.sp)
                    }
                }
                TextButton(onClick = onLaunch) { Text("Run", fontSize = 11.sp) }
                TextButton(onClick = onRemove) {
                    Text("Del", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
internal fun CompanionPluginCard(
    status: CompanionAppStatus,
    dark: Boolean,
    onLaunch: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconThumbnail(
                packageName = status.installedPackage ?: status.spec.candidatePackages.first(),
                fallbackLabel = status.spec.displayName,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(status.spec.displayName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    StatusPillChip(
                        label = if (status.isInstalled) {
                            "Connected${status.variantLabel?.let { " • $it" }.orEmpty()}"
                        } else {
                            "Not Installed"
                        },
                        containerColor = when {
                            status.isInstalled && dark -> HubStatusColors.activeBgDark
                            status.isInstalled -> HubStatusColors.activeBgLight
                            else -> MaterialTheme.colorScheme.surface
                        },
                        contentColor = when {
                            status.isInstalled && dark -> HubStatusColors.activeFgDark
                            status.isInstalled -> HubStatusColors.activeFgLight
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Text(
                    text = status.installedPackage ?: status.spec.description,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (status.isInstalled) {
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(onClick = onLaunch) {
                    Text("Open", fontSize = 12.sp)
                }
            }
        }
    }
}
