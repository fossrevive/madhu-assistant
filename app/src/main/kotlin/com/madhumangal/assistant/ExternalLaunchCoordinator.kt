/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

sealed interface CoordinatorState {
    data object Visible : CoordinatorState
    data object IdleHidden : CoordinatorState
    data class HiddenForExternalApp(val targetPackage: String) : CoordinatorState
}

sealed interface ExternalLaunchResult {
    data class Launched(val slot: AssistantSlot) : ExternalLaunchResult
    data class Failed(
        val reason: String,
        val shizukuUnavailable: Boolean = false,
        val shizukuPermissionRequested: Boolean = false,
    ) : ExternalLaunchResult
}

/**
 * Coordinates external assistant/app launches from the same-screen assistant overlay.
 *
 * Guarantees:
 * 1) `hideSelf()` executes STRICTLY BEFORE `launchTarget()` (collapsing overlay UI).
 * 2) State enters `HiddenForExternalApp(targetPkg)` and stays hidden until
 *    `onExternalClosed()` or `onSessionReshow()`, or restores previous state on failure.
 * 3) `afterLaunch(result)` runs AFTER target launch so `VoiceInteractionSession.hide()`
 *    can be deferred until `startAssistantActivity(intent)` returns on Android 14+.
 * 4) Tier 1 and Tier 2 launches NEVER touch or prompt Shizuku.
 */
class ExternalLaunchCoordinator(
    private val hideSelf: () -> Unit,
    private val launchTier1Or2: (AssistantSlot) -> Boolean,
    private val shizukuBridgeProvider: () -> ShizukuAssistantBridge = { ShizukuAssistantBridge() },
    private val ownPackageName: String = BuildConfig.APPLICATION_ID,
    private val prepareBeforeHide: (AssistantSlot) -> Unit = {},
    private val afterLaunch: (ExternalLaunchResult) -> Unit = {},
) {
    var state: CoordinatorState = CoordinatorState.IdleHidden
        private set

    fun isOverlayVisible(): Boolean = state == CoordinatorState.Visible

    fun onSessionReshow() {
        state = CoordinatorState.Visible
    }

    fun onExternalClosed() {
        state = CoordinatorState.IdleHidden
    }

    fun onSystemHide() {
        if (state !is CoordinatorState.HiddenForExternalApp) {
            state = CoordinatorState.IdleHidden
        }
    }

    fun reset() {
        state = CoordinatorState.IdleHidden
    }

    fun launch(slot: AssistantSlot): ExternalLaunchResult {
        if (ExternalAssistantRegistry.isSelfPackage(slot.packageName, ownPackageName)) {
            return ExternalLaunchResult.Failed("Refusing to launch self package ${slot.packageName}")
        }

        // Snapshot/stage screenshot & text handoff BEFORE hideSelf() can trigger onHide().
        runCatching { prepareBeforeHide(slot) }

        val previousState = state
        // Enter hidden state and collapse overlay UI STRICTLY BEFORE launching any target.
        state = CoordinatorState.HiddenForExternalApp(slot.packageName)
        hideSelf()

        val result = when (slot.tier) {
            AssistantTier.TIER1_NATIVE_ASSIST,
            AssistantTier.TIER2_EXPORTED_ACTIVITY -> {
                if (slot.launchAction.isShizukuRequired()) {
                    ExternalLaunchResult.Failed("Tier 1/2 launch cannot invoke Shizuku action")
                } else {
                    val launched = runCatching { launchTier1Or2(slot) }.getOrDefault(false)
                    if (launched) {
                        ExternalLaunchResult.Launched(slot)
                    } else {
                        ExternalLaunchResult.Failed("No handler installed for ${slot.displayName}")
                    }
                }
            }
            AssistantTier.TIER3_SHIZUKU_BRIDGE -> {
                when (val outcome = shizukuBridgeProvider().launchTier3Slot(slot)) {
                    is ShizukuBridgeOutcome.Launched -> ExternalLaunchResult.Launched(slot)
                    ShizukuBridgeOutcome.Unavailable -> ExternalLaunchResult.Failed(
                        reason = "Shizuku / Shizuku-Next / Porter is not running.",
                        shizukuUnavailable = true,
                    )
                    ShizukuBridgeOutcome.PermissionRequested -> ExternalLaunchResult.Failed(
                        reason = "Shizuku permission requested; grant access and retry.",
                        shizukuPermissionRequested = true,
                    )
                    is ShizukuBridgeOutcome.Stopped -> ExternalLaunchResult.Failed(
                        reason = outcome.reason,
                        shizukuUnavailable = true,
                    )
                    is ShizukuBridgeOutcome.NotInstalled -> ExternalLaunchResult.Failed(
                        reason = outcome.reason,
                        shizukuUnavailable = true,
                    )
                    is ShizukuBridgeOutcome.Failed -> ExternalLaunchResult.Failed(outcome.reason)
                }
            }
        }

        if (result is ExternalLaunchResult.Failed) {
            state = previousState
        }
        runCatching { afterLaunch(result) }
        return result
    }
}
