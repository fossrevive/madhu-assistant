/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import dev.madhu.contract.IMadhuVoiceCallback
import dev.madhu.contract.IMadhuVoiceService
import dev.madhu.contract.VoiceEngineContract
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

sealed interface VoiceCaptureEvent {
    data class Listening(val routeLabel: String) : VoiceCaptureEvent
    data class Partial(val transcript: String) : VoiceCaptureEvent
    data class Final(val transcript: String, val routeLabel: String) : VoiceCaptureEvent
    data class PermissionNeeded(val message: String) : VoiceCaptureEvent
    data class Failed(val message: String) : VoiceCaptureEvent
    data object Idle : VoiceCaptureEvent
}

/**
 * Foreground voice capture controller routed via [VoiceEngineRouter]:
 * 1) External Madhu STT (`IMadhuVoiceService` 16 kHz PCM pipe)
 * 2) Madhumangal fallback (`IMadhuVoiceService` 16 kHz PCM pipe)
 * 3) Silent system `SpeechRecognizer` fallback
 */
class VoiceCaptureClient(
    private val context: Context,
    private val router: VoiceEngineRouter = VoiceEngineRouter(),
    private val onEvent: (VoiceCaptureEvent) -> Unit,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val active = AtomicBoolean(false)

    private var activeSpeechRecognizer: SpeechRecognizer? = null
    private var activeVoiceService: IMadhuVoiceService? = null
    private var activeConnection: ServiceConnection? = null
    private var activeSessionId: String? = null
    private var activeWritePipe: ParcelFileDescriptor.AutoCloseOutputStream? = null

    fun isListening(): Boolean = active.get()

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun startListening(languageTag: String = "en-US") {
        if (active.get()) {
            stopListening()
            return
        }
        if (!hasRecordAudioPermission()) {
            emit(VoiceCaptureEvent.PermissionNeeded("Microphone permission needed — tap to grant in Hub."))
            return
        }

        val route = router.resolveRoute(router.resolveInstalledVoicePackages(appContext))
        active.set(true)

        val bindIntent = resolvePreferredVoiceServiceIntent(route.orderedTiers)
        if (bindIntent != null && !route.isSilentSystemFallback) {
            emit(VoiceCaptureEvent.Listening("Connecting ${route.displayLabel()}..."))
            if (tryBindAidService(bindIntent, route, languageTag)) {
                return
            }
        }

        startSystemRecognizerFallback(languageTag)
    }

    fun stopListening() {
        if (!active.getAndSet(false)) return
        val sessionId = activeSessionId
        runCatching { activeSpeechRecognizer?.stopListening() }
        runCatching { activeWritePipe?.close() }
        activeWritePipe = null
        if (sessionId != null) {
            runCatching { activeVoiceService?.stopSession(sessionId) }
        }
        unbindServiceSafely()
        emit(VoiceCaptureEvent.Idle)
    }

    fun cancelListening() {
        val wasActive = active.getAndSet(false)
        val sessionId = activeSessionId
        runCatching { activeSpeechRecognizer?.cancel() }
        runCatching { activeSpeechRecognizer?.destroy() }
        activeSpeechRecognizer = null
        runCatching { activeWritePipe?.close() }
        activeWritePipe = null
        if (sessionId != null) {
            runCatching { activeVoiceService?.cancelSession(sessionId) }
        }
        unbindServiceSafely()
        if (wasActive) {
            emit(VoiceCaptureEvent.Idle)
        }
    }

    fun release() {
        cancelListening()
        audioExecutor.shutdownNow()
    }

    private fun resolvePreferredVoiceServiceIntent(
        orderedTiers: List<VoiceEngineContract.VoiceEngineTier>,
    ): Intent? {
        for (tier in orderedTiers) {
            if (tier == VoiceEngineContract.VoiceEngineTier.SYSTEM_SPEECH_RECOGNIZER) continue
            val candidate = router.resolveBindableVoiceService(appContext, tier)
            if (candidate != null) return candidate
        }
        return null
    }

    private fun tryBindAidService(
        bindIntent: Intent,
        route: VoiceRouteStatus,
        languageTag: String,
    ): Boolean {
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (!active.get()) {
                    runCatching { appContext.unbindService(this) }
                    return
                }
                val voiceService = IMadhuVoiceService.Stub.asInterface(service)
                if (voiceService == null) {
                    unbindServiceSafely()
                    startSystemRecognizerFallback(languageTag)
                    return
                }
                activeVoiceService = voiceService
                startAidlPcmSession(voiceService, route.displayLabel(), languageTag)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                activeVoiceService = null
                if (active.get()) {
                    startSystemRecognizerFallback(languageTag)
                }
            }
        }
        activeConnection = conn
        val bound = runCatching {
            appContext.bindService(bindIntent, conn, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
        if (!bound) {
            activeConnection = null
        }
        return bound
    }

    private fun startAidlPcmSession(
        voiceService: IMadhuVoiceService,
        routeLabel: String,
        languageTag: String,
    ) {
        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull()
        if (pipe == null) {
            startSystemRecognizerFallback(languageTag)
            return
        }
        val readEnd = pipe[0]
        val writeEnd = pipe[1]
        val sessionId = UUID.randomUUID().toString()
        activeSessionId = sessionId
        val callback = object : IMadhuVoiceCallback.Stub() {
            override fun onPartialResult(id: String?, transcript: String?, confidence: Float) {
                if (!active.get() || transcript.isNullOrBlank()) return
                emit(VoiceCaptureEvent.Partial(transcript))
            }

            override fun onFinalResult(id: String?, transcript: String?, confidence: Float) {
                active.set(false)
                cleanupActivePipeAndBind()
                if (!transcript.isNullOrBlank()) {
                    emit(VoiceCaptureEvent.Final(transcript, routeLabel))
                } else {
                    emit(VoiceCaptureEvent.Idle)
                }
            }

            override fun onSessionPreempted(id: String?, preemptedByPackage: String?) {
                active.set(false)
                cleanupActivePipeAndBind()
                emit(VoiceCaptureEvent.Failed("Mic preempted by ${preemptedByPackage ?: "another app"}"))
            }

            override fun onError(id: String?, errorCode: Int, message: String?) {
                val replay = router.replayBufferOnReconnect(errorCode)
                if (replay != null && active.get()) {
                    emit(VoiceCaptureEvent.Listening("$routeLabel reconnecting..."))
                } else {
                    active.set(false)
                    cleanupActivePipeAndBind()
                    startSystemRecognizerFallback(languageTag)
                }
            }
        }

        val started = runCatching {
            voiceService.startSession(readEnd, sessionId, languageTag, callback)
        }.getOrNull()
        runCatching { readEnd.close() }
        if (started == null) {
            runCatching { writeEnd.close() }
            startSystemRecognizerFallback(languageTag)
            return
        }

        emit(VoiceCaptureEvent.Listening("Listening via $routeLabel..."))
        streamAudioToPipe(writeEnd)
    }

    @SuppressLint("MissingPermission")
    private fun streamAudioToPipe(writeEnd: ParcelFileDescriptor) {
        val output = ParcelFileDescriptor.AutoCloseOutputStream(writeEnd)
        activeWritePipe = output
        audioExecutor.execute {
            val minBuf = AudioRecord.getMinBufferSize(
                VoiceEngineContract.SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(VoiceEngineContract.PIPE_READ_CHUNK_BYTES)
            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    VoiceEngineContract.SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf,
                )
            }.getOrNull()
            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { recorder?.release() }
                runCatching { output.close() }
                mainHandler.post {
                    if (active.get()) {
                        startSystemRecognizerFallback("en-US")
                    }
                }
                return@execute
            }

            val chunk = ByteArray(VoiceEngineContract.PIPE_READ_CHUNK_BYTES)
            try {
                recorder.startRecording()
                while (active.get()) {
                    val read = recorder.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        router.bufferPcmChunk(chunk, 0, read)
                        output.write(chunk, 0, read)
                    } else if (read < 0) {
                        break
                    }
                }
            } catch (_: Throwable) {
                // Pipe closed or stopped normally.
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                runCatching { output.flush() }
                runCatching { output.close() }
            }
        }
    }

    private fun startSystemRecognizerFallback(languageTag: String) {
        mainHandler.post {
            if (!hasRecordAudioPermission()) {
                active.set(false)
                emit(VoiceCaptureEvent.PermissionNeeded("Microphone permission needed — tap to grant in Hub."))
                return@post
            }
            active.set(true)
            emit(VoiceCaptureEvent.Listening("Listening via System STT..."))
            val recognizer = router.startSilentSystemFallback(
                context = appContext,
                languageTag = languageTag,
                onResult = { transcript ->
                    active.set(false)
                    activeSpeechRecognizer = null
                    if (transcript.isNotBlank()) {
                        emit(VoiceCaptureEvent.Final(transcript, "System STT"))
                    } else {
                        emit(VoiceCaptureEvent.Idle)
                    }
                },
                onFailure = {
                    active.set(false)
                    activeSpeechRecognizer = null
                    emit(VoiceCaptureEvent.Idle)
                },
            )
            if (recognizer == null) {
                active.set(false)
                emit(VoiceCaptureEvent.Failed("No voice recognition engine available on this device."))
            } else {
                activeSpeechRecognizer = recognizer
            }
        }
    }

    private fun cleanupActivePipeAndBind() {
        runCatching { activeWritePipe?.close() }
        activeWritePipe = null
        activeSessionId = null
        unbindServiceSafely()
    }

    private fun unbindServiceSafely() {
        val conn = activeConnection ?: return
        activeConnection = null
        activeVoiceService = null
        runCatching { appContext.unbindService(conn) }
    }

    private fun emit(event: VoiceCaptureEvent) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onEvent(event)
        } else {
            mainHandler.post { onEvent(event) }
        }
    }
}
