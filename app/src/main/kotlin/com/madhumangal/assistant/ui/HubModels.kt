/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.madhumangal.assistant.AndroidShizukuEnvironment
import com.madhumangal.assistant.AssistantSlot
import com.madhumangal.assistant.AssistantSlotRepository
import com.madhumangal.assistant.AssistantTier
import com.madhumangal.assistant.CompanionAppStatus
import com.madhumangal.assistant.DefaultAssistantStatusResolver
import com.madhumangal.assistant.EcosystemDirectory
import com.madhumangal.assistant.ExternalAssistantRegistry
import com.madhumangal.assistant.MadhuAccessibilityService
import com.madhumangal.assistant.PluginDiscoveryRegistry
import com.madhumangal.assistant.ShizukuAssistantBridge
import com.madhumangal.assistant.ShizukuAvailabilityResolver
import com.madhumangal.assistant.ShizukuAvailabilityState
import com.madhumangal.assistant.ShizukuBridgeOutcome
import com.madhumangal.assistant.VoiceEngineRouter
import com.madhumangal.assistant.VoiceRouteStatus
import dev.madhu.contract.PluginMetadataContract

data class HubSnapshot(
    val isDefaultAssistant: Boolean,
    val accessibilityGranted: Boolean,
    val accessibilityActive: Boolean,
    val shizukuState: ShizukuAvailabilityState,
    val pinnedSlots: List<AssistantSlot>,
    val discoveredTier1: List<AssistantSlot>,
    val discoveredPlugins: List<PluginMetadataContract.PluginDescriptor>,
    val companionStatuses: List<CompanionAppStatus>,
    val voiceRoute: VoiceRouteStatus,
    val attachScreenEnabled: Boolean,
    val shizukuScreencapEnabled: Boolean,
)

fun loadHubSnapshot(
    context: Context,
    repository: AssistantSlotRepository,
    voiceRouter: VoiceEngineRouter,
): HubSnapshot {
    val plugins = PluginDiscoveryRegistry.discoverAll(context)
    val voicePackages = voiceRouter.resolveInstalledVoicePackages(context)
    // Read-only Shizuku 4-state check: resolveState() never prompts or emits toasts.
    val shizukuState = ShizukuAvailabilityResolver(AndroidShizukuEnvironment(context)).resolveState()
    return HubSnapshot(
        isDefaultAssistant = DefaultAssistantStatusResolver.isDefaultDigitalAssistant(context),
        accessibilityGranted = MadhuAccessibilityService.isAccessibilityPermissionGranted(context),
        accessibilityActive = MadhuAccessibilityService.isServiceActive(),
        shizukuState = shizukuState,
        pinnedSlots = repository.loadSlots(),
        discoveredTier1 = ExternalAssistantRegistry.discoverTier1Assistants(context),
        discoveredPlugins = plugins,
        companionStatuses = EcosystemDirectory.inspectCompanions(context, plugins),
        voiceRoute = voiceRouter.resolveRoute(voicePackages),
        attachScreenEnabled = repository.isAttachScreenEnabled(),
        shizukuScreencapEnabled = repository.isShizukuScreencapFallbackEnabled(),
    )
}

fun ShizukuAvailabilityState.humanLabel(): String = when (this) {
    ShizukuAvailabilityState.INSTALLED_ALIVE_GRANTED -> "Shizuku Ready"
    ShizukuAvailabilityState.INSTALLED_ALIVE_UNGRANTED -> "Shizuku Grant Needed"
    ShizukuAvailabilityState.INSTALLED_STOPPED -> "Shizuku Stopped"
    ShizukuAvailabilityState.NOT_INSTALLED -> "Shizuku Not Installed"
}

fun launchAssistantSlot(context: Context, slot: AssistantSlot) {
    if (slot.tier == AssistantTier.TIER3_SHIZUKU_BRIDGE) {
        when (val outcome = ShizukuAssistantBridge.forContext(context).launchTier3Slot(slot)) {
            is ShizukuBridgeOutcome.Launched ->
                Toast.makeText(context, "Ran ${outcome.command}", Toast.LENGTH_SHORT).show()
            ShizukuBridgeOutcome.Unavailable ->
                Toast.makeText(context, "Shizuku / Shizuku-Next / Porter not running", Toast.LENGTH_SHORT).show()
            ShizukuBridgeOutcome.PermissionRequested ->
                Toast.makeText(context, "Grant Shizuku permission and tap again", Toast.LENGTH_SHORT).show()
            is ShizukuBridgeOutcome.Stopped, is ShizukuBridgeOutcome.NotInstalled -> Unit
            is ShizukuBridgeOutcome.Failed ->
                Toast.makeText(context, outcome.reason, Toast.LENGTH_SHORT).show()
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

@Composable
fun AppIconThumbnail(
    packageName: String,
    fallbackLabel: String,
    size: Dp = 36.dp,
) {
    val context = LocalContext.current
    val bitmap: ImageBitmap? = remember(packageName) {
        runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawable.toBitmap(width = 96, height = 96).asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = fallbackLabel,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp)),
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
        ) {
            Text(
                text = fallbackLabel.take(1).uppercase(),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
            )
        }
    }
}

@Composable
fun StatusPillChip(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        modifier = modifier,
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun DockSlotCard(
    slot: AssistantSlot,
    isPinned: Boolean,
    onRun: () -> Unit,
    onToggleAttach: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconThumbnail(packageName = slot.packageName, fallbackLabel = slot.displayName)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = slot.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${slot.tier.shortBadge} • ${slot.launchAction.humanLabel()}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isPinned && slot.tier != AssistantTier.TIER3_SHIZUKU_BRIDGE) {
                FilterChip(
                    selected = slot.attachScreenDefault,
                    onClick = onToggleAttach,
                    label = { Text(if (slot.attachScreenDefault) "Screen ON" else "Screen OFF", fontSize = 10.sp) },
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            FilledTonalButton(onClick = onRun) {
                Text("Run", fontSize = 12.sp)
            }
        }
    }
}
