/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuAvailabilityResolverTest {

    private class FakeShizukuEnvironment(
        var installed: Boolean = false,
        var binderAlive: Boolean = false,
        var permissionGranted: Boolean = false,
    ) : ShizukuEnvironment {
        var permissionRequestCount = 0
        var lastRequestCode: Int? = null
        val toasts = mutableListOf<String>()

        override fun isInstalled(): Boolean = installed
        override fun isBinderAlive(): Boolean = binderAlive
        override fun isPermissionGranted(): Boolean = permissionGranted

        override fun requestPermission(requestCode: Int): Boolean {
            permissionRequestCount++
            lastRequestCode = requestCode
            return true
        }

        override fun showToast(message: String) {
            toasts.add(message)
        }
    }

    @Test
    fun `INSTALLED_ALIVE_GRANTED executes immediately with zero toast or prompt`() {
        val env = FakeShizukuEnvironment(installed = true, binderAlive = true, permissionGranted = true)
        val resolver = ShizukuAvailabilityResolver(env)

        assertEquals(ShizukuAvailabilityState.INSTALLED_ALIVE_GRANTED, resolver.resolveState())

        var actionExecuted = false
        val outcome = resolver.resolveAndExecute {
            actionExecuted = true
            "ok"
        }
        assertTrue(actionExecuted)
        assertEquals(ShizukuResolutionOutcome.Executed("ok"), outcome)
        assertEquals(0, env.permissionRequestCount)
        assertTrue(env.toasts.isEmpty())
    }

    @Test
    fun `INSTALLED_ALIVE_UNGRANTED requests Shizuku permission without running action or showing stopped toast`() {
        val env = FakeShizukuEnvironment(installed = true, binderAlive = true, permissionGranted = false)
        val resolver = ShizukuAvailabilityResolver(env)

        assertEquals(ShizukuAvailabilityState.INSTALLED_ALIVE_UNGRANTED, resolver.resolveState())

        var actionExecuted = false
        val outcome = resolver.resolveAndExecute(requestCode = 777) {
            actionExecuted = true
            "should-not-run"
        }
        assertFalse(actionExecuted)
        assertEquals(ShizukuResolutionOutcome.PermissionRequested, outcome)
        assertEquals(1, env.permissionRequestCount)
        assertEquals(777, env.lastRequestCode)
        assertTrue(env.toasts.isEmpty())
    }

    @Test
    fun `INSTALLED_STOPPED emits stopped toast and never requests permission`() {
        val env = FakeShizukuEnvironment(installed = true, binderAlive = false, permissionGranted = false)
        val resolver = ShizukuAvailabilityResolver(env)

        assertEquals(ShizukuAvailabilityState.INSTALLED_STOPPED, resolver.resolveState())

        var actionExecuted = false
        val outcome = resolver.resolveAndExecute {
            actionExecuted = true
            "should-not-run"
        }
        assertFalse(actionExecuted)
        assertEquals(
            ShizukuResolutionOutcome.Stopped(ShizukuAvailabilityResolver.TOAST_INSTALLED_STOPPED),
            outcome,
        )
        assertEquals(listOf(ShizukuAvailabilityResolver.TOAST_INSTALLED_STOPPED), env.toasts)
        assertEquals(0, env.permissionRequestCount)
    }

    @Test
    fun `NOT_INSTALLED emits not-installed toast and never requests permission`() {
        val env = FakeShizukuEnvironment(installed = false, binderAlive = false, permissionGranted = false)
        val resolver = ShizukuAvailabilityResolver(env)

        assertEquals(ShizukuAvailabilityState.NOT_INSTALLED, resolver.resolveState())

        var actionExecuted = false
        val outcome = resolver.resolveAndExecute {
            actionExecuted = true
            "should-not-run"
        }
        assertFalse(actionExecuted)
        assertEquals(
            ShizukuResolutionOutcome.NotInstalled(ShizukuAvailabilityResolver.TOAST_NOT_INSTALLED),
            outcome,
        )
        assertEquals(listOf(ShizukuAvailabilityResolver.TOAST_NOT_INSTALLED), env.toasts)
        assertEquals(0, env.permissionRequestCount)
    }

    private class FakeShizukuRunner : ShizukuRunner {
        val executedCommands = mutableListOf<List<String>>()
        override fun queryStatus(): ShizukuBridgeStatus = ShizukuBridgeStatus.READY
        override fun requestPermission(requestCode: Int): Boolean = false
        override fun execute(argv: List<String>): ShizukuExecResult {
            executedCommands.add(argv)
            return ShizukuExecResult(exitCode = 0)
        }
    }

    @Test
    fun `ShizukuAssistantBridge with resolver surfaces Stopped and NotInstalled cleanly without double execution`() {
        val fakeRunner = FakeShizukuRunner()
        val stoppedEnv = FakeShizukuEnvironment(installed = true, binderAlive = false, permissionGranted = false)
        val stoppedBridge = ShizukuAssistantBridge(
            runner = fakeRunner,
            availabilityResolver = ShizukuAvailabilityResolver(stoppedEnv),
        )
        val tier3Slot = ExternalAssistantRegistry.buildTier3Slot(
            displayName = "Assist Tile",
            component = "com.example.assist/.TileService",
            isQsTile = true,
        )

        val stoppedOutcome = stoppedBridge.launchTier3Slot(tier3Slot)
        assertEquals(
            ShizukuBridgeOutcome.Stopped(ShizukuAvailabilityResolver.TOAST_INSTALLED_STOPPED),
            stoppedOutcome,
        )
        assertEquals(listOf(ShizukuAvailabilityResolver.TOAST_INSTALLED_STOPPED), stoppedEnv.toasts)
        assertTrue(fakeRunner.executedCommands.isEmpty())

        val missingEnv = FakeShizukuEnvironment(installed = false, binderAlive = false, permissionGranted = false)
        val missingBridge = ShizukuAssistantBridge(
            runner = fakeRunner,
            availabilityResolver = ShizukuAvailabilityResolver(missingEnv),
        )
        val missingOutcome = missingBridge.launchTier3Slot(tier3Slot)
        assertEquals(
            ShizukuBridgeOutcome.NotInstalled(ShizukuAvailabilityResolver.TOAST_NOT_INSTALLED),
            missingOutcome,
        )
        assertEquals(listOf(ShizukuAvailabilityResolver.TOAST_NOT_INSTALLED), missingEnv.toasts)
        assertTrue(fakeRunner.executedCommands.isEmpty())
    }

    @Test
    fun `Tier 1 and Tier 2 coordinator launches never invoke or prompt ShizukuAvailabilityResolver`() {
        val env = FakeShizukuEnvironment(installed = false, binderAlive = false, permissionGranted = false)
        var resolverBuilt = false
        val coordinator = ExternalLaunchCoordinator(
            hideSelf = {},
            launchTier1Or2 = { true },
            shizukuBridgeProvider = {
                resolverBuilt = true
                ShizukuAssistantBridge(
                    runner = FakeShizukuRunner(),
                    availabilityResolver = ShizukuAvailabilityResolver(env),
                )
            },
            ownPackageName = "io.github.fossrevive.assistant",
        )

        val tier1Slot = AssistantSlot(
            id = "tier1:com.openai.chatgpt:ASSIST",
            displayName = "ChatGPT",
            packageName = "com.openai.chatgpt",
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
        assertFalse(resolverBuilt)
        assertEquals(0, env.permissionRequestCount)
        assertTrue(env.toasts.isEmpty())
    }
}
