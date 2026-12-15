/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import dev.madhu.contract.EcosystemPackages
import dev.madhu.contract.PluginMetadataContract

data class KnownAssistantInfo(
    val badge: String,
    val defaultPriority: Int,
    val prefersScreenShare: Boolean = false,
)

/**
 * Discovers, normalizes, prioritizes, and builds launch Intents for Tier 1 (native assist/share),
 * Tier 2 (exported activity / ACTION_SEND targets), and Tier 3 (Shizuku QS tile / am start) slots.
 * Strictly excludes madhu-assistant itself while preserving sibling apps (madhu-qr, madhumangal).
 */
object ExternalAssistantRegistry {

    private const val ACTION_ASSIST = Intent.ACTION_ASSIST
    private const val ACTION_VOICE_COMMAND = Intent.ACTION_VOICE_COMMAND
    private const val ACTION_VOICE_INTERACTION_SERVICE = "android.service.voice.VoiceInteractionService"
    private const val ACTION_QS_TILE = "android.service.quicksettings.action.QS_TILE"

    private val SELF_PACKAGES = setOf(
        EcosystemPackages.MADHU_ASSISTANT,
        "${EcosystemPackages.MADHU_ASSISTANT}.dev",
        "${EcosystemPackages.MADHU_ASSISTANT}.beta",
        EcosystemPackages.LEGACY_MADHU_ASSISTANT,
        "${EcosystemPackages.LEGACY_MADHU_ASSISTANT}.dev",
        "${EcosystemPackages.LEGACY_MADHU_ASSISTANT}.beta",
    )

    private val KNOWN_ASSISTANTS: Map<String, KnownAssistantInfo> = mapOf(
        EcosystemPackages.MADHU_QR to KnownAssistantInfo("Madhu QR", 5, prefersScreenShare = true),
        "${EcosystemPackages.MADHU_QR}.dev" to KnownAssistantInfo("Madhu QR Dev", 5, prefersScreenShare = true),
        "${EcosystemPackages.MADHU_QR}.beta" to KnownAssistantInfo("Madhu QR Beta", 5, prefersScreenShare = true),
        EcosystemPackages.MADHUMANGAL to KnownAssistantInfo("Madhumangal", 10),
        "${EcosystemPackages.MADHUMANGAL}.dev" to KnownAssistantInfo("Madhumangal Dev", 10),
        EcosystemPackages.MADHUMANGAL_BETA to KnownAssistantInfo("Madhumangal Beta", 10),
        EcosystemPackages.MADHU_STT to KnownAssistantInfo("Madhu STT", 12),
        "${EcosystemPackages.MADHU_STT}.dev" to KnownAssistantInfo("Madhu STT Dev", 12),
        "${EcosystemPackages.MADHU_STT}.beta" to KnownAssistantInfo("Madhu STT Beta", 12),
        EcosystemPackages.MADHU_TOGGLES to KnownAssistantInfo("Madhu Toggles", 13),
        "${EcosystemPackages.MADHU_TOGGLES}.dev" to KnownAssistantInfo("Madhu Toggles Dev", 13),
        "${EcosystemPackages.MADHU_TOGGLES}.beta" to KnownAssistantInfo("Madhu Toggles Beta", 13),
        EcosystemPackages.MADHU_DB_VIEWER to KnownAssistantInfo("Madhu DB Viewer", 14),
        "${EcosystemPackages.MADHU_DB_VIEWER}.dev" to KnownAssistantInfo("Madhu DB Viewer Dev", 14),
        "${EcosystemPackages.MADHU_DB_VIEWER}.beta" to KnownAssistantInfo("Madhu DB Viewer Beta", 14),
        EcosystemPackages.LEGACY_MADHU_QR to KnownAssistantInfo("Madhu QR", 5, prefersScreenShare = true),
        "${EcosystemPackages.LEGACY_MADHU_QR}.dev" to KnownAssistantInfo("Madhu QR Dev", 5, prefersScreenShare = true),
        "${EcosystemPackages.LEGACY_MADHU_QR}.beta" to KnownAssistantInfo("Madhu QR Beta", 5, prefersScreenShare = true),
        EcosystemPackages.LEGACY_MADHUMANGAL to KnownAssistantInfo("Madhumangal", 10),
        "${EcosystemPackages.LEGACY_MADHUMANGAL}.dev" to KnownAssistantInfo("Madhumangal Dev", 10),
        EcosystemPackages.LEGACY_MADHUMANGAL_BETA to KnownAssistantInfo("Madhumangal Beta", 10),
        "com.google.android.apps.bard" to KnownAssistantInfo("Gemini", 15, prefersScreenShare = true),
        "com.google.android.googlequicksearchbox" to KnownAssistantInfo("Google / Gemini", 18, prefersScreenShare = true),
        "com.openai.chatgpt" to KnownAssistantInfo("ChatGPT", 20, prefersScreenShare = true),
        "ai.perplexity.app.android" to KnownAssistantInfo("Perplexity", 22, prefersScreenShare = true),
        "com.google.ar.lens" to KnownAssistantInfo("Google Lens", 25, prefersScreenShare = true),
        "com.amazon.dee.app" to KnownAssistantInfo("Alexa", 30),
        "org.stypox.dicio" to KnownAssistantInfo("Dicio", 35),
        "io.homeassistant.companion.android" to KnownAssistantInfo("Home Assistant Assist", 40),
        "org.mozilla.firefox" to KnownAssistantInfo("Firefox", 45),
        "org.mozilla.fenix" to KnownAssistantInfo("Firefox", 45),
        "org.mozilla.firefox_beta" to KnownAssistantInfo("Firefox Beta", 46),
        "dev.davidv.translator" to KnownAssistantInfo("Translator", 50, prefersScreenShare = true),
    )

