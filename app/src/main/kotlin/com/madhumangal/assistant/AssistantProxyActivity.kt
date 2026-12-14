/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.IntentCompat

/**
 * Translucent, zero-taskAffinity, excludeFromRecents proxy activity so triggering
 * another assistant or screen-capture handoff never brings MainActivity to the foreground.
 */
class AssistantProxyActivity : Activity() {

    internal var launchedExternal = false
        private set
    private var externalClosedNotified = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val forwarded = IntentCompat.getParcelableExtra(intent, EXTRA_TARGET_INTENT, Intent::class.java)
        if (forwarded != null) {
            val started = runCatching {
                startActivity(forwarded.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            launchedExternal = started
            finish()
            return
        }

        val repository = AssistantSlotRepository(SharedPrefsSlotStorage(this))
        val saved = repository.loadSlots()
        val slots = if (saved.isNotEmpty()) {
            saved
        } else {
            ExternalAssistantRegistry.discoverTier1Assistants(this)
        }

        if (slots.isEmpty()) {
            finish()
            return
        }

        setContentView(buildChooserSheet(slots))
    }

    private fun buildChooserSheet(slots: List<AssistantSlot>): View {
        val palette = OverlayPalette.forContext(this)
        val root = FrameLayout(this).apply {
            setBackgroundColor(0x66000000)
            isClickable = true
            setOnClickListener { finish() }
        }
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = OverlayUiKit.topRoundedBackground(palette.sheetBg, palette.border, dp(26))
            setPadding(dp(18), dp(10), dp(18), dp(18))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            )
        }
        sheet.addView(
            View(this).apply {
                background = OverlayUiKit.roundedRect(palette.handleColor, 0, dp(3))
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(10)
                }
            }
        )
        sheet.addView(
            TextView(this).apply {
                text = "Madhu Assistant Hub"
                setTextColor(palette.textPrimary)
                textSize = 18f
                setTypeface(typeface, Typeface.BOLD)
            }
        )
        sheet.addView(
            TextView(this).apply {
                text = "Choose an assistant or modular tool to launch"
                setTextColor(palette.textSecondary)
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(2); bottomMargin = dp(10) }
            }
        )

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        slots.forEachIndexed { idx, slot ->
            val card = OverlayUiKit.slotRowCard(
                context = this,
                slot = slot,
                palette = palette,
                iconDrawable = OverlayUiKit.loadAppIcon(this, slot.packageName),
                onClick = { launchChosenSlot(slot) },
            ).apply {
                if (idx > 0) (layoutParams as LinearLayout.LayoutParams).topMargin = dp(8)
            }
            listContainer.addView(card)
        }
        scroll.addView(listContainer)
        sheet.addView(scroll)

        sheet.addView(
            OverlayUiKit.pillAction(
                context = this,
                label = "Cancel",
                bg = palette.cardBg,
                fg = palette.textSecondary,
                border = palette.border,
                ripple = palette.ripple,
                minHeightPx = dp(48),
                onClick = { finish() },
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(12) }
            }
        )

        root.addView(sheet)
        return root
    }

    private fun launchChosenSlot(slot: AssistantSlot) {
        if (slot.tier == AssistantTier.TIER3_SHIZUKU_BRIDGE) {
            val outcome = ShizukuAssistantBridge.forContext(this).launchTier3Slot(slot)
            launchedExternal = outcome is ShizukuBridgeOutcome.Launched
        } else {
            val launchIntent = ExternalAssistantRegistry.buildLaunchIntent(
                context = this,
                slot = slot,
                attachScreen = false,
            )
            if (launchIntent != null) {
                launchedExternal = runCatching {
                    startActivity(launchIntent)
                    true
                }.getOrDefault(false)
            }
        }
        finish()
    }

    override fun onDestroy() {
        // Only treat dismissal as closing without an active external app handoff;
        // do NOT prematurely reset HiddenForExternalApp when finish() follows startActivity().
        if (!launchedExternal && !externalClosedNotified) {
            externalClosedNotified = true
            onExternalClosedCallback?.invoke()
        }
        super.onDestroy()
    }

    private fun dp(value: Int): Int = OverlayUiKit.dp(this, value)

    companion object {
        const val EXTRA_TARGET_INTENT = "com.madhumangal.assistant.extra.TARGET_INTENT"

        @Volatile
        internal var onExternalClosedCallback: (() -> Unit)? = null
    }
}
