/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SessionHandoffAndProxyTest {

    @Test
    fun `screenshot handoff URI survives hideSelf and onHide during HiddenForExternalApp`() {
        val context = RuntimeEnvironment.getApplication()
        val handoff = SessionHandoffController()
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val gen = handoff.beginNewScreenshot(bitmap)
        val pngBytes = QrPipeProvider.encodeBitmapToPngBytes(bitmap)!!
        val pipeUri = QrPipeProvider.stagePngBytesAsPipeUri(context.packageName, pngBytes)
        handoff.applyBackgroundEncodedScreenshot(gen, pngBytes, pipeUri)
        handoff.updateAssistText("Screen Assist Text")

        val slot = AssistantSlot(
            id = "tier1:io.github.fossrevive.qr:MADHU_PLUGIN",
            displayName = "Madhu QR",
            packageName = "io.github.fossrevive.qr",
            tier = AssistantTier.TIER1_NATIVE_ASSIST,
            launchAction = SlotLaunchAction.MADHU_PLUGIN,
            intentAction = "dev.madhu.action.SCAN_SCREEN_QR",
            supportsImageShare = true,
            attachScreenDefault = true,
        )

        val events = mutableListOf<String>()
        var launchedUri: Uri? = null
        var launchedText: String? = null

        lateinit var coordinator: ExternalLaunchCoordinator
        coordinator = ExternalLaunchCoordinator(
            prepareBeforeHide = { target ->
                events.add("prepareBeforeHide")
                handoff.prepareHandoffForSlot(context, target, attachScreenEnabled = true)
            },
            hideSelf = {
                events.add("hideSelf")
                // Simulate Android firing VoiceInteractionSession.onHide() synchronously on hide().
                coordinator.onSystemHide()
                handoff.handleSystemHide(coordinator.state)
            },
            launchTier1Or2 = { target ->
                events.add("launchTarget")
                val staged = handoff.consumeStagedHandoff(target.id)
                launchedUri = staged?.screenImageUri
                launchedText = staged?.processText
                true
            },
            ownPackageName = context.packageName,
        )

        val result = coordinator.launch(slot)
        assertTrue(result is ExternalLaunchResult.Launched)
        assertEquals(listOf("prepareBeforeHide", "hideSelf", "launchTarget"), events)
        assertNotNull("Expected screenshot pipe URI to survive hideSelf()->onHide()", launchedUri)
        assertTrue(launchedUri.toString().startsWith("content://${context.packageName}.madhu.qr.pipe/frame/"))
        assertEquals("Screen Assist Text", launchedText)
        assertTrue(handoff.hasVisualCapture())

        // Regular system hide (not HiddenForExternalApp) MUST clear state cleanly.
        coordinator.onExternalClosed()
        assertTrue(handoff.handleSystemHide(coordinator.state))
        assertFalse(handoff.hasVisualCapture())
        assertNull(handoff.bestAvailableText())
    }

    @Test
    fun `AssistantProxyActivity does not fire onExternalClosedCallback prematurely on launch, only on cancel`() {
        var closedCallbackCount = 0
        AssistantProxyActivity.onExternalClosedCallback = { closedCallbackCount++ }

        try {
            val forwardIntent = Intent(Intent.ACTION_ASSIST).setPackage("com.example.assistant")
            val launchProxyIntent = Intent(
                RuntimeEnvironment.getApplication(),
                AssistantProxyActivity::class.java,
            ).putExtra(AssistantProxyActivity.EXTRA_TARGET_INTENT, forwardIntent)

            val launchController = Robolectric.buildActivity(AssistantProxyActivity::class.java, launchProxyIntent)
                .create()
                .destroy()
            assertTrue(launchController.get().launchedExternal)
            assertEquals(0, closedCallbackCount)

            val cancelController = Robolectric.buildActivity(AssistantProxyActivity::class.java)
                .create()
                .destroy()
            assertFalse(cancelController.get().launchedExternal)
            assertEquals(1, closedCallbackCount)
        } finally {
            AssistantProxyActivity.onExternalClosedCallback = null
        }
    }
}
