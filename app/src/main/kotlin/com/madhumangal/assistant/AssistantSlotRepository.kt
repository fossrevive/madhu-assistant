/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Context

interface SlotStorage {
    fun readString(key: String): String?
    fun writeString(key: String, value: String)
}

class InMemorySlotStorage : SlotStorage {
    private val map = linkedMapOf<String, String>()
    override fun readString(key: String): String? = map[key]
    override fun writeString(key: String, value: String) {
        map[key] = value
    }
}

class SharedPrefsSlotStorage(context: Context) : SlotStorage {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    override fun readString(key: String): String? = prefs.getString(key, null)
    override fun writeString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    private companion object {
        const val PREFS_NAME = "madhu_assistant_slots"
    }
}

/**
 * Persists user-pinned assistant/tool slots across Tier 1, Tier 2, and Tier 3
 * plus screen-attachment preferences using pure-Kotlin JSON serialization.
 */
class AssistantSlotRepository(
    private val storage: SlotStorage,
    private val ownPackageName: String = BuildConfig.APPLICATION_ID,
) {
    fun loadSlots(): List<AssistantSlot> {
        val raw = storage.readString(KEY_SLOTS).orEmpty().trim()
        if (raw.isEmpty()) return emptyList()
        return ExternalAssistantRegistry.filterAndSortSlots(decodeSlots(raw), ownPackageName)
    }

    fun saveSlots(slots: List<AssistantSlot>): List<AssistantSlot> {
        val normalized = ExternalAssistantRegistry.filterAndSortSlots(slots, ownPackageName)
        storage.writeString(KEY_SLOTS, encodeSlots(normalized))
        return normalized
    }

    fun upsertSlot(slot: AssistantSlot): List<AssistantSlot> {
        if (ExternalAssistantRegistry.isSelfPackage(slot.packageName, ownPackageName)) {
            return loadSlots()
        }
        val current = loadSlots().filterNot { it.id == slot.id }
        return saveSlots(current + slot)
    }

    fun removeSlot(slotId: String): List<AssistantSlot> =
        saveSlots(loadSlots().filterNot { it.id == slotId })

    fun moveSlot(slotId: String, moveUp: Boolean): List<AssistantSlot> {
        val current = loadSlots()
        val targetIndex = current.indexOfFirst { it.id == slotId }
        if (targetIndex == -1) return current
        val targetSlot = current[targetIndex]
        val sameTier = current.filter { it.tier == targetSlot.tier }.toMutableList()
        val idxInTier = sameTier.indexOfFirst { it.id == slotId }
        val swapIdx = if (moveUp) idxInTier - 1 else idxInTier + 1
        if (idxInTier == -1 || swapIdx !in sameTier.indices) return current

        sameTier[idxInTier] = sameTier[swapIdx]
        sameTier[swapIdx] = targetSlot
        val basePriority = targetSlot.tier.priorityOrder * 100
        val reindexedTier = sameTier.mapIndexed { idx, slot ->
            slot.copy(priority = basePriority + (idx * 10))
        }
        val others = current.filterNot { it.tier == targetSlot.tier }
        return saveSlots(others + reindexedTier)
    }

    fun isAttachScreenEnabled(): Boolean =
        storage.readString(KEY_ATTACH_SCREEN)?.toBooleanStrictOrNull() ?: true

    fun setAttachScreenEnabled(enabled: Boolean) {
        storage.writeString(KEY_ATTACH_SCREEN, enabled.toString())
    }

    fun isShizukuScreencapFallbackEnabled(): Boolean =
        storage.readString(KEY_SHIZUKU_SCREENCAP)?.toBooleanStrictOrNull() ?: false

    fun setShizukuScreencapFallbackEnabled(enabled: Boolean) {
        storage.writeString(KEY_SHIZUKU_SCREENCAP, enabled.toString())
    }

    fun encodeSlots(slots: List<AssistantSlot>): String {
        val payload = slots.map { slot ->
            linkedMapOf<String, Any?>(
                "id" to slot.id,
                "displayName" to slot.displayName,
                "packageName" to slot.packageName,
                "componentName" to slot.componentName,
                "tier" to slot.tier.name,
                "launchAction" to slot.launchAction.name,
                "intentAction" to slot.intentAction,
                "supportsImageShare" to slot.supportsImageShare,
                "supportsTextShare" to slot.supportsTextShare,
                "attachScreenDefault" to slot.attachScreenDefault,
                "pinned" to slot.pinned,
                "priority" to slot.priority,
                "knownBadge" to slot.knownBadge,
            )
        }
        return SimpleJson.stringify(payload)
    }

    fun decodeSlots(rawJson: String): List<AssistantSlot> {
        val items = runCatching { SimpleJson.parseArray(rawJson) }.getOrNull() ?: return emptyList()
        return items.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val id = (map["id"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val displayName = (map["displayName"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val packageName = (map["packageName"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val tier = AssistantTier.fromName(map["tier"] as? String) ?: return@mapNotNull null
            val action = SlotLaunchAction.fromName(map["launchAction"] as? String) ?: return@mapNotNull null
            AssistantSlot(
                id = id,
                displayName = displayName,
                packageName = packageName,
                componentName = (map["componentName"] as? String).orEmpty(),
                tier = tier,
                launchAction = action,
                intentAction = (map["intentAction"] as? String).orEmpty(),
                supportsImageShare = (map["supportsImageShare"] as? Boolean) ?: false,
                supportsTextShare = (map["supportsTextShare"] as? Boolean) ?: false,
                attachScreenDefault = (map["attachScreenDefault"] as? Boolean) ?: false,
                pinned = (map["pinned"] as? Boolean) ?: true,
                priority = (map["priority"] as? Number)?.toInt() ?: 100,
                knownBadge = (map["knownBadge"] as? String).orEmpty(),
            )
        }
    }

    companion object {
        private const val KEY_SLOTS = "assistant_slots_v1"
        private const val KEY_ATTACH_SCREEN = "attach_screen_enabled"
        private const val KEY_SHIZUKU_SCREENCAP = "shizuku_screencap_fallback"

        fun createQuickSettingsTilePreset(
            displayName: String = "Assistant QS Tile",
            component: String = "com.example.assistant/.AssistTileService",
        ): AssistantSlot =
            ExternalAssistantRegistry.buildTier3Slot(
                displayName = displayName,
                component = component,
                isQsTile = true,
                priority = 300,
            )
    }
}
