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
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import dev.madhu.contract.ScreenQrContract

class MadhuVoiceInteractionService : VoiceInteractionService()

class MadhuVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        MadhuVoiceInteractionSession(this)
}

class MadhuVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    private var statusView: TextView? = null
    private var latestPipeUri: Uri? = null

    override fun onCreateContentView(): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
            setBackgroundColor(0xFF0F141C.toInt())
        }
        statusView = TextView(context).apply {
            text = "Madhu Assistant Hub ready"
            setTextColor(0xFFF8FAFC.toInt())
            textSize = 15f
        }
        val scanQrBtn = Button(context).apply {
            text = "Send Screen to Madhu QR"
            setOnClickListener { dispatchQrScan() }
        }
        val openHubBtn = Button(context).apply {
            text = "Open Assistant Hub"
            setOnClickListener {
                val intent = Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startAssistantActivity(intent) }.onFailure { context.startActivity(intent) }
                finish()
            }
        }
        root.addView(statusView)
        root.addView(scanQrBtn)
        root.addView(openHubBtn)
        return root
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        if (screenshot == null) {
            statusView?.text = "Screenshot unavailable (check FLAG_SECURE or assistant settings)."
            return
        }
        latestPipeUri = QrPipeProvider.stageBitmapAsPipeUri(BuildConfig.APPLICATION_ID, screenshot)
        statusView?.text = "Screen PNG staged on openPipeHelper; tap Send Screen to Madhu QR."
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
        runCatching { startAssistantActivity(intent) }.onFailure {
            runCatching { context.startActivity(intent) }
        }
        finish()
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