    fun isSelfPackage(packageName: String, ownPackageName: String = BuildConfig.APPLICATION_ID): Boolean {
        val clean = packageName.trim()
        return clean == ownPackageName.trim() || clean in SELF_PACKAGES
    }

    fun resolveKnownAssistant(packageName: String): KnownAssistantInfo? =
        KNOWN_ASSISTANTS[packageName.trim()]

    fun filterAndSortSlots(
        slots: List<AssistantSlot>,
        ownPackageName: String = BuildConfig.APPLICATION_ID,
    ): List<AssistantSlot> =
        slots
            .filterNot { isSelfPackage(it.packageName, ownPackageName) }
            .distinctBy { it.id }
            .sortedWith(
                compareBy<AssistantSlot>(
                    { it.tier.priorityOrder },
                    { it.priority },
                    { it.displayName.lowercase() },
                    { it.id },
                )
            )

    fun mergeDiscoveredWithSaved(
        savedSlots: List<AssistantSlot>,
        discoveredSlots: List<AssistantSlot>,
        ownPackageName: String = BuildConfig.APPLICATION_ID,
    ): List<AssistantSlot> {
        val cleanSaved = filterAndSortSlots(savedSlots, ownPackageName)
        val existingKeys = cleanSaved.map { "${it.packageName}/${it.componentName}/${it.launchAction.name}" }.toSet()
        val additions = discoveredSlots.filter { candidate ->
            !isSelfPackage(candidate.packageName, ownPackageName) &&
                "${candidate.packageName}/${candidate.componentName}/${candidate.launchAction.name}" !in existingKeys
        }
        return filterAndSortSlots(cleanSaved + additions, ownPackageName)
    }

    fun buildTier2Slot(
        displayName: String,
        packageName: String,
        componentName: String = "",
        launchAction: SlotLaunchAction = SlotLaunchAction.EXPORTED_ACTIVITY,
        attachScreenDefault: Boolean = false,
        priority: Int = 200,
    ): AssistantSlot {
        val pkg = ShizukuCommandFormatter.validatePackageName(packageName)
        val rawCls = componentName.trim().removePrefix("$pkg/")
        val cls = if (rawCls.isNotEmpty()) ShizukuCommandFormatter.validateClassName(rawCls) else ""
        val cleanName = displayName.trim().ifEmpty { resolveKnownAssistant(pkg)?.badge ?: pkg }
        val supportsImage = launchAction == SlotLaunchAction.SEND_IMAGE ||
            resolveKnownAssistant(pkg)?.prefersScreenShare == true
        return AssistantSlot(
            id = "tier2:$pkg/$cls:${launchAction.name}",
            displayName = cleanName,
            packageName = pkg,
            componentName = cls,
            tier = AssistantTier.TIER2_EXPORTED_ACTIVITY,
            launchAction = launchAction,
            intentAction = when (launchAction) {
                SlotLaunchAction.SEND_IMAGE, SlotLaunchAction.SEND_TEXT -> Intent.ACTION_SEND
                SlotLaunchAction.PROCESS_TEXT -> Intent.ACTION_PROCESS_TEXT
                else -> Intent.ACTION_MAIN
            },
            supportsImageShare = supportsImage,
            supportsTextShare = launchAction == SlotLaunchAction.SEND_TEXT || launchAction == SlotLaunchAction.PROCESS_TEXT,
            attachScreenDefault = attachScreenDefault,
            pinned = true,
            priority = priority,
            knownBadge = resolveKnownAssistant(pkg)?.badge.orEmpty(),
        )
    }

