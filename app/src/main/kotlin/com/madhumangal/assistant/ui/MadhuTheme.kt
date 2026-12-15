/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

enum class AssistantThemeMode(val label: String) {
    AUTO("Auto"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED"),
    MATERIAL_YOU("Material You"),
    ;

    companion object {
        fun fromKey(raw: String?): AssistantThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MATERIAL_YOU
    }
}

object AssistantThemePrefs {
    private const val PREFS = "madhu_assistant_theme_prefs"
    private const val KEY_MODE = "theme_mode"

    fun load(context: Context): AssistantThemeMode {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MODE, AssistantThemeMode.MATERIAL_YOU.name)
        return AssistantThemeMode.fromKey(raw)
    }

    fun save(context: Context, mode: AssistantThemeMode) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODE, mode.name).apply()
    }
}

private val FallbackDarkColors = darkColorScheme(
    primary = Color(0xFF818CF8),
    onPrimary = Color(0xFF0B1026),
    primaryContainer = Color(0xFF312E81),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF062033),
    secondaryContainer = Color(0xFF0C4A6E),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF032219),
    background = Color(0xFF090D16),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    error = Color(0xFFF87171),
)

private val AmoledDarkColors = FallbackDarkColors.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceVariant = Color(0xFF0C0C10),
    surfaceContainerLow = Color(0xFF060609),
    surfaceContainer = Color(0xFF0D0D12),
    surfaceContainerHigh = Color(0xFF15151C),
    outline = Color(0xFF262630),
    outlineVariant = Color(0xFF17171E),
)

private val FallbackLightColors = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Color(0xFF0284C7),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFF059669),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626),
)

object HubStatusColors {
    val activeBgDark = Color(0xFF064E3B)
    val activeFgDark = Color(0xFF6EE7B7)
    val activeBgLight = Color(0xFFD1FAE5)
    val activeFgLight = Color(0xFF065F46)

    val warnBgDark = Color(0xFF78350F)
    val warnFgDark = Color(0xFFFCD34D)
    val warnBgLight = Color(0xFFFEF3C7)
    val warnFgLight = Color(0xFF92400E)
}

@Composable
fun MadhuAssistantTheme(
    mode: AssistantThemeMode = AssistantThemeMode.MATERIAL_YOU,
    systemDark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val effectiveDark = when (mode) {
        AssistantThemeMode.LIGHT -> false
        AssistantThemeMode.DARK, AssistantThemeMode.AMOLED -> true
        AssistantThemeMode.AUTO, AssistantThemeMode.MATERIAL_YOU -> systemDark
    }
    val colorScheme = when {
        mode == AssistantThemeMode.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (effectiveDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        mode == AssistantThemeMode.AMOLED -> AmoledDarkColors
        effectiveDark -> FallbackDarkColors
        else -> FallbackLightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
