/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import dev.madhu.contract.ScreenQrContract
import java.util.concurrent.Executors

class MadhuVoiceInteractionService : VoiceInteractionService()

class MadhuVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        MadhuVoiceInteractionSession(this)
}

class MadhuVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    private val repository = AssistantSlotRepository(SharedPrefsSlotStorage(context))
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bgExecutor = Executors.newSingleThreadExecutor()

    private var overlayRoot: LinearLayout? = null
    private var slotsContainer: LinearLayout? = null
    private var statusView: TextView? = null
    private var attachScreenSwitch: Switch? = null
    private var shizukuScreencapBtn: Button? = null

    private var latestScreenshot: Bitmap? = null
    private var latestShizukuPngBytes: ByteArray? = null
    private var latestPipeUri: Uri? = null
    private var attachScreenEnabled: Boolean = repository.isAttachScreenEnabled()

    private val coordinator = ExternalLaunchCoordinator(
        hideSelf = {
            overlayRoot?.visibility = View.GONE
            hide()
        },
        launchTier1Or2 = { slot -> launchTier1Or2Slot(slot) },
        shizukuBridgeProvider = { ShizukuAssistantBridge() },
        ownPackageName = context.packageName,
    )

    override fun onCreateContentView(): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
            setBackgroundColor(0xFF0F141C.toInt())
        }
        overlayRoot = root

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val titleView = TextView(context).apply {
            text = "Madhu Assistant Hub"
            setTextColor(0xFFF8FAFC.toInt())
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = Button(context).apply {
            text = "Close"
            setOnClickListener {
                overlayRoot?.visibility = View.GONE
                coordinator.onSystemHide()
                hide()
            }
        }
        headerRow.addView(titleView)
        headerRow.addView(closeBtn)

        statusView = TextView(context).apply {
            text = "Same-screen hub ready"
            setTextColor(0xFF94A3B8.toInt())
            textSize = 13f
        }

        attachScreenSwitch = Switch(context).apply {
            text = "Attach Screen"
            setTextColor(0xFFE2E8F0.toInt())
            isChecked = attachScreenEnabled
            setOnCheckedChangeListener { _, checked ->
                attachScreenEnabled = checked
                repository.setAttachScreenEnabled(checked)
            }
        }

        shizukuScreencapBtn = Button(context).apply {
            text = "Capture Screen (Shizuku Fallback)"
            visibility = View.GONE
            setOnClickListener { triggerShizukuScreencapFallback() }
        }

        slotsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scanQrBtn = Button(context).apply {
            text = "Send Screen to Madhu QR"
            setOnClickListener { dispatchQrScan() }
        }
        val openHubBtn = Button(context).apply {
            text = "Manage Slots"
            setOnClickListener {
                overlayRoot?.visibility = View.GONE
                val intent = Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startAssistantActivity(intent) }.onFailure { context.startActivity(intent) }
                hide()
            }
        }

        root.addView(headerRow)
        root.addView(statusView)
        root.addView(attachScreenSwitch)
        root.addView(shizukuScreencapBtn)
        root.addView(slotsContainer)
        root.addView(scanQrBtn)
        root.addView(openHubBtn)
        refreshOverlaySlots()
        return root
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        AssistantProxyActivity.onExternalClosedCallback = { coordinator.onExternalClosed() }
        coordinator.onSessionReshow()
        attachScreenEnabled = repository.isAttachScreenEnabled()
        attachScreenSwitch?.isChecked = attachScreenEnabled
        overlayRoot?.visibility = View.VISIBLE
        refreshOverlaySlots()
    }

    override fun onHide() {
        super.onHide()
        overlayRoot?.visibility = View.GONE
        coordinator.onSystemHide()
        latestScreenshot = null
        latestShizukuPngBytes = null
        latestPipeUri = null
        shizukuScreencapBtn?.visibility = View.GONE
    }

    override fun onDestroy() {
        AssistantProxyActivity.onExternalClosedCallback = null
        coordinator.reset()
        bgExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        latestScreenshot = screenshot
        if (screenshot == null) {
            statusView?.text = "Screen capture unavailable (FLAG_SECURE or system setting)."
            shizukuScreencapBtn?.visibility =
                if (repository.isShizukuScreencapFallbackEnabled()) View.VISIBLE else View.GONE
            return
        }
        shizukuScreencapBtn?.visibility = View.GONE
        latestPipeUri = QrPipeProvider.stageBitmapAsPipeUri(context.packageName, screenshot)
        statusView?.text = "Screen captured; tap any assistant or Madhu QR."
    }

    private fun refreshOverlaySlots() {
        val container = slotsContainer ?: return
        container.removeAllViews()
        val pinned = repository.loadSlots().filter { it.pinned }
        val slots = if (pinned.isNotEmpty()) {
            pinned
        } else {
            ExternalAssistantRegistry.discoverTier1Assistants(context, context.packageName).take(5)
        }
        for (slot in slots) {
            val tierTag = when (slot.tier) {
                AssistantTier.TIER1_NATIVE_ASSIST -> "T1"
                AssistantTier.TIER2_EXPORTED_ACTIVITY -> "T2"
                AssistantTier.TIER3_SHIZUKU_BRIDGE -> "T3"
            }
            val btn = Button(context).apply {
                text = "${slot.displayName} [$tierTag]"
                setOnClickListener {
                    val result = coordinator.launch(slot)
                    if (result is ExternalLaunchResult.Failed) {
                        statusView?.text = result.reason
                    }
                }
            }
            container.addView(btn)
        }
    }

    private fun launchTier1Or2Slot(slot: AssistantSlot): Boolean {
        val uri = if (attachScreenEnabled) {
            ScreenShareHandoff.prepareUriForSlot(context, slot, latestScreenshot, latestShizukuPngBytes)
        } else {
            null
        }
        val intent = ExternalAssistantRegistry.buildLaunchIntent(
            context = context,
            slot = slot,
            screenImageUri = uri,
            attachScreen = attachScreenEnabled,
        ) ?: return false
        return runCatching {
            startAssistantActivity(intent)
            true
        }.getOrElse {
            runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }

    private fun triggerShizukuScreencapFallback() {
        statusView?.text = "Capturing screen via Shizuku..."
        bgExecutor.execute {
            val outcome = ShizukuAssistantBridge().captureScreenPngBytes()
            mainHandler.post {
                when (outcome) {
                    is ShizukuScreenshotOutcome.Captured -> {
                        latestShizukuPngBytes = outcome.pngBytes
                        latestPipeUri = QrPipeProvider.stagePngBytesAsPipeUri(context.packageName, outcome.pngBytes)
                        shizukuScreencapBtn?.visibility = View.GONE
                        statusView?.text = "Shizuku screencap ready; tap an assistant or Madhu QR."
                    }
                    ShizukuScreenshotOutcome.Unavailable -> {
                        statusView?.text = "Shizuku / Shizuku-Next / Porter not running."
                    }
                    ShizukuScreenshotOutcome.PermissionRequested -> {
                        statusView?.text = "Grant Shizuku permission and tap Capture again."
                    }
                    is ShizukuScreenshotOutcome.Failed -> {
                        statusView?.text = outcome.reason
                    }
                }
            }
        }
    }

    private fun dispatchQrScan() {
        val uri = latestPipeUri
        val intent = if (uri != null) {
            Intent(ScreenQrContract.ACTION_SCAN_SCREEN_QR).apply {
                type = ScreenQrContract.MIME_TYPE_PNG
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(ScreenQrContract.EXTRA_STREAM, uri)
                putExtra(ScreenQrContract.EXTRA_PIPE_URI, uri.toString())
            }
        } else {
            Intent(ScreenQrContract.ACTION_SCAN_SCREEN_QR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        overlayRoot?.visibility = View.GONE
        hide()
        runCatching { startAssistantActivity(intent) }.onFailure {
            runCatching { context.startActivity(intent) }
        }
    }
}

class MadhuFallbackRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        runCatching { listener?.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY) }
    }

    override fun onStopListening(listener: Callback?) {
        runCatching { listener?.error(SpeechRecognizer.ERROR_NO_MATCH) }
    }

    override fun onCancel(listener: Callback?) = Unit
}