    fun buildTier3Slot(
        displayName: String,
        component: String,
        isQsTile: Boolean,
        priority: Int = 300,
    ): AssistantSlot {
        val normalized = ShizukuCommandFormatter.validateComponentName(component)
        val slash = normalized.indexOf('/')
        val pkg = normalized.substring(0, slash)
        val cls = normalized.substring(slash + 1)
        val action = if (isQsTile) SlotLaunchAction.SHIZUKU_QS_TILE else SlotLaunchAction.SHIZUKU_ACTIVITY
        val cleanName = displayName.trim().ifEmpty { cls.substringAfterLast('.') }
        return AssistantSlot(
            id = "tier3:$normalized:${action.name}",
            displayName = cleanName,
            packageName = pkg,
            componentName = cls,
            tier = AssistantTier.TIER3_SHIZUKU_BRIDGE,
            launchAction = action,
            pinned = true,
            priority = priority,
            knownBadge = if (isQsTile) "Shizuku QS Tile" else "Shizuku Activity",
        )
    }

    fun discoverTier1Assistants(
        context: Context,
        ownPackageName: String = BuildConfig.APPLICATION_ID,
    ): List<AssistantSlot> {
        val pm = context.packageManager
        val byPackage = linkedMapOf<String, AssistantSlot>()

        fun registerCandidate(
            pkg: String,
            cls: String,
            label: String,
            action: SlotLaunchAction,
            intentAction: String,
            imgShare: Boolean = false,
            txtShare: Boolean = false,
        ) {
            if (isSelfPackage(pkg, ownPackageName)) return
            val known = resolveKnownAssistant(pkg)
            val existing = byPackage[pkg]
            val finalLabel = known?.badge ?: label.ifBlank { pkg }
            if (existing == null) {
                byPackage[pkg] = AssistantSlot(
                    id = "tier1:$pkg:${action.name}",
                    displayName = finalLabel,
                    packageName = pkg,
                    componentName = cls,
                    tier = AssistantTier.TIER1_NATIVE_ASSIST,
                    launchAction = action,
                    intentAction = intentAction,
                    supportsImageShare = imgShare,
                    supportsTextShare = txtShare,
                    attachScreenDefault = known?.prefersScreenShare == true && imgShare,
                    pinned = false,
                    priority = known?.defaultPriority ?: 100,
                    knownBadge = known?.badge.orEmpty(),
                )
            } else {
                byPackage[pkg] = existing.copy(
                    supportsImageShare = existing.supportsImageShare || imgShare,
                    supportsTextShare = existing.supportsTextShare || txtShare,
                    attachScreenDefault = existing.attachScreenDefault ||
                        (known?.prefersScreenShare == true && (existing.supportsImageShare || imgShare)),
                )
            }
        }

        PluginDiscoveryRegistry.discoverAll(context).forEach { plugin ->
            val img = plugin.capability == PluginMetadataContract.PluginCapability.SCREEN_TOOL &&
                plugin.entrypointAction == dev.madhu.contract.ScreenQrContract.ACTION_SCAN_SCREEN_QR
            registerCandidate(
                pkg = plugin.packageName,
                cls = plugin.componentName,
                label = plugin.displayName,
                action = SlotLaunchAction.MADHU_PLUGIN,
                intentAction = plugin.entrypointAction,
                imgShare = img,
            )
        }

        queryActivities(pm, Intent(ACTION_ASSIST)).forEach { info ->
            val ai = info.activityInfo ?: return@forEach
            registerCandidate(ai.packageName, ai.name, loadLabel(pm, info), SlotLaunchAction.ASSIST, ACTION_ASSIST)
        }
        queryActivities(pm, Intent(ACTION_VOICE_COMMAND)).forEach { info ->
            val ai = info.activityInfo ?: return@forEach
            registerCandidate(ai.packageName, ai.name, loadLabel(pm, info), SlotLaunchAction.VOICE_COMMAND, ACTION_VOICE_COMMAND)
        }
        pm.queryIntentServices(Intent(ACTION_VOICE_INTERACTION_SERVICE), 0).forEach { info ->
            val si = info.serviceInfo ?: return@forEach
            registerCandidate(si.packageName, si.name, loadLabel(pm, info), SlotLaunchAction.VOICE_INTERACTION_SERVICE, ACTION_VOICE_INTERACTION_SERVICE)
        }
        queryActivities(pm, Intent(Intent.ACTION_SEND).apply { type = "image/*" }).forEach { info ->
            val ai = info.activityInfo ?: return@forEach
            registerCandidate(ai.packageName, ai.name, loadLabel(pm, info), SlotLaunchAction.SEND_IMAGE, Intent.ACTION_SEND, imgShare = true)
        }
        queryActivities(pm, Intent(Intent.ACTION_PROCESS_TEXT).apply { type = "text/plain" }).forEach { info ->
            val ai = info.activityInfo ?: return@forEach
            registerCandidate(ai.packageName, ai.name, loadLabel(pm, info), SlotLaunchAction.PROCESS_TEXT, Intent.ACTION_PROCESS_TEXT, txtShare = true)
        }
        queryActivities(pm, Intent(Intent.ACTION_SEND).apply { type = "text/plain" }).forEach { info ->
            val ai = info.activityInfo ?: return@forEach
            registerCandidate(ai.packageName, ai.name, loadLabel(pm, info), SlotLaunchAction.SEND_TEXT, Intent.ACTION_SEND, txtShare = true)
        }

        return filterAndSortSlots(byPackage.values.toList(), ownPackageName)
    }

