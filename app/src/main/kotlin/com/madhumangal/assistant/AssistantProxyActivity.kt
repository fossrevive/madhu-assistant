/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import androidx.core.content.IntentCompat

/**
 * Translucent, zero-taskAffinity, excludeFromRecents proxy activity so triggering
 * another assistant or screen-capture handoff never brings MainActivity to the foreground.
 */
class AssistantProxyActivity : Activity() {

    private var launchedExternal = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val forwarded = IntentCompat.getParcelableExtra(intent, EXTRA_TARGET_INTENT, Intent::class.java)
        if (forwarded != null) {
            launchedExternal = true
            runCatching {
                startActivity(forwarded.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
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

        val labels = slots.map { "${it.displayName} (${it.tier.name.substringBefore('_')})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Madhu Assistant Hub")
            .setItems(labels) { _, which ->
                val slot = slots[which]
                if (slot.tier == AssistantTier.TIER3_SHIZUKU_BRIDGE) {
                    ShizukuAssistantBridge.forContext(this).launchTier3Slot(slot)
                } else {
                    val launchIntent = ExternalAssistantRegistry.buildLaunchIntent(
                        context = this,
                        slot = slot,
                        attachScreen = false,
                    )
                    if (launchIntent != null) {
                        launchedExternal = true
                        runCatching { startActivity(launchIntent) }
                    }
                }
                finish()
            }
            .setOnCancelListener { finish() }
            .show()
    }

    override fun onDestroy() {
        if (launchedExternal) {
            onExternalClosedCallback?.invoke()
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TARGET_INTENT = "com.madhumangal.assistant.extra.TARGET_INTENT"

        @Volatile
        internal var onExternalClosedCallback: (() -> Unit)? = null
    }
}
