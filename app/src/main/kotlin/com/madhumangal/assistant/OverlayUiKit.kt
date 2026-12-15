/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.madhumangal.assistant.ui.AssistantThemeMode
import com.madhumangal.assistant.ui.AssistantThemePrefs

internal data class OverlayPalette(
    val sheetBg: Int,
    val cardBg: Int,
    val border: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val accentContent: Int,
    val secondaryAccent: Int,
    val pillBg: Int,
    val dangerBg: Int,
    val dangerText: Int,
    val handleColor: Int,
    val ripple: Int,
) {
    companion object {
        fun forContext(context: Context): OverlayPalette {
            val sysNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val mode = AssistantThemePrefs.load(context)
            if (mode == AssistantThemeMode.AMOLED) {
                return OverlayPalette(
                    sheetBg = 0xFF000000.toInt(),
                    cardBg = 0xFF0D0D12.toInt(),
                    border = 0xFF262630.toInt(),
                    textPrimary = 0xFFF8FAFC.toInt(),
                    textSecondary = 0xFF94A3B8.toInt(),
                    accent = 0xFF818CF8.toInt(),
                    accentContent = 0xFF000000.toInt(),
                    secondaryAccent = 0xFF38BDF8.toInt(),
                    pillBg = 0xFF14141C.toInt(),
                    dangerBg = 0xFF450A0A.toInt(),
                    dangerText = 0xFFFECACA.toInt(),
                    handleColor = 0xFF3F3F46.toInt(),
                    ripple = 0x33FFFFFF,
                )
            }
            val isNight = when (mode) {
                AssistantThemeMode.LIGHT -> false
                AssistantThemeMode.DARK -> true
                AssistantThemeMode.AUTO, AssistantThemeMode.MATERIAL_YOU, AssistantThemeMode.AMOLED -> sysNight
            }
            return if (isNight) {
                OverlayPalette(
                    sheetBg = 0xFF0F172A.toInt(),
                    cardBg = 0xFF1E293B.toInt(),
                    border = 0xFF334155.toInt(),
                    textPrimary = 0xFFF8FAFC.toInt(),
                    textSecondary = 0xFF94A3B8.toInt(),
                    accent = 0xFF818CF8.toInt(),
                    accentContent = 0xFF0B1026.toInt(),
                    secondaryAccent = 0xFF38BDF8.toInt(),
                    pillBg = 0xFF172033.toInt(),
                    dangerBg = 0xFF7F1D1D.toInt(),
                    dangerText = 0xFFFECACA.toInt(),
                    handleColor = 0xFF475569.toInt(),
                    ripple = 0x33FFFFFF,
                )
            } else {
                OverlayPalette(
                    sheetBg = 0xFFF8FAFC.toInt(),
                    cardBg = 0xFFFFFFFF.toInt(),
                    border = 0xFFE2E8F0.toInt(),
                    textPrimary = 0xFF0F172A.toInt(),
                    textSecondary = 0xFF475569.toInt(),
                    accent = 0xFF4F46E5.toInt(),
                    accentContent = 0xFFFFFFFF.toInt(),
                    secondaryAccent = 0xFF0284C7.toInt(),
                    pillBg = 0xFFEEF2FF.toInt(),
                    dangerBg = 0xFFFEE2E2.toInt(),
                    dangerText = 0xFF991B1B.toInt(),
                    handleColor = 0xFFCBD5E1.toInt(),
                    ripple = 0x22000000,
                )
            }
        }
    }
}

internal object OverlayUiKit {
    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun roundedRect(bg: Int, border: Int, radiusPx: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx.toFloat()
            setColor(bg)
            if (border != 0) setStroke(2, border)
        }

    fun topRoundedBackground(bg: Int, border: Int, radiusPx: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            val r = radiusPx.toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setColor(bg)
            setStroke(2, border)
        }

    fun pillDrawable(bg: Int, border: Int, ripple: Int, radiusPx: Int): Drawable {
        val base = roundedRect(bg, border, radiusPx)
        return RippleDrawable(ColorStateList.valueOf(ripple), base, null)
    }

    fun pillAction(
        context: Context,
        label: String,
        bg: Int,
        fg: Int,
        border: Int,
        ripple: Int,
        minHeightPx: Int,
        bold: Boolean = false,
        onClick: () -> Unit,
    ): TextView = TextView(context).apply {
        text = label
        setTextColor(fg)
        textSize = 13f
        gravity = Gravity.CENTER
        minHeight = minHeightPx
        if (bold) setTypeface(typeface, Typeface.BOLD)
        background = pillDrawable(bg, border, ripple, dp(context, 24))
        setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
        isClickable = true
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        setOnClickListener { onClick() }
    }

    fun loadAppIcon(context: Context, packageName: String): Drawable? =
        runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()

    fun slotRowCard(
        context: Context,
        slot: AssistantSlot,
        palette: OverlayPalette,
        iconDrawable: Drawable?,
        onClick: () -> Unit,
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(context, 52)
        background = pillDrawable(palette.cardBg, palette.border, palette.ripple, dp(context, 16))
        setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
        isClickable = true
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )

        if (iconDrawable != null) {
            addView(
                ImageView(context).apply {
                    setImageDrawable(iconDrawable)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(context, 32), dp(context, 32)).apply {
                        marginEnd = dp(context, 10)
                    }
                }
            )
        } else {
            addView(
                TextView(context).apply {
                    text = slot.displayName.take(1).uppercase()
                    setTextColor(palette.accentContent)
                    textSize = 14f
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    background = roundedRect(palette.accent, 0, dp(context, 16))
                    layoutParams = LinearLayout.LayoutParams(dp(context, 32), dp(context, 32)).apply {
                        marginEnd = dp(context, 10)
                    }
                }
            )
        }

        val textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        textColumn.addView(
            TextView(context).apply {
                text = slot.displayName
                setTextColor(palette.textPrimary)
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        textColumn.addView(
            TextView(context).apply {
                text = "${slot.launchAction.humanLabel()} • ${slot.packageName}"
                setTextColor(palette.textSecondary)
                textSize = 11f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        addView(textColumn)

        addView(
            TextView(context).apply {
                text = slot.tier.shortBadge
                setTextColor(palette.accent)
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                background = roundedRect(palette.pillBg, palette.border, dp(context, 10))
                setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(context, 8) }
            }
        )

        setOnClickListener { onClick() }
    }
}
