/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.nio.charset.StandardCharsets

enum class ShizukuBridgeStatus {
    UNAVAILABLE,
    UNAUTHORIZED,
    READY,
}

data class ShizukuExecResult(
    val exitCode: Int,
    val stdoutBytes: ByteArray = ByteArray(0),
    val stderr: String = "",
) {
    fun stdoutText(): String = String(stdoutBytes, StandardCharsets.UTF_8)
}

interface ShizukuRunner {
    fun queryStatus(): ShizukuBridgeStatus
    fun requestPermission(requestCode: Int = 502): Boolean
    fun execute(argv: List<String>): ShizukuExecResult
}

sealed interface ShizukuBridgeOutcome {
    data class Launched(val command: String) : ShizukuBridgeOutcome
    data object Unavailable : ShizukuBridgeOutcome
    data object PermissionRequested : ShizukuBridgeOutcome
    data class Failed(val reason: String) : ShizukuBridgeOutcome
}

sealed interface ShizukuScreenshotOutcome {
    data class Captured(val pngBytes: ByteArray) : ShizukuScreenshotOutcome
    data object Unavailable : ShizukuScreenshotOutcome
    data object PermissionRequested : ShizukuScreenshotOutcome
    data class Failed(val reason: String) : ShizukuScreenshotOutcome
}

/**
 * Binder/provider abstraction compatible with Shizuku, Shizuku-Next, and Porter.
 * NEVER queried or invoked during Tier 1 or Tier 2 launches.
 */
object DefaultShizukuRunner : ShizukuRunner {

    override fun queryStatus(): ShizukuBridgeStatus {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) return ShizukuBridgeStatus.UNAVAILABLE
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (granted) ShizukuBridgeStatus.READY else ShizukuBridgeStatus.UNAUTHORIZED
    }

    override fun requestPermission(requestCode: Int): Boolean {
        if (queryStatus() != ShizukuBridgeStatus.UNAUTHORIZED) return false
        return runCatching {
            Shizuku.requestPermission(requestCode)
            true
        }.getOrDefault(false)
    }

    override fun execute(argv: List<String>): ShizukuExecResult {
        if (queryStatus() != ShizukuBridgeStatus.READY) {
            return ShizukuExecResult(exitCode = -1, stderr = "Shizuku not ready")
        }
        return runCatching {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            )
            method.isAccessible = true
            val process = method.invoke(null, argv.toTypedArray(), null, null) as Process
            process.outputStream.close()
            val stdoutBytes = process.inputStream.use { it.readBytes() }
            val stderr = process.errorStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val code = process.waitFor()
            ShizukuExecResult(exitCode = code, stdoutBytes = stdoutBytes, stderr = stderr)
        }.getOrElse { err ->
            ShizukuExecResult(exitCode = -1, stderr = err.message ?: "Shizuku execution failed")
        }
    }
}

/**
 * On-demand Tier 3 Shizuku bridge for Accessibility / Quick-Settings-only assistants
 * and optional `screencap -p` fallback when `VoiceInteractionSession.onHandleScreenshot()` is null.
 * Hard invariant: Tier 1 and Tier 2 launches NEVER call or prompt this bridge.
 */
class ShizukuAssistantBridge(
    private val runner: ShizukuRunner = DefaultShizukuRunner,
) {
    fun currentStatus(): ShizukuBridgeStatus = runner.queryStatus()

    fun launchTier3Slot(slot: AssistantSlot): ShizukuBridgeOutcome {
        if (slot.tier != AssistantTier.TIER3_SHIZUKU_BRIDGE || !slot.launchAction.isShizukuRequired()) {
            return ShizukuBridgeOutcome.Failed("Non-Tier-3 slot rejected by Shizuku bridge")
        }
        val component = slot.normalizedComponent()
        return when (slot.launchAction) {
            SlotLaunchAction.SHIZUKU_QS_TILE -> triggerQuickSettingsTile(component)
            SlotLaunchAction.SHIZUKU_ACTIVITY -> launchExportedActivity(component)
            else -> ShizukuBridgeOutcome.Failed("Unsupported Tier 3 launch action: ${slot.launchAction.name}")
        }
    }

    fun triggerQuickSettingsTile(component: String): ShizukuBridgeOutcome {
        val argv = runCatching { ShizukuCommandFormatter.buildClickTileCommand(component) }
            .getOrElse { return ShizukuBridgeOutcome.Failed(it.message ?: "Invalid QS tile component") }
        return executeChecked(argv)
    }

    fun launchExportedActivity(component: String): ShizukuBridgeOutcome {
        val argv = runCatching { ShizukuCommandFormatter.buildAmStartCommand(component) }
            .getOrElse { return ShizukuBridgeOutcome.Failed(it.message ?: "Invalid activity component") }
        return executeChecked(argv)
    }

    fun captureScreenPngBytes(): ShizukuScreenshotOutcome {
        return when (runner.queryStatus()) {
            ShizukuBridgeStatus.UNAVAILABLE -> ShizukuScreenshotOutcome.Unavailable
            ShizukuBridgeStatus.UNAUTHORIZED -> {
                runner.requestPermission()
                ShizukuScreenshotOutcome.PermissionRequested
            }
            ShizukuBridgeStatus.READY -> {
                val res = runner.execute(ShizukuCommandFormatter.buildScreencapCommand())
                if (res.exitCode != 0) {
                    val detail = res.stderr.trim().ifEmpty { "exit=${res.exitCode}" }
                    ShizukuScreenshotOutcome.Failed("screencap failed: $detail")
                } else if (!hasPngSignature(res.stdoutBytes)) {
                    ShizukuScreenshotOutcome.Failed("screencap did not return valid PNG data")
                } else {
                    ShizukuScreenshotOutcome.Captured(res.stdoutBytes)
                }
            }
        }
    }

    private fun executeChecked(argv: List<String>): ShizukuBridgeOutcome {
        return when (runner.queryStatus()) {
            ShizukuBridgeStatus.UNAVAILABLE -> ShizukuBridgeOutcome.Unavailable
            ShizukuBridgeStatus.UNAUTHORIZED -> {
                runner.requestPermission()
                ShizukuBridgeOutcome.PermissionRequested
            }
            ShizukuBridgeStatus.READY -> {
                val res = runner.execute(argv)
                if (res.exitCode == 0) {
                    ShizukuBridgeOutcome.Launched(argv.joinToString(" "))
                } else {
                    val detail = res.stderr.trim().ifEmpty { res.stdoutText().trim() }.ifEmpty { "exit=${res.exitCode}" }
                    ShizukuBridgeOutcome.Failed("Shizuku error: $detail")
                }
            }
        }
    }

    companion object {
        private val PNG_HEADER = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )

        fun hasPngSignature(bytes: ByteArray): Boolean {
            if (bytes.size < PNG_HEADER.size) return false
            for (i in PNG_HEADER.indices) {
                if (bytes[i] != PNG_HEADER[i]) return false
            }
            return true
        }
    }
}
