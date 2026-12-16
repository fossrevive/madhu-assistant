/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.madhumangal.assistant.AssistantSlotRepository
import com.madhumangal.assistant.ScreenReadEscalationCoordinator
import com.madhumangal.assistant.SuggestionsBoxSection
import dev.madhu.contract.CallerAuthSpec
import dev.madhu.contract.ScreenQrContract

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsFeedbackTabScreen(
    snapshot: HubSnapshot,
    repository: AssistantSlotRepository,
    themeMode: AssistantThemeMode = AssistantThemeMode.MATERIAL_YOU,
    onSelectTheme: (AssistantThemeMode) -> Unit = {},
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Appearance Theme (Auto, Light, Dark, AMOLED, Material You)
        ElevatedCard(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Appearance & Overlay Theme",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AssistantThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = themeMode == mode,
                            onClick = { onSelectTheme(mode) },
                            label = { Text(mode.label) },
                        )
                    }
                }
            }
        }
        // Protected-Screen Opt-In Accessibility
        ElevatedCard(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Screen Reader Fallback (Opt-In • Off by Default)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = when {
                        snapshot.accessibilityGranted && snapshot.accessibilityActive ->
                            "Opt-in Screen Reader active. Triggered ONLY on your explicit screen-read command when standard Assistant capture fails — reads visible window text or a single frame, with zero background tracking."
                        snapshot.accessibilityGranted ->
                            "Opt-in Screen Reader permission granted (service connecting...). Used only on your command when standard Assistant capture fails."
                        else ->
                            "OFF by default (opt-in). Enable only if you want on-demand reading of visible window text or protected screens when standard Assistant capture fails. Zero background monitoring and zero internet."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(ScreenReadEscalationCoordinator.buildAccessibilitySettingsIntent())
                        }.onFailure {
                            Toast.makeText(context, "Open Settings -> Accessibility -> Madhu Screen Reader", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (snapshot.accessibilityGranted) {
                            "Review Opt-In Screen Reader"
                        } else {
                            "Enable Opt-In Screen Reader"
                        },
                    )
                }
            }
        }

        // Handoff & Shizuku Preferences
        ElevatedCard(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Screen Handoff & Bridge",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Attach Screen on handoff", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Shares screenshot via FileProvider or in-RAM openPipeHelper",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = snapshot.attachScreenEnabled,
                        onCheckedChange = {
                            repository.setAttachScreenEnabled(it)
                            onRefresh()
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Optional Shizuku screencap fallback", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Status: ${snapshot.shizukuState.humanLabel()} • Tier 1/2 never prompt Shizuku",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = snapshot.shizukuScreencapEnabled,
                        onCheckedChange = {
                            repository.setShizukuScreencapFallbackEnabled(it)
                            onRefresh()
                        },
                    )
                }
            }
        }

        // CallerAuthSpec & Zero-Internet Privacy Summary
        ElevatedCard(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Offline Privacy & IPC Security",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "• Zero INTERNET permission and zero bundled models.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "• CallerAuthSpec v${CallerAuthSpec.CONTRACT_VERSION}: verifies Binder UID + ${CallerAuthSpec.DIGEST_ALGORITHM} signing certificates (signature lock-in=${CallerAuthSpec.REQUIRES_SIGNATURE_PROTECTION_LEVEL}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "• ScreenQrContract v${ScreenQrContract.CONTRACT_VERSION}: streams PNG frames via in-RAM ContentProvider.openPipeHelper without touching storage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SuggestionsBoxSection()
    }
}
