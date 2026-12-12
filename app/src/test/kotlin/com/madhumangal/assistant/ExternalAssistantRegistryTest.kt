/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import dev.madhu.contract.EcosystemPackages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAssistantRegistryTest {

    @Test
    fun `persists and reloads Tier 1 Tier 2 and Tier 3 slots cleanly`() {
        val storage = InMemorySlotStorage()
        val repo = AssistantSlotRepository(storage, ownPackageName = EcosystemPackages.MADHU_ASSISTANT)

        val tier1 = AssistantSlot(
            id = "tier1:com.openai.chatgpt:ASSIST",
            displayName = "ChatGPT",
            packageName = "com.openai.chatgpt",
            tier = AssistantTier.TIER1_NATIVE_ASSIST,
            launchAction = SlotLaunchAction.ASSIST,
            supportsImageShare = true,
            attachScreenDefault = true,
            priority = 20,
        )
        val tier2 = ExternalAssistantRegistry.buildTier2Slot(
            displayName = "Translator",
            packageName = "dev.davidv.translator",
            componentName = ".MainActivity",
            launchAction = SlotLaunchAction.SEND_IMAGE,
            attachScreenDefault = true,
            priority = 200,
        )
        val tier3 = AssistantSlotRepository.createQuickSettingsTilePreset(
            displayName = "Voice Tile",
            component = "com.example.voice/.AssistTileService",
        )

        repo.upsertSlot(tier3)
        repo.upsertSlot(tier2)
        repo.upsertSlot(tier1)

        val reloaded = AssistantSlotRepository(storage, ownPackageName = EcosystemPackages.MADHU_ASSISTANT).loadSlots()
        assertEquals(3, reloaded.size)
        assertEquals(
            listOf(
                AssistantTier.TIER1_NATIVE_ASSIST,
                AssistantTier.TIER2_EXPORTED_ACTIVITY,
                AssistantTier.TIER3_SHIZUKU_BRIDGE,
            ),
            reloaded.map { it.tier },
        )
        assertEquals("ChatGPT", reloaded[0].displayName)
        assertTrue(reloaded[0].attachScreenDefault)
        assertEquals("dev.davidv.translator", reloaded[1].packageName)
        assertEquals(SlotLaunchAction.SHIZUKU_QS_TILE, reloaded[2].launchAction)

        repo.setAttachScreenEnabled(false)
        assertFalse(repo.isAttachScreenEnabled())
        repo.setShizukuScreencapFallbackEnabled(true)
        assertTrue(repo.isShizukuScreencapFallbackEnabled())
    }

    @Test
    fun `orders slots deterministically by tier then priority then displayName`() {
        val t3 = ExternalAssistantRegistry.buildTier3Slot("Zeta Tile", "com.z.app/.Tile", isQsTile = true, priority = 1)
        val t2Low = ExternalAssistantRegistry.buildTier2Slot("Translator", "dev.davidv.translator", priority = 50)
        val t2High = ExternalAssistantRegistry.buildTier2Slot("Alpha Tool", "org.alpha.tool", priority = 10)
        val t1Late = AssistantSlot(
            id = "t1-late",
            displayName = "Perplexity",
            packageName = "ai.perplexity.app.android",
            tier = AssistantTier.TIER1_NATIVE_ASSIST,
            launchAction = SlotLaunchAction.ASSIST,
            priority = 22,
        )
        val t1Early = AssistantSlot(
            id = "t1-early",
            displayName = "Madhu QR",
            packageName = EcosystemPackages.MADHU_QR,
            tier = AssistantTier.TIER1_NATIVE_ASSIST,
            launchAction = SlotLaunchAction.MADHU_PLUGIN,
            priority = 5,
        )

        val sorted = ExternalAssistantRegistry.filterAndSortSlots(
            listOf(t3, t2Low, t1Late, t2High, t1Early),
            ownPackageName = EcosystemPackages.MADHU_ASSISTANT,
        )
        assertEquals(
            listOf("Madhu QR", "Perplexity", "Alpha Tool", "Translator", "Zeta Tile"),
            sorted.map { it.displayName },
        )
    }

    @Test
    fun `excludes self packages while preserving sibling Madhu packages and known assistants`() {
        val storage = InMemorySlotStorage()
        val repo = AssistantSlotRepository(storage, ownPackageName = EcosystemPackages.MADHU_ASSISTANT)

        val selfSlot = AssistantSlot(
            id = "self-main",
            displayName = "Madhu Assistant",
            packageName = EcosystemPackages.MADHU_ASSISTANT,
            tier = AssistantTier.TIER1_NATIVE_ASSIST,
            launchAction = SlotLaunchAction.ASSIST,
        )
        val selfDevSlot = selfSlot.copy(id = "self-dev", packageName = "${EcosystemPackages.MADHU_ASSISTANT}.dev")
        val madhumangal = AssistantSlot(
            id = "sib-mangal",
            displayName = "Madhumangal",
            packageName = EcosystemPackages.MADHUMANGAL,
            tier = AssistantTier.TIER1_NATIVE_ASSIST,
            launchAction = SlotLaunchAction.ASSIST,
            priority = 10,
        )
        val madhuQr = AssistantSlot(
            id = "sib-qr",
            displayName = "Madhu QR",
            packageName = EcosystemPackages.MADHU_QR,
            tier = AssistantTier.TIER1_NATIVE_ASSIST,
            launchAction = SlotLaunchAction.MADHU_PLUGIN,
            priority = 5,
        )

        val merged = ExternalAssistantRegistry.mergeDiscoveredWithSaved(
            savedSlots = listOf(selfSlot, madhumangal),
            discoveredSlots = listOf(selfDevSlot, madhuQr, madhumangal),
            ownPackageName = EcosystemPackages.MADHU_ASSISTANT,
        )
        assertEquals(listOf(EcosystemPackages.MADHU_QR, EcosystemPackages.MADHUMANGAL), merged.map { it.packageName })
        assertTrue(ExternalAssistantRegistry.isSelfPackage(EcosystemPackages.LEGACY_MADHU_ASSISTANT, EcosystemPackages.MADHU_ASSISTANT))

        repo.upsertSlot(selfSlot)
        assertTrue(repo.loadSlots().isEmpty())

        assertNotNull(ExternalAssistantRegistry.resolveKnownAssistant("com.google.android.apps.bard"))
        assertNotNull(ExternalAssistantRegistry.resolveKnownAssistant("ai.perplexity.app.android"))
        assertNotNull(ExternalAssistantRegistry.resolveKnownAssistant("org.stypox.dicio"))
        assertNotNull(ExternalAssistantRegistry.resolveKnownAssistant("io.homeassistant.companion.android"))
        assertNotNull(ExternalAssistantRegistry.resolveKnownAssistant("org.mozilla.firefox"))
        assertNotNull(ExternalAssistantRegistry.resolveKnownAssistant("com.google.ar.lens"))
        assertNotNull(ExternalAssistantRegistry.resolveKnownAssistant("com.amazon.dee.app"))
    }
}
