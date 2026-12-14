/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.ServiceInfo
import dev.madhu.contract.EcosystemPackages
import dev.madhu.contract.VoiceEngineContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class PackageVisibilityAndStatusTest {

    @Test
    fun `discovers beta and dev FOSSRevive companion packages across registry, ecosystem, and voice router`() {
        val context = RuntimeEnvironment.getApplication()
        val shadowPm = Shadows.shadowOf(context.packageManager)

        val mangalBetaPkg = EcosystemPackages.MADHUMANGAL_BETA
        val qrDevPkg = "${EcosystemPackages.MADHU_QR}.dev"
        val sttBetaPkg = "${EcosystemPackages.MADHU_STT}.beta"

        shadowPm.installPackage(PackageInfo().apply { packageName = mangalBetaPkg })
        shadowPm.installPackage(PackageInfo().apply { packageName = qrDevPkg })
        shadowPm.installPackage(PackageInfo().apply { packageName = sttBetaPkg })

        val assistComponent = ComponentName(mangalBetaPkg, "$mangalBetaPkg.AssistActivity")
        val assistActivity = ActivityInfo().apply {
            packageName = mangalBetaPkg
            name = assistComponent.className
            exported = true
        }
        shadowPm.addOrUpdateActivity(assistActivity)
        shadowPm.addIntentFilterForActivity(
            assistComponent,
            IntentFilter(Intent.ACTION_ASSIST).apply { addCategory(Intent.CATEGORY_DEFAULT) },
        )

        val sttServiceComponent = ComponentName(sttBetaPkg, "$sttBetaPkg.MadhuVoiceService")
        shadowPm.addOrUpdateService(
            ServiceInfo().apply {
                packageName = sttBetaPkg
                name = sttServiceComponent.className
                exported = true
            },
        )
        shadowPm.addIntentFilterForService(
            sttServiceComponent,
            IntentFilter(VoiceEngineContract.ACTION_BIND_VOICE_SERVICE),
        )

        val tier1 = ExternalAssistantRegistry.discoverTier1Assistants(context, context.packageName)
        assertTrue(tier1.any { it.packageName == mangalBetaPkg && it.displayName == "Madhumangal Beta" })

        val companions = EcosystemDirectory.inspectCompanions(context, emptyList())
        val qrStatus = companions.first { it.spec.id == "madhu_qr" }
        val sttStatus = companions.first { it.spec.id == "madhu_stt" }
        val mangalStatus = companions.first { it.spec.id == "madhumangal" }
        assertTrue(qrStatus.isInstalled)
        assertEquals("Dev", qrStatus.variantLabel)
        assertTrue(sttStatus.isInstalled)
        assertEquals("Beta", sttStatus.variantLabel)
        assertTrue(mangalStatus.isInstalled)
        assertEquals("Beta", mangalStatus.variantLabel)

        val router = VoiceEngineRouter()
        val voicePackages = router.resolveInstalledVoicePackages(context)
        val route = router.resolveRoute(voicePackages)
        assertEquals(VoiceEngineContract.VoiceEngineTier.EXTERNAL_MADHU_STT, route.activeTier)
        assertEquals(sttBetaPkg, route.activePackage)
        assertFalse(route.isSilentSystemFallback)
    }

    @Test
    fun `DefaultAssistantStatusResolver matches package formats and BuildConfig uses fossrevive slug`() {
        assertTrue(
            DefaultAssistantStatusResolver.matchesOwnPackage(
                "io.github.fossrevive.assistant/com.madhumangal.assistant.MadhuVoiceInteractionService",
                "io.github.fossrevive.assistant",
            ),
        )
        assertTrue(
            DefaultAssistantStatusResolver.matchesOwnPackage(
                "io.github.fossrevive.assistant/.MadhuVoiceInteractionService",
                "io.github.fossrevive.assistant",
            ),
        )
        assertFalse(
            DefaultAssistantStatusResolver.matchesOwnPackage(
                "com.google.android.googlequicksearchbox/.VoiceInteractionService",
                "io.github.fossrevive.assistant",
            ),
        )
        assertEquals(
            "https://github.com/fossrevive/madhu-assistant/issues/new/choose",
            BuildConfig.FEEDBACK_GITHUB_URL,
        )
    }
}
