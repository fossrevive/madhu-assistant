/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalLaunchCoordinatorTest {

    private class SpyShizukuRunner(
        var status: ShizukuBridgeStatus = ShizukuBridgeStatus.READY,
    ) : ShizukuRunner {
        var queryCount = 0
        var permissionRequestCount = 0
        val executedCommands = mutableListOf<List<String>>()

        override fun queryStatus(): ShizukuBridgeStatus {
            queryCount++
            return status
        }

        override fun requestPermission(requestCode: Int): Boolean {
            permissionRequestCount++
            return true
        }

        override fun execute(argv: List<String>): ShizukuExecResult {
            executedCommands.add(argv)
            return ShizukuExecResult(exitCode = 0)
        }
    }

    @Test
    fun `hideSelf executes strictly before launchTarget and state stays hidden until external closes or reshow`() {
        val events = mutableListOf<String>()
        val spyShizuku = SpyShizukuRunner()
        val coordinator = ExternalLaunchCoordinator(
            hideSelf = { events.add("hideSelf") },
            launchTier1Or2 = { slot ->
                events.add("launchTarget:${slot.packageName}")
                true
            },
            shizukuBridgeProvider = { ShizukuAssistantBridge(spyShizuku) },
            ownPackageName = "io.github.fossrevive.assistant",
        )

        coordinator.onSessionReshow()
        assertEquals(CoordinatorState.Visible, coordinator.state)
        assertTrue(coordinator.isOverlayVisible())

        val slot = AssistantSlot(
            id = "tier1:com.openai.chatgpt:ASSIST",
            displayName = "ChatGPT",
            packageName = "com.openai.chatgpt",
            tier = AssistantTier.TIER1_NATIVE_ASSIST,
            launchAction = SlotLaunchAction.ASSIST,
        )

        val result = coordinator.launch(slot)
        assertTrue(result is ExternalLaunchResult.Launched)
        assertEquals(listOf("hideSelf", "launchTarget:com.openai.chatgpt"), events)
        assertEquals(CoordinatorState.HiddenForExternalApp("com.openai.chatgpt"), coordinator.state)
        assertFalse(coordinator.isOverlayVisible())

        // System onHide() triggered by session.hide() must NOT prematurely clear HiddenForExternalApp.
        coordinator.onSystemHide()
        assertEquals(CoordinatorState.HiddenForExternalApp("com.openai.chatgpt"), coordinator.state)

        // Closing the external app resets to IdleHidden; re-invoking assistant returns to Visible.
        coordinator.onExternalClosed()
        assertEquals(CoordinatorState.IdleHidden, coordinator.state)

        coordinator.launch(slot)
        assertEquals(CoordinatorState.HiddenForExternalApp("com.openai.chatgpt"), coordinator.state)
        coordinator.onSessionReshow()
        assertEquals(CoordinatorState.Visible, coordinator.state)
        assertTrue(coordinator.isOverlayVisible())
    }

    @Test
    fun `Tier 1 and Tier 2 launches never touch or prompt Shizuku`() {
        val events = mutableListOf<String>()
        val spyShizuku = SpyShizukuRunner(status = ShizukuBridgeStatus.UNAUTHORIZED)
        var bridgeEvaluated = false

        val coordinator = ExternalLaunchCoordinator(
            hideSelf = { events.add("hideSelf") },
            launchTier1Or2 = { slot ->
                events.add("launch:${slot.tier.name}:${slot.packageName}")
                true
            },
            shizukuBridgeProvider = {
                bridgeEvaluated = true
                ShizukuAssistantBridge(spyShizuku)
            },
            ownPackageName = "io.github.fossrevive.assistant",
        )

        val tier1Slot = AssistantSlot(
            id = "tier1:com.google.android.apps.bard:ASSIST",
            displayName = "Gemini",
            packageName = "com.google.android.apps.bard",
            tier = AssistantTier.TIER1_NATIVE_ASSIST,
            launchAction = SlotLaunchAction.ASSIST,
        )
        val tier2Slot = ExternalAssistantRegistry.buildTier2Slot(
            displayName = "Translator",
            packageName = "dev.davidv.translator",
            componentName = ".MainActivity",
        )

        assertTrue(coordinator.launch(tier1Slot) is ExternalLaunchResult.Launched)
        assertTrue(coordinator.launch(tier2Slot) is ExternalLaunchResult.Launched)

        assertFalse(bridgeEvaluated)
        assertEquals(0, spyShizuku.queryCount)
        assertEquals(0, spyShizuku.permissionRequestCount)
        assertTrue(spyShizuku.executedCommands.isEmpty())
    }

    @Test
    fun `Tier 3 launch invokes Shizuku on demand strictly after hideSelf`() {
        val events = mutableListOf<String>()
        val spyShizuku = SpyShizukuRunner(status = ShizukuBridgeStatus.READY)

        val coordinator = ExternalLaunchCoordinator(
            hideSelf = { events.add("hideSelf") },
            launchTier1Or2 = { error("Tier 1/2 launcher must not run for Tier 3") },
            shizukuBridgeProvider = {
                events.add("shizukuBridge")
                ShizukuAssistantBridge(spyShizuku)
            },
            ownPackageName = "io.github.fossrevive.assistant",
        )

        val tier3Slot = ExternalAssistantRegistry.buildTier3Slot(
            displayName = "Assist Tile",
            component = "com.example.assist/.QuickAssistTileService",
            isQsTile = true,
        )

        val outcome = coordinator.launch(tier3Slot)
        assertTrue(outcome is ExternalLaunchResult.Launched)
        assertEquals(listOf("hideSelf", "shizukuBridge"), events)
        assertEquals(
            listOf(listOf("cmd", "statusbar", "click-tile", "com.example.assist/.QuickAssistTileService")),
            spyShizuku.executedCommands,
        )
        assertEquals(CoordinatorState.HiddenForExternalApp("com.example.assist"), coordinator.state)
    }

    @Test
    fun `refuses to launch own package`() {
        var hideCalled = false
        var targetCalled = false
        val coordinator = ExternalLaunchCoordinator(
            hideSelf = { hideCalled = true },
            launchTier1Or2 = {
                targetCalled = true
                true
            },
            ownPackageName = "io.github.fossrevive.assistant",
        )

        val selfSlot = AssistantSlot(
            id = "self",
            displayName = "Self",
            packageName = "io.github.fossrevive.assistant",
            tier = AssistantTier.TIER1_NATIVE_ASSIST,
            launchAction = SlotLaunchAction.ASSIST,
        )

        val outcome = coordinator.launch(selfSlot)
        assertTrue(outcome is ExternalLaunchResult.Failed)
        assertFalse(hideCalled)
        assertFalse(targetCalled)
    }

    @Test
    fun `afterLaunch runs strictly after launchTarget and failed launch restores previous state`() {
        val events = mutableListOf<String>()
        var shouldSucceed = true
        val coordinator = ExternalLaunchCoordinator(
            hideSelf = { events.add("hideSelf") },
            launchTier1Or2 = { slot ->
                events.add("launch:${slot.packageName}")
                shouldSucceed
            },
            afterLaunch = { result ->
                events.add("afterLaunch:${result is ExternalLaunchResult.Launched}")
            },
            ownPackageName = "io.github.fossrevive.assistant",
        )
        val slot = AssistantSlot(
            id = "tier1:io.github.fossrevive.qr.dev:MADHU_PLUGIN",
            displayName = "Madhu QR Dev",
            packageName = "io.github.fossrevive.qr.dev",
            tier = AssistantTier.TIER1_NATIVE_ASSIST,
            launchAction = SlotLaunchAction.MADHU_PLUGIN,
            intentAction = "dev.madhu.action.SCAN_SCREEN_QR",
        )

        coordinator.onSessionReshow()
        assertTrue(coordinator.launch(slot) is ExternalLaunchResult.Launched)
        assertEquals(
            listOf("hideSelf", "launch:io.github.fossrevive.qr.dev", "afterLaunch:true"),
            events,
        )
        assertEquals(CoordinatorState.HiddenForExternalApp("io.github.fossrevive.qr.dev"), coordinator.state)

        events.clear()
        coordinator.onSessionReshow()
        shouldSucceed = false
        assertTrue(coordinator.launch(slot) is ExternalLaunchResult.Failed)
        assertEquals(
            listOf("hideSelf", "launch:io.github.fossrevive.qr.dev", "afterLaunch:false"),
            events,
        )
        assertEquals(CoordinatorState.Visible, coordinator.state)
    }
}
