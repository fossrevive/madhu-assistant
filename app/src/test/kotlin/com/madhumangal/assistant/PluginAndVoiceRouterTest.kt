/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import dev.madhu.contract.PluginMetadataContract
import dev.madhu.contract.VoiceEngineContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginAndVoiceRouterTest {

    @Test
    fun `resolves deterministic voice engine priority and silent system STT fallback`() {
        val router = VoiceEngineRouter()

        val emptyRoute = router.resolveRoute(emptySet())
        assertEquals(VoiceEngineContract.VoiceEngineTier.SYSTEM_SPEECH_RECOGNIZER, emptyRoute.activeTier)
        assertTrue(emptyRoute.isSilentSystemFallback)

        val fallbackRoute = router.resolveRoute(setOf("dev.madhu.mangal"))
        assertEquals(VoiceEngineContract.VoiceEngineTier.MADHUMANGAL_FALLBACK, fallbackRoute.activeTier)
        assertFalse(fallbackRoute.isSilentSystemFallback)

        val sttRoute = router.resolveRoute(setOf("dev.madhu.mangal", "dev.madhu.stt"))
        assertEquals(VoiceEngineContract.VoiceEngineTier.EXTERNAL_MADHU_STT, sttRoute.activeTier)
        assertFalse(sttRoute.isSilentSystemFallback)
        assertEquals("Madhu STT", sttRoute.displayLabel())

        val betaSttRoute = router.resolveRoute(
            setOf("io.github.fossrevive.madhumangal.beta", "io.github.fossrevive.stt.dev"),
        )
        assertEquals(VoiceEngineContract.VoiceEngineTier.EXTERNAL_MADHU_STT, betaSttRoute.activeTier)
        assertEquals("io.github.fossrevive.stt.dev", betaSttRoute.activePackage)

        val betaMadhumangalRoute = router.resolveRoute(setOf("io.github.fossrevive.madhumangal.beta"))
        assertEquals(VoiceEngineContract.VoiceEngineTier.MADHUMANGAL_FALLBACK, betaMadhumangalRoute.activeTier)
        assertEquals("Madhumangal", betaMadhumangalRoute.displayLabel())
    }

    @Test
    fun `replays buffered 16 kHz PCM frames on EPIPE or DeadObjectException`() {
        val router = VoiceEngineRouter()
        val sample = byteArrayOf(1, 2, 3, 4)
        assertEquals(4, router.bufferPcmChunk(sample))
        assertNotNull(router.replayBufferOnReconnect(VoiceEngineContract.ERROR_EPIPE))
        assertNotNull(router.replayBufferOnReconnect(VoiceEngineContract.ERROR_DEAD_OBJECT))
        assertNull(router.replayBufferOnReconnect(VoiceEngineContract.ERROR_SESSION_PREEMPTED))
    }

    @Test
    fun `parses valid 3rd-party plugin metadata contract`() {
        val descriptor = PluginMetadataContract.parseAndValidate(
            packageName = "com.example.plugin",
            componentName = "com.example.plugin.ToolActivity",
            metaData = mapOf(
                PluginMetadataContract.META_CONTRACT_VERSION to 1,
                PluginMetadataContract.META_CAPABILITY to "screen_tool",
                PluginMetadataContract.META_DISPLAY_NAME to "Example QR",
                PluginMetadataContract.META_ENTRYPOINT_ACTION to "dev.madhu.action.SCAN_SCREEN_QR",
            ),
        )
        assertNotNull(descriptor)
        assertEquals(PluginMetadataContract.PluginCapability.SCREEN_TOOL, descriptor?.capability)
    }
}
