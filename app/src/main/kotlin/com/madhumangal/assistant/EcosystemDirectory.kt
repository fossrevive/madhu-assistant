/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import dev.madhu.contract.EcosystemPackages
import dev.madhu.contract.PluginMetadataContract
import dev.madhu.contract.ScreenQrContract
import dev.madhu.contract.VoiceEngineContract

data class CompanionAppSpec(
    val id: String,
    val displayName: String,
    val description: String,
    val candidatePackages: List<String>,
    val primaryAction: String?,
)

data class CompanionAppStatus(
    val spec: CompanionAppSpec,
    val isInstalled: Boolean,
    val installedPackage: String?,
    val variantLabel: String?,
    val pluginDescriptor: PluginMetadataContract.PluginDescriptor?,
)

/**
 * Resolves live connection status and launch intents for the 5 FOSSRevive companion apps
 * (`Madhu QR`, `Madhu STT`, `Madhu Toggles`, `Madhumangal`, `Madhu DB Viewer`) across
 * release, `.beta`, `.dev`, and legacy package IDs.
 */
object EcosystemDirectory {

    val CORE_COMPANIONS: List<CompanionAppSpec> = listOf(
        CompanionAppSpec(
            id = "madhu_qr",
            displayName = "Madhu QR",
            description = "Zero-permission screen & image QR scanner over openPipeHelper",
            candidatePackages = listOf(
                EcosystemPackages.MADHU_QR,
                "${EcosystemPackages.MADHU_QR}.beta",
                "${EcosystemPackages.MADHU_QR}.dev",
                EcosystemPackages.LEGACY_MADHU_QR,
            ),
            primaryAction = ScreenQrContract.ACTION_SCAN_SCREEN_QR,
        ),
        CompanionAppSpec(
            id = "madhu_stt",
            displayName = "Madhu STT",
            description = "Offline speech-to-text engine over AIDL PCM pipe",
            candidatePackages = listOf(
                EcosystemPackages.MADHU_STT,
                "${EcosystemPackages.MADHU_STT}.beta",
                "${EcosystemPackages.MADHU_STT}.dev",
                EcosystemPackages.LEGACY_MADHU_STT,
            ),
            primaryAction = VoiceEngineContract.ACTION_BIND_VOICE_SERVICE,
        ),
        CompanionAppSpec(
            id = "madhu_toggles",
            displayName = "Madhu Toggles",
            description = "Quick settings tiles and hardware/privacy toggles",
            candidatePackages = listOf(
                EcosystemPackages.MADHU_TOGGLES,
                "${EcosystemPackages.MADHU_TOGGLES}.beta",
                "${EcosystemPackages.MADHU_TOGGLES}.dev",
                EcosystemPackages.LEGACY_MADHU_TOGGLES,
            ),
            primaryAction = "dev.madhu.action.TOGGLES_CONSOLE",
        ),
        CompanionAppSpec(
            id = "madhumangal",
            displayName = "Madhumangal",
            description = "Offline local AI assistant & voice engine fallback",
            candidatePackages = listOf(
                EcosystemPackages.MADHUMANGAL,
                EcosystemPackages.MADHUMANGAL_BETA,
                "${EcosystemPackages.MADHUMANGAL}.dev",
                EcosystemPackages.LEGACY_MADHUMANGAL,
                EcosystemPackages.LEGACY_MADHUMANGAL_BETA,
            ),
            primaryAction = Intent.ACTION_ASSIST,
        ),
        CompanionAppSpec(
            id = "madhu_dbviewer",
            displayName = "Madhu DB Viewer",
            description = "Local SQLite / Room inspector plugin",
            candidatePackages = listOf(
                EcosystemPackages.MADHU_DB_VIEWER,
                "${EcosystemPackages.MADHU_DB_VIEWER}.beta",
                "${EcosystemPackages.MADHU_DB_VIEWER}.dev",
                EcosystemPackages.LEGACY_MADHU_DB_VIEWER,
            ),
            primaryAction = "dev.madhu.action.INSPECT_DB",
        ),
    )

    fun resolvePreferredQrPackage(context: Context): String? {
        val qrSpec = CORE_COMPANIONS.firstOrNull { it.id == "madhu_qr" } ?: return null
        val pm = context.packageManager
        return orderedCandidatesForCaller(qrSpec.candidatePackages, context.packageName)
            .firstOrNull { isPackageInstalled(pm, it) }
    }

    fun inspectCompanions(
        context: Context,
        discoveredPlugins: List<PluginMetadataContract.PluginDescriptor> = PluginDiscoveryRegistry.discoverAll(context),
    ): List<CompanionAppStatus> {
        val pm = context.packageManager
        val pluginsByPkg = discoveredPlugins.associateBy { it.packageName }
        return CORE_COMPANIONS.map { spec ->
            val ordered = orderedCandidatesForCaller(spec.candidatePackages, context.packageName)
            val matchedPkg = ordered.firstOrNull { pkg ->
                pkg in pluginsByPkg || isPackageInstalled(pm, pkg)
            }
            val variant = matchedPkg?.let(::detectVariantLabel)
            CompanionAppStatus(
                spec = spec,
                isInstalled = matchedPkg != null,
                installedPackage = matchedPkg,
                variantLabel = variant,
                pluginDescriptor = matchedPkg?.let { pluginsByPkg[it] },
            )
        }
    }

    /**
     * Matches companion channel preference to the running caller's flavor:
     * `.dev` -> `.dev` first, `.beta` -> `.beta` first, release -> canonical order.
     */
    internal fun orderedCandidatesForCaller(
        candidates: List<String>,
        callerPackage: String,
    ): List<String> = when {
        callerPackage.endsWith(".dev") -> candidates.sortedBy { candidateChannelRank(it, preferDev = true) }
        callerPackage.endsWith(".beta") -> candidates.sortedBy { candidateChannelRank(it, preferBeta = true) }
        else -> candidates
    }

    private fun candidateChannelRank(
        packageName: String,
        preferDev: Boolean = false,
        preferBeta: Boolean = false,
    ): Int = when {
        preferDev && packageName.endsWith(".dev") -> 0
        preferBeta && packageName.endsWith(".beta") -> 0
        packageName.startsWith(EcosystemPackages.LEGACY_NAMESPACE) -> 3
        packageName.endsWith(".dev") -> 2
        packageName.endsWith(".beta") -> 1
        else -> if (preferDev) 2 else 1
    }

    fun buildLaunchIntent(context: Context, status: CompanionAppStatus): Intent? {
        val pkg = status.installedPackage ?: return null
        val pm = context.packageManager
        val descriptor = status.pluginDescriptor
        if (descriptor != null && descriptor.entrypointAction.isNotBlank()) {
            val pluginIntent = Intent(descriptor.entrypointAction)
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pm.resolveActivity(pluginIntent, PackageManager.MATCH_DEFAULT_ONLY) != null) {
                return pluginIntent
            }
        }
        val action = status.spec.primaryAction
        if (!action.isNullOrBlank() && action != VoiceEngineContract.ACTION_BIND_VOICE_SERVICE) {
            val actionIntent = Intent(action)
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pm.resolveActivity(actionIntent, PackageManager.MATCH_DEFAULT_ONLY) != null) {
                return actionIntent
            }
        }
        return pm.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    internal fun detectVariantLabel(packageName: String): String = when {
        packageName.endsWith(".beta") -> "Beta"
        packageName.endsWith(".dev") -> "Dev"
        packageName.startsWith(EcosystemPackages.LEGACY_NAMESPACE) -> "Legacy"
        else -> "Release"
    }

    fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
}
