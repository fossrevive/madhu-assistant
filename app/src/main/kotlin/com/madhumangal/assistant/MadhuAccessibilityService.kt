/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresApi
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Opt-in AccessibilityService fallback (OFF by default until enabled by user in Android
 * Accessibility settings). Used ONLY when standard VoiceInteraction screen reading fails.
 */
class MadhuAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        if (activeInstance === this) {
            activeInstance = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    fun readActiveWindowText(): String? {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        return extractNodeTreeText(root)
    }

    fun captureScreenshotPngBytes(
        executor: Executor = SCREENSHOT_EXECUTOR,
        timeoutMs: Long = 2_000L,
    ): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val latch = CountDownLatch(1)
        var captured: ByteArray? = null
        takeScreenshotApi30(executor) { bytes ->
            captured = bytes
            latch.countDown()
        }
        runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }
        return captured
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun takeScreenshotApi30(
        executor: Executor,
        onComplete: (ByteArray?) -> Unit,
    ) {
        runCatching {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                executor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val buffer = screenshot.hardwareBuffer
                        val pngBytes = try {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                            if (hwBitmap != null) {
                                val soft = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap.recycle()
                                if (soft != null) {
                                    val baos = ByteArrayOutputStream()
                                    val ok = soft.compress(Bitmap.CompressFormat.PNG, 100, baos)
                                    soft.recycle()
                                    if (ok) baos.toByteArray() else null
                                } else {
                                    null
                                }
                            } else {
                                null
                            }
                        } finally {
                            buffer.close()
                        }
                        onComplete(pngBytes)
                    }

                    override fun onFailure(errorCode: Int) {
                        onComplete(null)
                    }
                },
            )
        }.onFailure {
            onComplete(null)
        }
    }

    companion object {
        private val SCREENSHOT_EXECUTOR: Executor = Executors.newSingleThreadExecutor()

        @Volatile
        var activeInstance: MadhuAccessibilityService? = null
            internal set

        fun isServiceActive(): Boolean = activeInstance != null

        fun isAccessibilityPermissionGranted(context: Context): Boolean {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            val expectedFlat = "${context.packageName}/${MadhuAccessibilityService::class.java.name}"
            val expectedShort = "${context.packageName}/.${MadhuAccessibilityService::class.java.simpleName}"
            if (am != null) {
                val enabledList = runCatching {
                    am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                }.getOrDefault(emptyList())
                val foundInManager = enabledList.any { info ->
                    val si = info.resolveInfo?.serviceInfo ?: return@any false
                    si.packageName == context.packageName && si.name == MadhuAccessibilityService::class.java.name
                }
                if (foundInManager) return true
            }
            val enabledSetting = runCatching {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                )
            }.getOrNull().orEmpty()
            return enabledSetting.split(':').any { entry ->
                entry.equals(expectedFlat, ignoreCase = true) || entry.equals(expectedShort, ignoreCase = true)
            }
        }

        internal fun extractNodeTreeText(root: AccessibilityNodeInfo?, maxNodes: Int = 500): String? {
            if (root == null) return null
            val lines = LinkedHashSet<String>()
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < maxNodes) {
                val node = queue.removeFirst()
                visited++
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    lines.add(text)
                } else if (desc.isNotEmpty()) {
                    lines.add(desc)
                }
                val childCount = node.childCount
                for (i in 0 until childCount) {
                    if (visited + queue.size >= maxNodes) break
                    node.getChild(i)?.let { queue.add(it) }
                }
            }
            return lines.joinToString("\n").takeIf { it.isNotBlank() }
        }
    }
}
