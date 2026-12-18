/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri

data class StagedScreenHandoff(
    val slotId: String,
    val screenImageUri: Uri?,
    val processText: String?,
)

/**
 * Holds captured screen/voice state for [MadhuVoiceInteractionSession] and guarantees
 * that screenshot URIs and text are snapshotted BEFORE `hideSelf()` fires `onHide()`,
 * and are NOT cleared when `onHide()` occurs during [CoordinatorState.HiddenForExternalApp].
 */
class SessionHandoffController {

    @Volatile
    var captureGeneration: Long = 0L
        private set

    var latestScreenshot: Bitmap? = null
        private set
    var latestVoicePngBytes: ByteArray? = null
        private set
    var latestShizukuPngBytes: ByteArray? = null
        private set
    var latestPipeUri: Uri? = null
        private set
    var latestAssistText: String? = null
        private set
    var latestAccessibilityText: String? = null
        private set
    var latestVoiceTranscript: String? = null
        private set
    var stagedHandoff: StagedScreenHandoff? = null
        private set

    fun beginNewScreenshot(bitmap: Bitmap?): Long {
        val gen = ++captureGeneration
        latestScreenshot = bitmap
        if (bitmap == null) {
            latestVoicePngBytes = null
            latestPipeUri = null
        }
        return gen
    }

    fun applyBackgroundEncodedScreenshot(generation: Long, pngBytes: ByteArray?, pipeUri: Uri?) {
        if (generation != captureGeneration) return
        latestVoicePngBytes = pngBytes
        latestPipeUri = pipeUri
    }

    fun updateShizukuScreencap(pngBytes: ByteArray, pipeUri: Uri) {
        latestShizukuPngBytes = pngBytes
        latestPipeUri = pipeUri
    }

    fun updateAssistText(text: String?) {
        if (!text.isNullOrBlank()) {
            latestAssistText = text
        }
    }

    fun updateAccessibilityText(text: String?) {
        if (!text.isNullOrBlank()) {
            latestAccessibilityText = text
        }
    }

    fun updateVoiceTranscript(transcript: String?) {
        if (!transcript.isNullOrBlank()) {
            latestVoiceTranscript = transcript.trim()
        }
    }

    fun bestAvailableText(): String? =
        latestVoiceTranscript?.takeIf { it.isNotBlank() }
            ?: latestAssistText?.takeIf { it.isNotBlank() }
            ?: latestAccessibilityText?.takeIf { it.isNotBlank() }

    fun hasVisualCapture(): Boolean =
        latestScreenshot != null || latestVoicePngBytes != null || latestShizukuPngBytes != null

    /**
     * Returns an existing or freshly staged in-RAM PNG pipe URI for QR scanning.
     */
    fun resolveOrStageQrPipeUri(context: Context): Uri? =
        latestPipeUri
            ?: latestVoicePngBytes?.let { QrPipeProvider.stagePngBytesAsPipeUri(context.packageName, it) }
            ?: latestShizukuPngBytes?.let { QrPipeProvider.stagePngBytesAsPipeUri(context.packageName, it) }
            ?: latestScreenshot?.let { QrPipeProvider.stageBitmapAsPipeUri(context.packageName, it) }

    /**
     * Snapshots and stages the share URI + text for [slot] BEFORE `hideSelf()` runs.
     */
    fun prepareHandoffForSlot(
        context: Context,
        slot: AssistantSlot,
        attachScreenEnabled: Boolean,
        uriPreparer: (Context, AssistantSlot, Bitmap?, ByteArray?, ByteArray?) -> Uri? =
            ScreenShareHandoff::prepareUriForSlot,
    ): StagedScreenHandoff {
        val uri = if (attachScreenEnabled) {
            uriPreparer(context, slot, latestScreenshot, latestShizukuPngBytes, latestVoicePngBytes)
        } else {
            null
        }
        val handoff = StagedScreenHandoff(
            slotId = slot.id,
            screenImageUri = uri,
            processText = bestAvailableText(),
        )
        stagedHandoff = handoff
        return handoff
    }

    fun consumeStagedHandoff(slotId: String): StagedScreenHandoff? {
        val current = stagedHandoff ?: return null
        if (current.slotId != slotId) return null
        stagedHandoff = null
        return current
    }

    fun shouldPreserveStateOnHide(coordinatorState: CoordinatorState): Boolean =
        coordinatorState is CoordinatorState.HiddenForExternalApp

    /**
     * Clears capture state on `onHide()` ONLY when NOT actively handing off to an external app.
     */
    fun handleSystemHide(coordinatorState: CoordinatorState): Boolean {
        if (shouldPreserveStateOnHide(coordinatorState)) {
            return false
        }
        reset()
        return true
    }

    fun reset() {
        captureGeneration++
        latestScreenshot = null
        latestVoicePngBytes = null
        latestShizukuPngBytes = null
        latestPipeUri = null
        latestAssistText = null
        latestAccessibilityText = null
        latestVoiceTranscript = null
        stagedHandoff = null
    }
}
