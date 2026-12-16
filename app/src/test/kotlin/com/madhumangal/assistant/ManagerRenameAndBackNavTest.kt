/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.ComponentName
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManagerRenameAndBackNavTest {

    @Test
    fun `user-facing app name is Madhu Assistant Manager and launcher label is Assist Manager while package id is preserved`() {
        val ctx = RuntimeEnvironment.getApplication()
        assertTrue(ctx.packageName.startsWith("io.github.fossrevive.assistant"))
        assertEquals("Madhu Assistant Manager", ctx.getString(R.string.app_name))
        assertEquals("Assist Manager", ctx.getString(R.string.launcher_label))

        val pm = ctx.packageManager
        val appLabel = ctx.applicationInfo.loadLabel(pm).toString()
        assertEquals("Madhu Assistant Manager", appLabel)

        val mainActivityInfo = pm.getActivityInfo(
            ComponentName(ctx.packageName, MainActivity::class.java.name),
            PackageManager.GET_META_DATA,
        )
        assertEquals("Assist Manager", mainActivityInfo.loadLabel(pm).toString())
    }

    @Test
    fun `opt-in screen reader strings clearly state off by default and on-demand access`() {
        val ctx = RuntimeEnvironment.getApplication()
        val label = ctx.getString(R.string.accessibility_service_label)
        val desc = ctx.getString(R.string.accessibility_service_description)
        assertTrue(label.contains("Opt-In", ignoreCase = true))
        assertTrue(desc.contains("OFF by default", ignoreCase = true))
        assertTrue(desc.contains("active-window text", ignoreCase = true))
        assertTrue(desc.contains("zero background", ignoreCase = true))
    }

    @Test
    fun `BackPressExitTracker requires double back within 2s`() {
        val tracker = BackPressExitTracker(windowMs = 2_000L)
        assertFalse(tracker.onBackPressed(1_000L))
        assertFalse(tracker.onBackPressed(3_500L))
        assertTrue(tracker.onBackPressed(4_800L))
    }

    @Test(timeout = 30_000)
    fun `MainActivity root back shows toast then exits on second press`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        Shadows.shadowOf(activity.mainLooper).idle()

        activity.onBackPressedDispatcher.onBackPressed()
        Shadows.shadowOf(activity.mainLooper).idle()
        assertFalse(activity.isFinishing)
        assertEquals("Press back again to exit", ShadowToast.getTextOfLatestToast())

        activity.onBackPressedDispatcher.onBackPressed()
        Shadows.shadowOf(activity.mainLooper).idle()
        assertTrue(activity.isFinishing)
    }
}
