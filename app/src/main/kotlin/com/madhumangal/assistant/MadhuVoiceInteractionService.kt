/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.app.assist.AssistContent
import android.app.assist.AssistStructure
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
    private var accessibilitySettingsBtn: Button? = null
    private var shizukuScreencapBtn: Button? = null

    private var latestScreenshot: Bitmap? = null
    private var latestShizukuPngBytes: ByteArray? = null
    private var latestPipeUri: Uri? = null
    private var latestAssistText: String? = null
    private var latestAccessibilityText: String? = null
    private var escalationRunnable: Runnable? = null
    private var escalationTriggered = false
    private var attachScreenEnabled: Boolean = repository.isAttachScreenEnabled()

    private val coordinator = ExternalLaunchCoordinator(
        hideSelf = {
            overlayRoot?.visibility = View.GONE
            hide()
        },
        launchTier1Or2 = { slot -> launchTier1Or2Slot(slot) },
        shizukuBridgeProvider = { ShizukuAssistantBridge.forContext(context) },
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

        accessibilitySettingsBtn = Button(context).apply {
            text = "Enable Madhu Accessibility (Settings)"
            visibility = View.GONE
            setOnClickListener { openAccessibilitySettings() }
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
                launchIntentAndHide(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }

        root.addView(headerRow)
        root.addView(statusView)
        root.addView(attachScreenSwitch)
        root.addView(accessibilitySettingsBtn)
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
        resetScreenCaptureState()
        attachScreenEnabled = repository.isAttachScreenEnabled()
        attachScreenSwitch?.isChecked = attachScreenEnabled
        overlayRoot?.visibility = View.VISIBLE
        refreshOverlaySlots()
    }

    override fun onHide() {
        super.onHide()
        overlayRoot?.visibility = View.GONE
        coordinator.onSystemHide()
        resetScreenCaptureState()
    }

    private fun resetScreenCaptureState() {
        cancelPendingEscalation()
        latestScreenshot = null
        latestShizukuPngBytes = null
        latestPipeUri = null
        latestAssistText = null
        latestAccessibilityText = null
        escalationTriggered = false
        accessibilitySettingsBtn?.visibility = View.GONE
        shizukuScreencapBtn?.visibility = View.GONE
    }

    override fun onDestroy() {
        cancelPendingEscalation()
        AssistantProxyActivity.onExternalClosedCallback = null
        coordinator.reset()
        bgExecutor.shutdownNow()
        super.onDestroy()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onHandleAssist(data: Bundle?, structure: AssistStructure?, content: AssistContent?) {
        super.onHandleAssist(data, structure, content)
        handleAssistStructure(structure)
    }

    override fun onHandleAssist(state: AssistState) {
        handleAssistStructure(state.assistStructure)
    }

    private fun handleAssistStructure(structure: AssistStructure?) {
        val text = ScreenReadEscalationCoordinator.extractAssistStructureText(structure) ?: return
        latestAssistText = text
        cancelPendingEscalation()
        accessibilitySettingsBtn?.visibility = View.GONE
        if (latestScreenshot == null && latestShizukuPngBytes == null) {
            statusView?.text = "Screen text captured via Assist; tap any assistant or Madhu QR."
        }
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        latestScreenshot = screenshot
        if (screenshot != null) {
            cancelPendingEscalation()
            accessibilitySettingsBtn?.visibility = View.GONE
            shizukuScreencapBtn?.visibility = View.GONE
            latestPipeUri = QrPipeProvider.stageBitmapAsPipeUri(context.packageName, screenshot)
            statusView?.text = "Screen captured; tap any assistant or Madhu QR."
            return
        }
        if (!latestAssistText.isNullOrBlank()) {
            statusView?.text = "Screen text captured via Assist; tap any assistant or Madhu QR."
            return
        }
        scheduleScreenReadEscalation()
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
            processText = latestAssistText ?: latestAccessibilityText,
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

    private fun scheduleScreenReadEscalation() {
        if (escalationTriggered) return
        cancelPendingEscalation()
        val task = Runnable {
            if (latestScreenshot != null || !latestAssistText.isNullOrBlank() || escalationTriggered) {
                return@Runnable
            }
            escalationTriggered = true
            bgExecutor.execute {
                val result = ScreenReadEscalationCoordinator(
                    AndroidScreenReadBackend(context, latestScreenshot, latestAssistText),
                ).escalate()
                mainHandler.post { applyEscalationResult(result) }
            }
        }
        escalationRunnable = task
        mainHandler.postDelayed(task, 120L)
    }

    private fun cancelPendingEscalation() {
        escalationRunnable?.let { mainHandler.removeCallbacks(it) }
        escalationRunnable = null
    }

    private fun applyEscalationResult(result: ScreenReadEscalationResult) {
        when (result) {
            is ScreenReadEscalationResult.Success -> {
                val payload = result.payload
                if (payload.screenshotPngBytes != null) {
                    latestShizukuPngBytes = payload.screenshotPngBytes
                    latestPipeUri = QrPipeProvider.stagePngBytesAsPipeUri(context.packageName, payload.screenshotPngBytes)
                }
                if (!payload.screenText.isNullOrBlank()) {
                    latestAccessibilityText = payload.screenText
                }
                accessibilitySettingsBtn?.visibility = View.GONE
                shizukuScreencapBtn?.visibility = View.GONE
                statusView?.text = "Screen read via ${payload.source.name}; tap any assistant or Madhu QR."
            }
            is ScreenReadEscalationResult.NeedsAccessibilityPermission -> {
                accessibilitySettingsBtn?.visibility =
                    if (result.showAccessibilitySettingsAction) View.VISIBLE else View.GONE
                shizukuScreencapBtn?.visibility =
                    if (repository.isShizukuScreencapFallbackEnabled()) View.VISIBLE else View.GONE
                statusView?.text = "Screen capture unavailable; enable Madhu Accessibility for protected screens."
            }
            is ScreenReadEscalationResult.Failed -> {
                accessibilitySettingsBtn?.visibility = View.GONE
                shizukuScreencapBtn?.visibility =
                    if (repository.isShizukuScreencapFallbackEnabled()) View.VISIBLE else View.GONE
                statusView?.text = result.reason
            }
        }
    }

    private fun openAccessibilitySettings() {
        launchIntentAndHide(ScreenReadEscalationCoordinator.buildAccessibilitySettingsIntent())
    }

    private fun launchIntentAndHide(intent: Intent) {
        overlayRoot?.visibility = View.GONE
        hide()
        runCatching { startAssistantActivity(intent) }.onFailure {
            runCatching { context.startActivity(intent) }
        }
    }

    private fun triggerShizukuScreencapFallback() {
        statusView?.text = "Capturing screen via Shizuku..."
        bgExecutor.execute {
            val outcome = ShizukuAssistantBridge.forContext(context).captureScreenPngBytes()
            mainHandler.post {
                when (outcome) {
                    is ShizukuScreenshotOutcome.Captured -> {
                        latestShizukuPngBytes = outcome.pngBytes
                        latestPipeUri = QrPipeProvider.stagePngBytesAsPipeUri(context.packageName, outcome.pngBytes)
                        shizukuScreencapBtn?.visibility = View.GONE
                        accessibilitySettingsBtn?.visibility = View.GONE
                        statusView?.text = "Shizuku screencap ready; tap an assistant or Madhu QR."
                    }
                    ShizukuScreenshotOutcome.Unavailable -> {
                        statusView?.text = "Shizuku / Shizuku-Next / Porter not running."
                    }
                    ShizukuScreenshotOutcome.PermissionRequested -> {
                        statusView?.text = "Grant Shizuku permission and tap Capture again."
                    }
                    is ShizukuScreenshotOutcome.Stopped, is ShizukuScreenshotOutcome.NotInstalled -> {
                        statusView?.text = if (outcome is ShizukuScreenshotOutcome.Stopped) {
                            outcome.reason
                        } else {
                            (outcome as ShizukuScreenshotOutcome.NotInstalled).reason
                        }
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
        launchIntentAndHide(intent)
    }
}
