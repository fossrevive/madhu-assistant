/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dev.madhu.contract.EcosystemPackages
import dev.madhu.contract.VoiceEngineContract

data class VoiceRouteStatus(
    val activeTier: VoiceEngineContract.VoiceEngineTier,
    val orderedTiers: List<VoiceEngineContract.VoiceEngineTier>,
    val isSilentSystemFallback: Boolean,
)

/**
 * Deterministic voice engine router honoring madhu-contract priority:
 * 1) external madhu-stt -> 2) madhumangal fallback -> 3) silent system SpeechRecognizer fallback.
 * Maintains the 8-second / 256 KB foreground PcmRingBuffer for EPIPE/DeadObject replay.
 */
class VoiceEngineRouter(
    private val ringBuffer: VoiceEngineContract.PcmRingBuffer =
        VoiceEngineContract.PcmRingBuffer(VoiceEngineContract.RING_BUFFER_CAPACITY_BYTES),
) {
    fun resolveRoute(installedPackages: Set<String>): VoiceRouteStatus {
        val ordered = VoiceEngineContract.resolveEngineOrder(installedPackages)
        val primary = ordered.first()
        return VoiceRouteStatus(
            activeTier = primary,
            orderedTiers = ordered,
            isSilentSystemFallback = primary == VoiceEngineContract.VoiceEngineTier.SYSTEM_SPEECH_RECOGNIZER,
        )
    }

    fun resolveInstalledVoicePackages(context: Context): Set<String> {
        val pm = context.packageManager
        val discovered = PluginDiscoveryRegistry.discoverAll(context)
            .map { it.packageName }
            .toMutableSet()

        val sttIntent = Intent(VoiceEngineContract.ACTION_BIND_VOICE_SERVICE)
        pm.queryIntentServices(sttIntent, 0).mapNotNull { it.serviceInfo?.packageName }.forEach { pkg ->
            if (pkg == EcosystemPackages.MADHU_STT || pkg == EcosystemPackages.LEGACY_MADHU_STT) {
                discovered.add(VoiceEngineContract.VoiceEngineTier.EXTERNAL_MADHU_STT.packagePrefix)
            } else if (pkg == EcosystemPackages.MADHUMANGAL || pkg == EcosystemPackages.LEGACY_MADHUMANGAL) {
                discovered.add(VoiceEngineContract.VoiceEngineTier.MADHUMANGAL_FALLBACK.packagePrefix)
            } else {
                discovered.add(pkg)
            }
        }
        return discovered
    }

    fun bufferPcmChunk(pcmBytes: ByteArray, offset: Int = 0, length: Int = pcmBytes.size): Int =
        ringBuffer.writeNonBlocking(pcmBytes, offset, length)

    fun replayBufferOnReconnect(errorCode: Int): ByteArray? =
        if (VoiceEngineContract.shouldReconnectOnError(errorCode)) ringBuffer.snapshot() else null

    /**
     * Silent system SpeechRecognizer fallback invoked when neither external madhu-stt nor
     * madhumangal is installed/bound, avoiding noisy error prompts to the user.
     */
    fun startSilentSystemFallback(
        context: Context,
        languageTag: String = "en-US",
        onResult: (String) -> Unit,
        onFailure: (Int) -> Unit,
    ): SpeechRecognizer? {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onFailure(SpeechRecognizer.ERROR_CLIENT)
            return null
        }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onError(error: Int) {
                onFailure(error)
                recognizer.destroy()
            }

            override fun onResults(results: Bundle?) {
                val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                onResult(best)
                recognizer.destroy()
            }

            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        recognizer.startListening(intent)
        return recognizer
    }
}
