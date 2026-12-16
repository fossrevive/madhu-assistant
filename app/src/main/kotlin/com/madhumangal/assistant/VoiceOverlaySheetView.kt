/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

internal class VoiceOverlaySheetView(
    private val context: Context,
    private val onClose: () -> Unit,
    private val onVoiceToggle: () -> Unit,
    private val onCopyText: () -> Unit,
    private val onScanQr: () -> Unit,
    private val onOpenHub: () -> Unit,
    private val onAttachScreenChanged: (Boolean) -> Unit,
    private val onEnableAccessibility: () -> Unit,
    private val onShizukuScreencap: () -> Unit,
    private val onSlotClicked: (AssistantSlot) -> Unit,
) {
    private val palette = OverlayPalette.forContext(context)

    val rootContainer: FrameLayout
    val sheetSurface: LinearLayout
    val engineBadgeView: TextView
    val statusPillView: TextView
    val transcriptView: TextView
    val voiceBtn: TextView
    val copyTextBtn: TextView
    val scanQrBtn: TextView
    val attachScreenSwitch: Switch
    val accessibilityBtn: TextView
    val shizukuBtn: TextView
    val slotsContainer: LinearLayout

    init {
        rootContainer = FrameLayout(context).apply {
            setBackgroundColor(0x66000000)
            isClickable = true
            setOnClickListener { onClose() }
        }

        sheetSurface = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = OverlayUiKit.topRoundedBackground(palette.sheetBg, palette.border, dp(28))
            setPadding(dp(18), dp(10), dp(18), dp(18))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            )
        }

        sheetSurface.addView(
            View(context).apply {
                background = OverlayUiKit.roundedRect(palette.handleColor, 0, dp(3))
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(10)
                }
            }
        )

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        val titleStack = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleStack.addView(
            TextView(context).apply {
                text = "Madhu Assistant Manager"
                setTextColor(palette.textPrimary)
                textSize = 17f
                setTypeface(typeface, Typeface.BOLD)
            }
        )
        engineBadgeView = TextView(context).apply {
            text = "System STT"
            setTextColor(palette.accent)
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            background = OverlayUiKit.roundedRect(palette.pillBg, palette.border, dp(10))
            setPadding(dp(8), dp(3), dp(8), dp(3))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(8) }
        }
        titleStack.addView(engineBadgeView)
        headerRow.addView(titleStack)
        headerRow.addView(
            OverlayUiKit.pillAction(
                context = context,
                label = "Close",
                bg = palette.cardBg,
                fg = palette.textSecondary,
                border = palette.border,
                ripple = palette.ripple,
                minHeightPx = dp(48),
                onClick = onClose,
            )
        )
        sheetSurface.addView(headerRow)

        statusPillView = TextView(context).apply {
            text = "Same-screen hub ready"
            setTextColor(palette.textSecondary)
            textSize = 13f
            background = OverlayUiKit.roundedRect(palette.cardBg, palette.border, dp(14))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        sheetSurface.addView(statusPillView)

        transcriptView = TextView(context).apply {
            visibility = View.GONE
            setTextColor(palette.textPrimary)
            textSize = 13f
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            background = OverlayUiKit.roundedRect(palette.pillBg, palette.accent, dp(12))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
        }
        sheetSurface.addView(transcriptView)

        val actionsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
        }
        val actionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        voiceBtn = OverlayUiKit.pillAction(
            context = context,
            label = "Voice Listen",
            bg = palette.accent,
            fg = palette.accentContent,
            border = palette.accent,
            ripple = palette.ripple,
            minHeightPx = dp(48),
            bold = true,
            onClick = onVoiceToggle,
        )
        copyTextBtn = OverlayUiKit.pillAction(
            context = context,
            label = "Copy Text",
            bg = palette.cardBg,
            fg = palette.textPrimary,
            border = palette.border,
            ripple = palette.ripple,
            minHeightPx = dp(48),
            onClick = onCopyText,
        ).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = dp(8) }
        scanQrBtn = OverlayUiKit.pillAction(
            context = context,
            label = "Screen QR",
            bg = palette.cardBg,
            fg = palette.secondaryAccent,
            border = palette.border,
            ripple = palette.ripple,
            minHeightPx = dp(48),
            bold = true,
            onClick = onScanQr,
        ).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = dp(8) }
        actionsRow.addView(voiceBtn)
        actionsRow.addView(copyTextBtn)
        actionsRow.addView(scanQrBtn)
        actionsScroll.addView(actionsRow)
        sheetSurface.addView(actionsScroll)

        accessibilityBtn = OverlayUiKit.pillAction(
            context = context,
            label = "Enable Opt-In Screen Reader (Protected Screens)",
            bg = palette.pillBg,
            fg = palette.accent,
            border = palette.accent,
            ripple = palette.ripple,
            minHeightPx = dp(48),
            onClick = onEnableAccessibility,
        ).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        shizukuBtn = OverlayUiKit.pillAction(
            context = context,
            label = "Capture Screen (Shizuku Fallback)",
            bg = palette.cardBg,
            fg = palette.secondaryAccent,
            border = palette.border,
            ripple = palette.ripple,
            minHeightPx = dp(48),
            onClick = onShizukuScreencap,
        ).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        sheetSurface.addView(accessibilityBtn)
        sheetSurface.addView(shizukuBtn)

        sheetSurface.addView(
            TextView(context).apply {
                text = "Pinned Assistants & Tools"
                setTextColor(palette.textSecondary)
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(12); bottomMargin = dp(6) }
            }
        )

        val slotsScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        slotsContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        slotsScroll.addView(slotsContainer)
        sheetSurface.addView(slotsScroll)

        val footerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
        }
        attachScreenSwitch = Switch(context).apply {
            text = "Attach Screen"
            setTextColor(palette.textPrimary)
            textSize = 13f
            minHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnCheckedChangeListener { _, checked -> onAttachScreenChanged(checked) }
        }
        footerRow.addView(attachScreenSwitch)
        footerRow.addView(
            OverlayUiKit.pillAction(
                context = context,
                label = "Open Hub",
                bg = palette.cardBg,
                fg = palette.textPrimary,
                border = palette.border,
                ripple = palette.ripple,
                minHeightPx = dp(48),
                onClick = onOpenHub,
            )
        )
        sheetSurface.addView(footerRow)
        rootContainer.addView(sheetSurface)
    }

    fun setVoiceListeningState(isListening: Boolean, label: String? = null) {
        if (isListening) {
            voiceBtn.text = label ?: "Stop Listening"
            voiceBtn.setTextColor(palette.dangerText)
            voiceBtn.background = OverlayUiKit.pillDrawable(
                bg = palette.dangerBg,
                border = palette.dangerText,
                ripple = palette.ripple,
                radiusPx = dp(24),
            )
        } else {
            voiceBtn.text = label ?: "Voice Listen"
            voiceBtn.setTextColor(palette.accentContent)
            voiceBtn.background = OverlayUiKit.pillDrawable(
                bg = palette.accent,
                border = palette.accent,
                ripple = palette.ripple,
                radiusPx = dp(24),
            )
        }
    }

    fun showTranscript(text: String?) {
        if (text.isNullOrBlank()) {
            transcriptView.visibility = View.GONE
            transcriptView.text = ""
        } else {
            transcriptView.visibility = View.VISIBLE
            transcriptView.text = text
        }
    }

    fun renderSlots(slots: List<AssistantSlot>) {
        slotsContainer.removeAllViews()
        if (slots.isEmpty()) {
            slotsContainer.addView(
                TextView(context).apply {
                    text = "No assistants discovered yet. Open Hub to pin Tier 2 or Shizuku slots."
                    setTextColor(palette.textSecondary)
                    textSize = 12f
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                }
            )
            return
        }
        slots.forEachIndexed { idx, slot ->
            val card = OverlayUiKit.slotRowCard(
                context = context,
                slot = slot,
                palette = palette,
                iconDrawable = OverlayUiKit.loadAppIcon(context, slot.packageName),
                onClick = { onSlotClicked(slot) },
            ).apply {
                if (idx > 0) (layoutParams as LinearLayout.LayoutParams).topMargin = dp(8)
            }
            slotsContainer.addView(card)
        }
    }

    private fun dp(value: Int): Int = OverlayUiKit.dp(context, value)
}
