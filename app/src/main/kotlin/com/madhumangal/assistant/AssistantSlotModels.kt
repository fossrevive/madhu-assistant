/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

enum class AssistantTier(
    val priorityOrder: Int,
    val label: String,
    val shortBadge: String,
) {
    TIER1_NATIVE_ASSIST(1, "Tier 1 • Native Assist / Share", "Native"),
    TIER2_EXPORTED_ACTIVITY(2, "Tier 2 • Exported Activity", "Activity"),
    TIER3_SHIZUKU_BRIDGE(3, "Tier 3 • Shizuku Bridge", "Shizuku"),
    ;

    companion object {
        fun fromName(raw: String?): AssistantTier? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

enum class SlotLaunchAction {
    ASSIST,
    VOICE_COMMAND,
    VOICE_INTERACTION_SERVICE,
    SEND_IMAGE,
    SEND_TEXT,
    PROCESS_TEXT,
    EXPORTED_ACTIVITY,
    MADHU_PLUGIN,
    SHIZUKU_QS_TILE,
    SHIZUKU_ACTIVITY,
    ;

    fun isShizukuRequired(): Boolean =
        this == SHIZUKU_QS_TILE || this == SHIZUKU_ACTIVITY

    fun humanLabel(): String = when (this) {
        ASSIST -> "Assist"
        VOICE_COMMAND -> "Voice"
        VOICE_INTERACTION_SERVICE -> "Assistant"
        SEND_IMAGE -> "Image Share"
        SEND_TEXT -> "Text Share"
        PROCESS_TEXT -> "Process Text"
        EXPORTED_ACTIVITY -> "Activity"
        MADHU_PLUGIN -> "Madhu Plugin"
        SHIZUKU_QS_TILE -> "QS Tile"
        SHIZUKU_ACTIVITY -> "Shizuku Activity"
    }

    companion object {
        fun fromName(raw: String?): SlotLaunchAction? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

data class AssistantSlot(
    val id: String,
    val displayName: String,
    val packageName: String,
    val componentName: String = "",
    val tier: AssistantTier,
    val launchAction: SlotLaunchAction,
    val intentAction: String = "",
    val supportsImageShare: Boolean = false,
    val supportsTextShare: Boolean = false,
    val attachScreenDefault: Boolean = false,
    val pinned: Boolean = true,
    val priority: Int = 100,
    val knownBadge: String = "",
) {
    fun normalizedComponent(): String {
        val pkg = packageName.trim()
        val cls = componentName.trim()
        if (pkg.isEmpty()) return ""
        if (cls.isEmpty()) return pkg
        return if (cls.startsWith("$pkg/")) cls else "$pkg/$cls"
    }
}

data class DiscoveredQuickTile(
    val displayName: String,
    val packageName: String,
    val serviceName: String,
) {
    fun componentString(): String = "$packageName/$serviceName"
}
