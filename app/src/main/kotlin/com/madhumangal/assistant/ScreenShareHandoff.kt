/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import dev.madhu.contract.ScreenQrContract
import java.io.File
import java.io.FileOutputStream

/**
 * Stages `VoiceInteractionSession.onHandleScreenshot()` bitmaps (or optional Shizuku `screencap -p`
 * fallback bytes) either via in-RAM `QrPipeProvider` or `FileProvider` for `ACTION_SEND` image shares.
 */
object ScreenShareHandoff {

    private const val SHARED_DIR_NAME = "shared_screens"
    private const val MAX_CACHE_AGE_MS = 5 * 60 * 1000L

    fun stageBitmapForFileProvider(context: Context, bitmap: Bitmap): Uri? =
        runCatching {
            val file = allocateTempPngFile(context)
            FileOutputStream(file).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    return null
                }
                out.flush()
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()

    fun stagePngBytesForFileProvider(context: Context, pngBytes: ByteArray): Uri? =
        runCatching {
            if (!ShizukuAssistantBridge.hasPngSignature(pngBytes)) return null
            val file = allocateTempPngFile(context)
            FileOutputStream(file).use { out ->
                out.write(pngBytes)
                out.flush()
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()

    fun prepareUriForSlot(
        context: Context,
        slot: AssistantSlot,
        bitmap: Bitmap?,
        shizukuPngBytes: ByteArray?,
        precomputedPngBytes: ByteArray? = null,
    ): Uri? {
        val effectivePngBytes = precomputedPngBytes ?: shizukuPngBytes
        val isQrPipeTarget = slot.launchAction == SlotLaunchAction.MADHU_PLUGIN &&
            slot.intentAction == ScreenQrContract.ACTION_SCAN_SCREEN_QR
        if (isQrPipeTarget) {
            return when {
                effectivePngBytes != null -> QrPipeProvider.stagePngBytesAsPipeUri(context.packageName, effectivePngBytes)
                bitmap != null -> QrPipeProvider.stageBitmapAsPipeUri(context.packageName, bitmap)
                else -> null
            }
        }
        if (slot.supportsImageShare || slot.launchAction == SlotLaunchAction.SEND_IMAGE) {
            return when {
                effectivePngBytes != null -> stagePngBytesForFileProvider(context, effectivePngBytes)
                bitmap != null -> stageBitmapForFileProvider(context, bitmap)
                else -> null
            }
        }
        return null
    }

    fun buildLaunchIntent(
        context: Context,
        slot: AssistantSlot,
        screenImageUri: Uri? = null,
        processText: String? = null,
        attachScreen: Boolean = slot.attachScreenDefault,
    ): Intent? {
        if (slot.tier == AssistantTier.TIER3_SHIZUKU_BRIDGE || slot.launchAction.isShizukuRequired()) {
            return null
        }
        if (slot.launchAction == SlotLaunchAction.MADHU_PLUGIN &&
            slot.intentAction == ScreenQrContract.ACTION_SCAN_SCREEN_QR &&
            attachScreen &&
            screenImageUri != null
        ) {
            return Intent(ScreenQrContract.ACTION_SCAN_SCREEN_QR).apply {
                setPackage(slot.packageName)
                type = ScreenQrContract.MIME_TYPE_PNG
                clipData = ClipData.newRawUri("screen_qr", screenImageUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(ScreenQrContract.EXTRA_STREAM, screenImageUri)
                putExtra(ScreenQrContract.EXTRA_PIPE_URI, screenImageUri.toString())
            }
        }
        if (attachScreen && screenImageUri != null && (slot.supportsImageShare || slot.launchAction == SlotLaunchAction.SEND_IMAGE)) {
            return Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                setPackage(slot.packageName)
                if (slot.launchAction == SlotLaunchAction.SEND_IMAGE && slot.componentName.isNotBlank()) {
                    component = ExternalAssistantRegistry.resolveComponentName(slot.packageName, slot.componentName)
                }
                clipData = ClipData.newRawUri("screen_share", screenImageUri)
                putExtra(Intent.EXTRA_STREAM, screenImageUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        if (!processText.isNullOrBlank() && slot.launchAction == SlotLaunchAction.PROCESS_TEXT) {
            return Intent(Intent.ACTION_PROCESS_TEXT).apply {
                type = "text/plain"
                setPackage(slot.packageName)
                if (slot.componentName.isNotBlank()) {
                    component = ExternalAssistantRegistry.resolveComponentName(slot.packageName, slot.componentName)
                }
                putExtra(Intent.EXTRA_PROCESS_TEXT, processText)
                putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        if (!processText.isNullOrBlank() && slot.launchAction == SlotLaunchAction.SEND_TEXT) {
            return Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                setPackage(slot.packageName)
                putExtra(Intent.EXTRA_TEXT, processText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val explicitAction = slot.intentAction.ifBlank {
            when (slot.launchAction) {
                SlotLaunchAction.ASSIST -> Intent.ACTION_ASSIST
                SlotLaunchAction.VOICE_COMMAND -> Intent.ACTION_VOICE_COMMAND
                else -> Intent.ACTION_MAIN
            }
        }
        return when {
            slot.tier == AssistantTier.TIER2_EXPORTED_ACTIVITY && slot.componentName.isNotBlank() ->
                Intent(explicitAction).apply {
                    component = ExternalAssistantRegistry.resolveComponentName(slot.packageName, slot.componentName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            slot.launchAction == SlotLaunchAction.VOICE_INTERACTION_SERVICE ||
                slot.launchAction == SlotLaunchAction.SEND_IMAGE ||
                slot.launchAction == SlotLaunchAction.SEND_TEXT ||
                slot.launchAction == SlotLaunchAction.PROCESS_TEXT ->
                context.packageManager.getLaunchIntentForPackage(slot.packageName)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ?: Intent(Intent.ACTION_ASSIST).setPackage(slot.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            else ->
                Intent(explicitAction).apply {
                    setPackage(slot.packageName)
                    if (slot.componentName.isNotBlank() &&
                        (slot.launchAction == SlotLaunchAction.ASSIST || slot.launchAction == SlotLaunchAction.VOICE_COMMAND)
                    ) {
                        component = ExternalAssistantRegistry.resolveComponentName(slot.packageName, slot.componentName)
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
        }
    }

    fun buildQrScanIntent(pipeUri: Uri?, targetPackage: String? = null): Intent =
        if (pipeUri != null) {
            Intent(ScreenQrContract.ACTION_SCAN_SCREEN_QR).apply {
                if (!targetPackage.isNullOrBlank()) setPackage(targetPackage)
                type = ScreenQrContract.MIME_TYPE_PNG
                clipData = ClipData.newRawUri("screen_qr", pipeUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(ScreenQrContract.EXTRA_STREAM, pipeUri)
                putExtra(ScreenQrContract.EXTRA_PIPE_URI, pipeUri.toString())
            }
        } else {
            Intent(ScreenQrContract.ACTION_SCAN_SCREEN_QR).apply {
                if (!targetPackage.isNullOrBlank()) setPackage(targetPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

    private fun allocateTempPngFile(context: Context): File {
        val dir = File(context.cacheDir, SHARED_DIR_NAME).apply { mkdirs() }
        pruneStaleFiles(dir)
        return File(dir, "screen_${System.currentTimeMillis()}.png")
    }

    private fun pruneStaleFiles(dir: File) {
        val cutoff = System.currentTimeMillis() - MAX_CACHE_AGE_MS
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }
}
