/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.service.voice.VoiceInteractionService

/**
 * Checks whether Madhu Assistant is currently selected as the Android system
 * Default Digital Assistant and provides safe Settings intents.
 */
object DefaultAssistantStatusResolver {

    fun isDefaultDigitalAssistant(context: Context): Boolean {
        val serviceComponent = ComponentName(context, MadhuVoiceInteractionService::class.java)
        val activeViaApi = runCatching {
            VoiceInteractionService.isActiveService(context, serviceComponent)
        }.getOrDefault(false)
        if (activeViaApi) return true

        val resolver = context.contentResolver
        val configuredAssistant = runCatching {
            Settings.Secure.getString(resolver, "assistant")
        }.getOrNull().orEmpty()
        val configuredVis = runCatching {
            Settings.Secure.getString(resolver, "voice_interaction_service")
        }.getOrNull().orEmpty()

        return matchesOwnPackage(configuredAssistant, context.packageName) ||
            matchesOwnPackage(configuredVis, context.packageName)
    }

    internal fun matchesOwnPackage(componentSetting: String, ownPackageName: String): Boolean {
        val clean = componentSetting.trim()
        if (clean.isEmpty()) return false
        val parsed = ComponentName.unflattenFromString(clean)
        if (parsed != null) {
            return parsed.packageName == ownPackageName
        }
        return clean == ownPackageName || clean.startsWith("$ownPackageName/")
    }

    fun buildDefaultAssistantSettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        val voiceInput = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (pm.resolveActivity(voiceInput, PackageManager.MATCH_DEFAULT_ONLY) != null) {
            return voiceInput
        }
        return Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
