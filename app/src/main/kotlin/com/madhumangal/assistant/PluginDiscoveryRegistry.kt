/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import dev.madhu.contract.PluginMetadataContract

/**
 * Discovers installed Madhu plugins (madhu-qr, madhu-stt, madhumangal, and 3rd-party
 * plugins) via zero-PR manifest intent-filter + meta-data inspection.
 */
object PluginDiscoveryRegistry {

    fun discoverAll(context: Context): List<PluginMetadataContract.PluginDescriptor> {
        val pm = context.packageManager
        val intent = Intent(PluginMetadataContract.ACTION_DISCOVER_PLUGIN)
        val flags = PackageManager.GET_META_DATA

        val found = mutableListOf<PluginMetadataContract.PluginDescriptor>()
        val activities = pm.queryIntentActivities(intent, flags)
        for (info in activities) {
            val ai = info.activityInfo ?: continue
            parseBundle(ai.packageName, ai.name, ai.metaData)?.let(found::add)
        }
        val services = pm.queryIntentServices(intent, flags)
        for (info in services) {
            val si = info.serviceInfo ?: continue
            parseBundle(si.packageName, si.name, si.metaData)?.let(found::add)
        }
        return found.distinctBy { "${it.packageName}/${it.componentName}" }
    }

    internal fun parseBundle(
        packageName: String,
        componentName: String,
        metaData: Bundle?,
    ): PluginMetadataContract.PluginDescriptor? {
        if (metaData == null) return null
        val map = mutableMapOf<String, Any?>()
        for (key in metaData.keySet()) {
            @Suppress("DEPRECATION")
            map[key] = metaData.get(key)
        }
        return PluginMetadataContract.parseAndValidate(packageName, componentName, map)
    }
}
