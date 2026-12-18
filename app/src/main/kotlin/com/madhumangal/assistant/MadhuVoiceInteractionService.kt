/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.view.View
import android.widget.Toast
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
    private val sessionHandoff = SessionHandoffController()
    private val voiceRouter = VoiceEngineRouter()

    private var sheetView: VoiceOverlaySheetView? = null
    private var voiceClient: VoiceCaptureClient? = null
    private var escalationRunnable: Runnable? = null
    private var escalationTriggered = false
    private var attachScreenEnabled: Boolean = repository.isAttachScreenEnabled()

    private val coordinator = ExternalLaunchCoordinator(
        hideSelf = {
            // Collapse UI before launch; defer VoiceInteractionSession.hide() until after
            // startAssistantActivity() returns so Android 14+ does not throw START_ASSISTANT_HIDDEN_SESSION.
            sheetView?.rootContainer?.visibility = View.GONE
        },
        launchTier1Or2 = { slot -> launchTier1Or2Slot(slot) },
        shizukuBridgeProvider = { ShizukuAssistantBridge.forContext(context) },
        ownPackageName = context.packageName,
        prepareBeforeHide = { slot ->
            sessionHandoff.prepareHandoffForSlot(context, slot, attachScreenEnabled)
        },
        afterLaunch = { result ->
            if (result is ExternalLaunchResult.Launched) hide()
        },
    )

    override fun onCreateContentView(): View {
        val voice = voiceClient ?: VoiceCaptureClient(context, voiceRouter) { event ->
            handleVoiceEvent(event)
        }.also { voiceClient = it }

        val view = VoiceOverlaySheetView(
            context = context,
            onClose = {
                voice.cancelListening()
                sheetView?.rootContainer?.visibility = View.GONE
                coordinator.onSystemHide()
                hide()
            },
            onVoiceToggle = { voice.startListening() },
            onCopyText = { copyCapturedText() },
            onScanQr = { dispatchQrScan() },
            onOpenHub = {
                voice.cancelListening()
                launchIntentAndHide(
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            },
            onAttachScreenChanged = { checked ->
                attachScreenEnabled = checked
                repository.setAttachScreenEnabled(checked)
            },
            onEnableAccessibility = { openAccessibilitySettings() },
            onShizukuScreencap = { triggerShizukuScreencapFallback() },
            onSlotClicked = { slot ->
                voice.cancelListening()
                val result = coordinator.launch(slot)
                if (result is ExternalLaunchResult.Failed) {
                    sheetView?.rootContainer?.visibility = View.VISIBLE
                    sheetView?.statusPillView?.text = result.reason
                }
            },
        )
        view.attachScreenSwitch.isChecked = attachScreenEnabled
        sheetView = view
        refreshOverlayHeaderAndSlots()
        return view.rootContainer
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        AssistantProxyActivity.onExternalClosedCallback = {
            coordinator.onExternalClosed()
            sessionHandoff.reset()
        }
        coordinator.onSessionReshow()
        resetScreenCaptureState()
        attachScreenEnabled = repository.isAttachScreenEnabled()
        sheetView?.attachScreenSwitch?.isChecked = attachScreenEnabled
        sheetView?.setVoiceListeningState(false)
        sheetView?.showTranscript(null)
        sheetView?.rootContainer?.visibility = View.VISIBLE
        refreshOverlayHeaderAndSlots()
    }

    override fun onHide() {
        super.onHide()
        voiceClient?.cancelListening()
        sheetView?.rootContainer?.visibility = View.GONE
        coordinator.onSystemHide()
        if (sessionHandoff.handleSystemHide(coordinator.state)) {
            cancelPendingEscalation()
            escalationTriggered = false
            sheetView?.accessibilityBtn?.visibility = View.GONE
            sheetView?.shizukuBtn?.visibility = View.GONE
        }
    }

    private fun resetScreenCaptureState() {
        cancelPendingEscalation()
        sessionHandoff.reset()
        escalationTriggered = false
        sheetView?.accessibilityBtn?.visibility = View.GONE
        sheetView?.shizukuBtn?.visibility = View.GONE
        sheetView?.statusPillView?.text = "Same-screen hub ready"
        sheetView?.showTranscript(null)
    }

    override fun onDestroy() {
        cancelPendingEscalation()
        AssistantProxyActivity.onExternalClosedCallback = null
        voiceClient?.release()
        voiceClient = null
        coordinator.reset()
        sessionHandoff.reset()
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
        sessionHandoff.updateAssistText(text)
        cancelPendingEscalation()
        sheetView?.accessibilityBtn?.visibility = View.GONE
        if (!sessionHandoff.hasVisualCapture()) {
            sheetView?.statusPillView?.text = "Screen text ready • tap an assistant, Copy Text, or QR."
        }
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        val gen = sessionHandoff.beginNewScreenshot(screenshot)
        if (screenshot != null) {
            cancelPendingEscalation()
            sheetView?.accessibilityBtn?.visibility = View.GONE
            sheetView?.shizukuBtn?.visibility = View.GONE
            sheetView?.statusPillView?.text = "Screen captured • preparing share pipe..."
            bgExecutor.execute {
                val pngBytes = QrPipeProvider.encodeBitmapToPngBytes(screenshot)
                val pipeUri = pngBytes?.let { bytes ->
                    QrPipeProvider.stagePngBytesAsPipeUri(context.packageName, bytes)
                }
                mainHandler.post {
                    sessionHandoff.applyBackgroundEncodedScreenshot(gen, pngBytes, pipeUri)
                    if (gen == sessionHandoff.captureGeneration) {
                        sheetView?.statusPillView?.text = "Screen ready • tap any assistant or Madhu QR."
                    }
                }
            }
            return
        }
        if (!sessionHandoff.latestAssistText.isNullOrBlank()) {
            sheetView?.statusPillView?.text = "Screen text ready • tap any assistant or Madhu QR."
            return
        }
        scheduleScreenReadEscalation()
    }

    private fun refreshOverlayHeaderAndSlots() {
        val route = voiceRouter.resolveRoute(voiceRouter.resolveInstalledVoicePackages(context))
        sheetView?.engineBadgeView?.text = route.displayLabel()
        val pinned = repository.loadSlots().filter { it.pinned }
        val slots = if (pinned.isNotEmpty()) {
            pinned
        } else {
            ExternalAssistantRegistry.discoverTier1Assistants(context, context.packageName).take(6)
        }
        sheetView?.renderSlots(slots)
    }

    private fun launchTier1Or2Slot(slot: AssistantSlot): Boolean {
        val preStaged = sessionHandoff.consumeStagedHandoff(slot.id)
        val uri = if (preStaged != null) {
            preStaged.screenImageUri
        } else if (attachScreenEnabled) {
            ScreenShareHandoff.prepareUriForSlot(
                context, slot, sessionHandoff.latestScreenshot,
                sessionHandoff.latestShizukuPngBytes, sessionHandoff.latestVoicePngBytes,
            )
        } else {
            null
        }
        val processText = preStaged?.processText ?: sessionHandoff.bestAvailableText()
        val intent = ExternalAssistantRegistry.buildLaunchIntent(
            context, slot, screenImageUri = uri, processText = processText, attachScreen = attachScreenEnabled,
        ) ?: return false
        if (uri != null && attachScreenEnabled) {
            runCatching { context.grantUriPermission(slot.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        return startIntentFromSession(intent)
    }

    private fun handleVoiceEvent(event: VoiceCaptureEvent) {
        when (event) {
            is VoiceCaptureEvent.Listening -> {
                sheetView?.setVoiceListeningState(true)
                sheetView?.statusPillView?.text = event.routeLabel
            }
            is VoiceCaptureEvent.Partial -> {
                sessionHandoff.updateVoiceTranscript(event.transcript)
                sheetView?.showTranscript(event.transcript)
            }
            is VoiceCaptureEvent.Final -> {
                sheetView?.setVoiceListeningState(false)
                sessionHandoff.updateVoiceTranscript(event.transcript)
                sheetView?.showTranscript(event.transcript)
                sheetView?.statusPillView?.text = "Voice captured (${event.routeLabel}) • tap an assistant."
            }
            is VoiceCaptureEvent.PermissionNeeded -> {
                sheetView?.setVoiceListeningState(false)
                sheetView?.statusPillView?.text = event.message
            }
            is VoiceCaptureEvent.Failed -> {
                sheetView?.setVoiceListeningState(false)
                sheetView?.statusPillView?.text = event.message
            }
            VoiceCaptureEvent.Idle -> sheetView?.setVoiceListeningState(false)
        }
    }

    private fun copyCapturedText() {
        val text = sessionHandoff.bestAvailableText()
        if (text.isNullOrBlank()) {
            Toast.makeText(context, "No screen text or transcript captured yet", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("Madhu Assistant Text", text))
        sheetView?.statusPillView?.text = "Copied text to clipboard"
    }

    private fun scheduleScreenReadEscalation() {
        if (escalationTriggered) return
        cancelPendingEscalation()
        val task = Runnable {
            if (sessionHandoff.latestScreenshot != null ||
                !sessionHandoff.latestAssistText.isNullOrBlank() ||
                escalationTriggered
            ) {
                return@Runnable
            }
            escalationTriggered = true
            bgExecutor.execute {
                val result = ScreenReadEscalationCoordinator(
                    AndroidScreenReadBackend(
                        context = context,
                        voiceBitmap = sessionHandoff.latestScreenshot,
                        assistText = sessionHandoff.latestAssistText,
                    ),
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
        val shizukuVisible = if (repository.isShizukuScreencapFallbackEnabled()) View.VISIBLE else View.GONE
        when (result) {
            is ScreenReadEscalationResult.Success -> {
                val payload = result.payload
                payload.screenshotPngBytes?.let { bytes ->
                    sessionHandoff.updateShizukuScreencap(bytes, QrPipeProvider.stagePngBytesAsPipeUri(context.packageName, bytes))
                }
                sessionHandoff.updateAccessibilityText(payload.screenText)
                sheetView?.accessibilityBtn?.visibility = View.GONE
                sheetView?.shizukuBtn?.visibility = View.GONE
                sheetView?.statusPillView?.text = "Screen read via ${payload.source.name}; tap any assistant or QR."
            }
            is ScreenReadEscalationResult.NeedsAccessibilityPermission -> {
                sheetView?.accessibilityBtn?.visibility = if (result.showAccessibilitySettingsAction) View.VISIBLE else View.GONE
                sheetView?.shizukuBtn?.visibility = shizukuVisible
                sheetView?.statusPillView?.text = "Screen capture unavailable; enable Madhu Accessibility for protected screens."
            }
            is ScreenReadEscalationResult.Failed -> {
                sheetView?.accessibilityBtn?.visibility = View.GONE
                sheetView?.shizukuBtn?.visibility = shizukuVisible
                sheetView?.statusPillView?.text = result.reason
            }
        }
    }

    private fun openAccessibilitySettings() =
        launchIntentAndHide(ScreenReadEscalationCoordinator.buildAccessibilitySettingsIntent())

    private fun startIntentFromSession(intent: Intent): Boolean =
        runCatching {
            startAssistantActivity(intent)
            true
        }.getOrElse {
            runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }

    private fun launchIntentAndHide(intent: Intent): Boolean {
        val launched = startIntentFromSession(intent)
        if (launched) {
            sheetView?.rootContainer?.visibility = View.GONE
            hide()
        } else {
            sheetView?.rootContainer?.visibility = View.VISIBLE
            sheetView?.statusPillView?.text = "Unable to open target activity."
            Toast.makeText(context, "Unable to open target activity", Toast.LENGTH_SHORT).show()
        }
        return launched
    }

    private fun triggerShizukuScreencapFallback() {
        sheetView?.statusPillView?.text = "Capturing screen via Shizuku..."
        bgExecutor.execute {
            val outcome = ShizukuAssistantBridge.forContext(context).captureScreenPngBytes()
            mainHandler.post {
                when (outcome) {
                    is ShizukuScreenshotOutcome.Captured -> {
                        val uri = QrPipeProvider.stagePngBytesAsPipeUri(context.packageName, outcome.pngBytes)
                        sessionHandoff.updateShizukuScreencap(outcome.pngBytes, uri)
                        sheetView?.shizukuBtn?.visibility = View.GONE
                        sheetView?.accessibilityBtn?.visibility = View.GONE
                        sheetView?.statusPillView?.text = "Shizuku screencap ready; tap an assistant or Madhu QR."
                    }
                    ShizukuScreenshotOutcome.Unavailable -> sheetView?.statusPillView?.text = "Shizuku / Shizuku-Next / Porter not running."
                    ShizukuScreenshotOutcome.PermissionRequested -> sheetView?.statusPillView?.text = "Grant Shizuku permission and tap Capture again."
                    is ShizukuScreenshotOutcome.Stopped -> sheetView?.statusPillView?.text = outcome.reason
                    is ShizukuScreenshotOutcome.NotInstalled -> sheetView?.statusPillView?.text = outcome.reason
                    is ShizukuScreenshotOutcome.Failed -> sheetView?.statusPillView?.text = outcome.reason
                }
            }
        }
    }

    private fun dispatchQrScan() {
        voiceClient?.cancelListening()
        val qrPkg = EcosystemDirectory.resolvePreferredQrPackage(context)
        if (qrPkg == null) {
            sheetView?.statusPillView?.text = "Install Madhu QR to scan screen QR codes."
            Toast.makeText(context, "Madhu QR is not installed", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = sessionHandoff.resolveOrStageQrPipeUri(context)
        if (uri != null) {
            runCatching { context.grantUriPermission(qrPkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        launchIntentAndHide(ScreenShareHandoff.buildQrScanIntent(uri, targetPackage = qrPkg))
    }
}
