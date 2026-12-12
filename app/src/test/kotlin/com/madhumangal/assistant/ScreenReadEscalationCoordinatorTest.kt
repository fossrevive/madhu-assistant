/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenReadEscalationCoordinatorTest {

    private class FakeScreenReadBackend(
        var voicePayload: ScreenReadPayload? = null,
        var accessibilityGranted: Boolean = false,
        var accessibilityActive: Boolean = false,
        var accessibilityPayload: ScreenReadPayload? = null,
        var shizukuInstalledAndPermitted: Boolean = false,
        var shizukuPayload: ScreenReadPayload? = null,
    ) : ScreenReadBackend {
        val callOrder = mutableListOf<String>()
        val emittedToasts = mutableListOf<String>()

        override fun readViaVoiceInteraction(): ScreenReadPayload? {
            callOrder.add("voice")
            return voicePayload
        }

        override fun isAccessibilityGranted(): Boolean = accessibilityGranted

        override fun isAccessibilityServiceActive(): Boolean = accessibilityActive

        override fun readViaAccessibility(): ScreenReadPayload? {
            callOrder.add("accessibility")
            return accessibilityPayload
        }

        override fun isShizukuInstalledAndPermitted(): Boolean {
            callOrder.add("shizuku_check")
            return shizukuInstalledAndPermitted
        }

        override fun captureViaShizuku(): ScreenReadPayload? {
            callOrder.add("shizuku_screencap")
            return shizukuPayload
        }

        override fun showAccessibilityPermissionToast(message: String) {
            callOrder.add("toast")
            emittedToasts.add(message)
        }
    }

    @Test
    fun `tries without Accessibility first even when Accessibility is granted and active`() {
        val voice = ScreenReadPayload(
            source = ScreenReadSource.VOICE_INTERACTION,
            screenText = "Visible app text",
        )
        val a11y = ScreenReadPayload(
            source = ScreenReadSource.ACCESSIBILITY_SERVICE,
            screenText = "Should not be read",
        )
        val backend = FakeScreenReadBackend(
            voicePayload = voice,
            accessibilityGranted = true,
            accessibilityActive = true,
            accessibilityPayload = a11y,
            shizukuInstalledAndPermitted = true,
        )

        val result = ScreenReadEscalationCoordinator(backend).escalate()
        assertTrue(result is ScreenReadEscalationResult.Success)
        assertEquals(voice, (result as ScreenReadEscalationResult.Success).payload)
        assertEquals(listOf("voice"), backend.callOrder)
        assertTrue(backend.emittedToasts.isEmpty())
    }

    @Test
    fun `uses MadhuAccessibilityService immediately when VoiceInteraction fails and Accessibility is granted`() {
        val a11y = ScreenReadPayload(
            source = ScreenReadSource.ACCESSIBILITY_SERVICE,
            screenshotPngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47),
            screenText = "App Info",
        )
        val backend = FakeScreenReadBackend(
            voicePayload = null,
            accessibilityGranted = true,
            accessibilityActive = true,
            accessibilityPayload = a11y,
            shizukuInstalledAndPermitted = true,
        )

        val result = ScreenReadEscalationCoordinator(backend).escalate()
        assertTrue(result is ScreenReadEscalationResult.Success)
        assertEquals(ScreenReadSource.ACCESSIBILITY_SERVICE, (result as ScreenReadEscalationResult.Success).payload.source)
        assertEquals(listOf("voice", "accessibility"), backend.callOrder)
        assertTrue(backend.emittedToasts.isEmpty())
    }

    @Test
    fun `falls back to Shizuku screencap when VoiceInteraction fails and Accessibility is not granted`() {
        val shizuku = ScreenReadPayload(
            source = ScreenReadSource.SHIZUKU_SCREENCAP,
            screenshotPngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47),
        )
        val backend = FakeScreenReadBackend(
            voicePayload = null,
            accessibilityGranted = false,
            accessibilityActive = false,
            shizukuInstalledAndPermitted = true,
            shizukuPayload = shizuku,
        )

        val result = ScreenReadEscalationCoordinator(backend).escalate()
        assertTrue(result is ScreenReadEscalationResult.Success)
        assertEquals(ScreenReadSource.SHIZUKU_SCREENCAP, (result as ScreenReadEscalationResult.Success).payload.source)
        assertEquals(listOf("voice", "shizuku_check", "shizuku_screencap"), backend.callOrder)
        assertTrue(backend.emittedToasts.isEmpty())
    }

    @Test
    fun `emits Accessibility permission toast and offers Settings action when all reads fail and ungranted`() {
        val backend = FakeScreenReadBackend(
            voicePayload = null,
            accessibilityGranted = false,
            accessibilityActive = false,
            shizukuInstalledAndPermitted = false,
        )

        val result = ScreenReadEscalationCoordinator(backend).escalate()
        assertTrue(result is ScreenReadEscalationResult.NeedsAccessibilityPermission)
        val needs = result as ScreenReadEscalationResult.NeedsAccessibilityPermission
        assertTrue(needs.showAccessibilitySettingsAction)
        assertEquals(ScreenReadEscalationCoordinator.ACCESSIBILITY_PERMISSION_TOAST, needs.toastMessage)
        assertEquals(listOf(ScreenReadEscalationCoordinator.ACCESSIBILITY_PERMISSION_TOAST), backend.emittedToasts)
        assertEquals(listOf("voice", "shizuku_check", "toast"), backend.callOrder)
    }

    @Test
    fun `does not emit Accessibility permission toast when Accessibility is already granted`() {
        val backend = FakeScreenReadBackend(
            voicePayload = null,
            accessibilityGranted = true,
            accessibilityActive = true,
            accessibilityPayload = null,
            shizukuInstalledAndPermitted = false,
        )

        val result = ScreenReadEscalationCoordinator(backend).escalate()
        assertTrue(result is ScreenReadEscalationResult.Failed)
        assertTrue(backend.emittedToasts.isEmpty())
    }
}