    fun discoverTier2ExportedTargets(
        context: Context,
        ownPackageName: String = BuildConfig.APPLICATION_ID,
    ): List<AssistantSlot> {
        val pm = context.packageManager
        val candidates = linkedMapOf<String, AssistantSlot>()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        queryActivities(pm, launcherIntent).forEach { info ->
            val ai = info.activityInfo ?: return@forEach
            if (!ai.exported || isSelfPackage(ai.packageName, ownPackageName)) return@forEach
            val key = "${ai.packageName}/${ai.name}"
            if (key !in candidates) {
                val known = resolveKnownAssistant(ai.packageName)
                candidates[key] = AssistantSlot(
                    id = "tier2:$key:${SlotLaunchAction.EXPORTED_ACTIVITY.name}",
                    displayName = known?.badge ?: loadLabel(pm, info).ifBlank { ai.packageName },
                    packageName = ai.packageName,
                    componentName = ai.name,
                    tier = AssistantTier.TIER2_EXPORTED_ACTIVITY,
                    launchAction = SlotLaunchAction.EXPORTED_ACTIVITY,
                    intentAction = Intent.ACTION_MAIN,
                    supportsImageShare = known?.prefersScreenShare == true,
                    priority = known?.defaultPriority?.plus(150) ?: 220,
                    knownBadge = known?.badge.orEmpty(),
                )
            }
        }
        return filterAndSortSlots(candidates.values.toList(), ownPackageName)
    }

    fun discoverQuickSettingsTiles(
        context: Context,
        ownPackageName: String = BuildConfig.APPLICATION_ID,
    ): List<DiscoveredQuickTile> {
        val pm = context.packageManager
        return pm.queryIntentServices(Intent(ACTION_QS_TILE), 0)
            .mapNotNull { info ->
                val si = info.serviceInfo ?: return@mapNotNull null
                if (!si.exported || isSelfPackage(si.packageName, ownPackageName)) return@mapNotNull null
                DiscoveredQuickTile(
                    displayName = loadLabel(pm, info).ifBlank { si.name.substringAfterLast('.') },
                    packageName = si.packageName,
                    serviceName = si.name,
                )
            }
            .distinctBy { it.componentString() }
            .sortedBy { it.displayName.lowercase() }
    }

    fun buildLaunchIntent(
        context: Context,
        slot: AssistantSlot,
        screenImageUri: Uri? = null,
        processText: String? = null,
        attachScreen: Boolean = slot.attachScreenDefault,
    ): Intent? = ScreenShareHandoff.buildLaunchIntent(
        context = context,
        slot = slot,
        screenImageUri = screenImageUri,
        processText = processText,
        attachScreen = attachScreen,
    )

    internal fun resolveComponentName(packageName: String, componentName: String): ComponentName {
        val cleanClass = componentName.trim().removePrefix("$packageName/")
        val fqClass = if (cleanClass.startsWith(".")) "$packageName$cleanClass" else cleanClass
        return ComponentName(packageName, fqClass)
    }

    private fun queryActivities(pm: PackageManager, intent: Intent): List<ResolveInfo> =
        runCatching { pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY) }
            .getOrElse { emptyList() }

    private fun loadLabel(pm: PackageManager, info: ResolveInfo): String =
        runCatching { info.loadLabel(pm).toString().trim() }.getOrDefault("")
}
