/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import java.io.ByteArrayOutputStream

enum class ScreenReadSource {
    VOICE_INTERACTION,
    ACCESSIBILITY_SERVICE,
    SHIZUKU_SCREENCAP,
}

data class ScreenReadPayload(
    val source: ScreenReadSource,
    val screenshotPngBytes: ByteArray? = null,
    val screenText: String? = null,
) {
    val hasContent: Boolean
        get() = (screenshotPngBytes != null && screenshotPngBytes.isNotEmpty()) ||
            !screenText.isNullOrBlank()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ScreenReadPayload) return false
        if (source != other.source) return false
        if (screenText != other.screenText) return false
        if (screenshotPngBytes == null && other.screenshotPngBytes != null) return false
        if (screenshotPngBytes != null && other.screenshotPngBytes == null) return false
        if (screenshotPngBytes != null && other.screenshotPngBytes != null &&
            !screenshotPngBytes.contentEquals(other.screenshotPngBytes)
        ) return false
        return true
    }

    override fun hashCode(): Int {
        var result = source.hashCode()
        result = 31 * result + (screenshotPngBytes?.contentHashCode() ?: 0)
        result = 31 * result + (screenText?.hashCode() ?: 0)
        return result
    }
}

sealed interface ScreenReadEscalationResult {
    data class Success(val payload: ScreenReadPayload) : ScreenReadEscalationResult
    data class NeedsAccessibilityPermission(
        val toastMessage: String,
        val showAccessibilitySettingsAction: Boolean = true,
    ) : ScreenReadEscalationResult

    data class Failed(val reason: String) : ScreenReadEscalationResult
}

interface ScreenReadBackend {
    fun readViaVoiceInteraction(): ScreenReadPayload?
    fun isAccessibilityGranted(): Boolean
    fun isAccessibilityServiceActive(): Boolean
    fun readViaAccessibility(): ScreenReadPayload?
    fun isShizukuInstalledAndPermitted(): Boolean
    fun captureViaShizuku(): ScreenReadPayload?
    fun showAccessibilityPermissionToast(message: String)
}

class AndroidScreenReadBackend(
    context: Context,
    private val voiceBitmap: Bitmap?,
    private val assistText: String?,
) : ScreenReadBackend {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun readViaVoiceInteraction(): ScreenReadPayload? {
        val pngBytes = voiceBitmap?.let { bmp ->
            runCatching {
                val baos = ByteArrayOutputStream()
                if (bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)) baos.toByteArray() else null
            }.getOrNull()
        }
        val payload = ScreenReadPayload(
            source = ScreenReadSource.VOICE_INTERACTION,
            screenshotPngBytes = pngBytes,
            screenText = assistText?.takeIf { it.isNotBlank() },
        )
        return payload.takeIf { it.hasContent }
    }

    override fun isAccessibilityGranted(): Boolean =
        MadhuAccessibilityService.isAccessibilityPermissionGranted(appContext)

    override fun isAccessibilityServiceActive(): Boolean =
        MadhuAccessibilityService.isServiceActive()

    override fun readViaAccessibility(): ScreenReadPayload? {
        val service = MadhuAccessibilityService.activeInstance ?: return null
        val text = service.readActiveWindowText()
        val pngBytes = service.captureScreenshotPngBytes()
        val payload = ScreenReadPayload(
            source = ScreenReadSource.ACCESSIBILITY_SERVICE,
            screenshotPngBytes = pngBytes,
            screenText = text,
        )
        return payload.takeIf { it.hasContent }
    }

    override fun isShizukuInstalledAndPermitted(): Boolean =
        ShizukuAvailabilityResolver(AndroidShizukuEnvironment(appContext)).resolveState() ==
            ShizukuAvailabilityState.INSTALLED_ALIVE_GRANTED

    override fun captureViaShizuku(): ScreenReadPayload? {
        return when (val outcome = ShizukuAssistantBridge.forContext(appContext).captureScreenPngBytes()) {
            is ShizukuScreenshotOutcome.Captured ->
                ScreenReadPayload(
                    source = ScreenReadSource.SHIZUKU_SCREENCAP,
                    screenshotPngBytes = outcome.pngBytes,
                    screenText = null,
                )
            else -> null
        }
    }

    override fun showAccessibilityPermissionToast(message: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
        } else {
            mainHandler.post {
                Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
            }
        }
    }
}

/**
 * Coordinates screen reading with strict try-without-accessibility-first priority:
 * (a) VoiceInteractionSession.onHandleScreenshot() + AssistStructure
 * (b) Opt-in MadhuAccessibilityService (only if granted & active)
 * (c) Shizuku `screencap -p` (only if installed & permitted)
 * (d) Toast + 1-tap Settings.ACTION_ACCESSIBILITY_SETTINGS when still failing and ungranted
 */
class ScreenReadEscalationCoordinator(
    private val backend: ScreenReadBackend,
) {
    fun escalate(): ScreenReadEscalationResult {
        val voicePayload = backend.readViaVoiceInteraction()
        if (voicePayload != null && voicePayload.hasContent) {
            return ScreenReadEscalationResult.Success(voicePayload)
        }

        val accessibilityGranted = backend.isAccessibilityGranted()
        if (accessibilityGranted && backend.isAccessibilityServiceActive()) {
            val a11yPayload = backend.readViaAccessibility()
            if (a11yPayload != null && a11yPayload.hasContent) {
                return ScreenReadEscalationResult.Success(a11yPayload)
            }
        }

        if (backend.isShizukuInstalledAndPermitted()) {
            val shizukuPayload = backend.captureViaShizuku()
            if (shizukuPayload != null && shizukuPayload.hasContent) {
                return ScreenReadEscalationResult.Success(shizukuPayload)
            }
        }

        if (!accessibilityGranted) {
            backend.showAccessibilityPermissionToast(ACCESSIBILITY_PERMISSION_TOAST)
            return ScreenReadEscalationResult.NeedsAccessibilityPermission(
                toastMessage = ACCESSIBILITY_PERMISSION_TOAST,
                showAccessibilitySettingsAction = true,
            )
        }

        return ScreenReadEscalationResult.Failed(
            reason = "Screen reading unavailable even with Accessibility permission enabled.",
        )
    }

    companion object {
        const val ACCESSIBILITY_PERMISSION_TOAST =
            "Could not read this screen automatically. Enable Madhu Accessibility permission to read protected screens."

        fun buildAccessibilitySettingsIntent(): Intent =
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun extractAssistStructureText(structure: AssistStructure?, maxNodes: Int = 500): String? {
            if (structure == null || structure.windowNodeCount <= 0) return null
            val lines = LinkedHashSet<String>()
            val queue = ArrayDeque<AssistStructure.ViewNode>()
            for (w in 0 until structure.windowNodeCount) {
                structure.getWindowNodeAt(w).rootViewNode?.let { queue.add(it) }
            }
            var visited = 0
            while (queue.isNotEmpty() && visited < maxNodes) {
                val node = queue.removeFirst()
                visited++
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    lines.add(text)
                } else if (desc.isNotEmpty()) {
                    lines.add(desc)
                }
                for (i in 0 until node.childCount) {
                    if (visited + queue.size >= maxNodes) break
                    node.getChildAt(i)?.let { queue.add(it) }
                }
            }
            return lines.joinToString("\n").takeIf { it.isNotBlank() }
        }
    }
}
