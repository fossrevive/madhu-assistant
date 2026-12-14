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
    val activePackage: String? = null,
) {
    fun displayLabel(): String = when (activeTier) {
        VoiceEngineContract.VoiceEngineTier.EXTERNAL_MADHU_STT -> "Madhu STT"
        VoiceEngineContract.VoiceEngineTier.MADHUMANGAL_FALLBACK -> "Madhumangal"
        VoiceEngineContract.VoiceEngineTier.SYSTEM_SPEECH_RECOGNIZER -> "System STT"
    }
}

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
        val matchedPkg = when (primary) {
            VoiceEngineContract.VoiceEngineTier.EXTERNAL_MADHU_STT ->
                installedPackages.firstOrNull { isMadhuSttPackage(it) }
            VoiceEngineContract.VoiceEngineTier.MADHUMANGAL_FALLBACK ->
                installedPackages.firstOrNull { isMadhumangalPackage(it) }
            VoiceEngineContract.VoiceEngineTier.SYSTEM_SPEECH_RECOGNIZER -> null
        }
        return VoiceRouteStatus(
            activeTier = primary,
            orderedTiers = ordered,
            isSilentSystemFallback = primary == VoiceEngineContract.VoiceEngineTier.SYSTEM_SPEECH_RECOGNIZER,
            activePackage = matchedPkg,
        )
    }

    fun resolveInstalledVoicePackages(context: Context): Set<String> {
        val pm = context.packageManager
        val discovered = PluginDiscoveryRegistry.discoverAll(context)
            .map { it.packageName }
            .toMutableSet()

        val sttIntent = Intent(VoiceEngineContract.ACTION_BIND_VOICE_SERVICE)
        runCatching { pm.queryIntentServices(sttIntent, 0) }
            .getOrDefault(emptyList())
            .mapNotNull { it.serviceInfo?.packageName }
            .forEach { pkg -> discovered.add(pkg) }

        val candidateVoicePkgs = listOf(
            EcosystemPackages.MADHU_STT,
            "${EcosystemPackages.MADHU_STT}.beta",
            "${EcosystemPackages.MADHU_STT}.dev",
            EcosystemPackages.LEGACY_MADHU_STT,
            EcosystemPackages.MADHUMANGAL,
            EcosystemPackages.MADHUMANGAL_BETA,
            "${EcosystemPackages.MADHUMANGAL}.dev",
            EcosystemPackages.LEGACY_MADHUMANGAL,
            EcosystemPackages.LEGACY_MADHUMANGAL_BETA,
        )
        candidateVoicePkgs.forEach { pkg ->
            if (EcosystemDirectory.isPackageInstalled(pm, pkg)) {
                discovered.add(pkg)
            }
        }
        return discovered
    }

    fun resolveBindableVoiceService(
        context: Context,
        tier: VoiceEngineContract.VoiceEngineTier,
    ): Intent? {
        if (tier == VoiceEngineContract.VoiceEngineTier.SYSTEM_SPEECH_RECOGNIZER) return null
        val pm = context.packageManager
        val services = runCatching {
            pm.queryIntentServices(Intent(VoiceEngineContract.ACTION_BIND_VOICE_SERVICE), 0)
        }.getOrDefault(emptyList())
        val match = services.firstOrNull { info ->
            val pkg = info.serviceInfo?.packageName ?: return@firstOrNull false
            when (tier) {
                VoiceEngineContract.VoiceEngineTier.EXTERNAL_MADHU_STT -> isMadhuSttPackage(pkg)
                VoiceEngineContract.VoiceEngineTier.MADHUMANGAL_FALLBACK -> isMadhumangalPackage(pkg)
                VoiceEngineContract.VoiceEngineTier.SYSTEM_SPEECH_RECOGNIZER -> false
            }
        }?.serviceInfo ?: return null
        return Intent(VoiceEngineContract.ACTION_BIND_VOICE_SERVICE).apply {
            setClassName(match.packageName, match.name)
        }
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

    companion object {
        fun isMadhuSttPackage(pkg: String): Boolean =
            pkg.startsWith(EcosystemPackages.MADHU_STT) ||
                pkg.startsWith(EcosystemPackages.LEGACY_MADHU_STT) ||
                pkg.startsWith("dev.madhu.stt")

        fun isMadhumangalPackage(pkg: String): Boolean =
            pkg.startsWith(EcosystemPackages.MADHUMANGAL) ||
                pkg.startsWith(EcosystemPackages.LEGACY_MADHUMANGAL) ||
                pkg.startsWith("dev.madhu.mangal")
    }
}
