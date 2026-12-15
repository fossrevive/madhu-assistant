/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Intent
import android.net.Uri
import com.madhumangal.assistant.ui.AssistantThemeMode
import com.madhumangal.assistant.ui.AssistantThemePrefs
import dev.madhu.contract.EcosystemPackages
import dev.madhu.contract.PluginMetadataContract
import dev.madhu.contract.ScreenQrContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AssistantThemeAndInterconnectTest {

    @Test
    fun `theme prefs support all 5 theme modes and update overlay palette`() {
        val ctx = RuntimeEnvironment.getApplication()
        assertEquals(AssistantThemeMode.MATERIAL_YOU, AssistantThemePrefs.load(ctx))
        for (mode in AssistantThemeMode.entries) {
            AssistantThemePrefs.save(ctx, mode)
            assertEquals(mode, AssistantThemePrefs.load(ctx))
        }
        AssistantThemePrefs.save(ctx, AssistantThemeMode.AMOLED)
        assertEquals(0xFF000000.toInt(), OverlayPalette.forContext(ctx).sheetBg)
    }

    @Test
    fun `buildQrScanIntent targets explicit package and preserves clipData read grant`() {
        val pipeUri = Uri.parse("content://io.github.fossrevive.assistant.madhu.qr.pipe/frame/1")
        val intent = ScreenShareHandoff.buildQrScanIntent(pipeUri, targetPackage = EcosystemPackages.MADHU_QR)
        assertEquals(EcosystemPackages.MADHU_QR, intent.`package`)
        assertEquals(ScreenQrContract.ACTION_SCAN_SCREEN_QR, intent.action)
        assertTrue((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertEquals(pipeUri, intent.clipData?.getItemAt(0)?.uri)
    }

    @Test
    fun `toggles descriptor is not misclassified as image-share screen tool`() {
        val togglesSlot = ExternalAssistantRegistry.buildTier2Slot(
            displayName = "Madhu Toggles",
            packageName = EcosystemPackages.MADHU_TOGGLES,
        )
        assertEquals(EcosystemPackages.MADHU_TOGGLES, togglesSlot.packageName)
        assertNull(EcosystemDirectory.resolvePreferredQrPackage(RuntimeEnvironment.getApplication()))
        assertEquals(
            "dev.madhu.action.TOGGLES_CONSOLE",
            EcosystemDirectory.CORE_COMPANIONS.first { it.id == "madhu_toggles" }.primaryAction,
        )
        assertEquals(
            PluginMetadataContract.PluginCapability.SCREEN_TOOL.key,
            "screen_tool",
        )
    }
}
