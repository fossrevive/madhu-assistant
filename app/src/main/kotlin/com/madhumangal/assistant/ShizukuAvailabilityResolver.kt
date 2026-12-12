/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import rikka.shizuku.Shizuku

enum class ShizukuAvailabilityState {
    INSTALLED_ALIVE_GRANTED,
    INSTALLED_ALIVE_UNGRANTED,
    INSTALLED_STOPPED,
    NOT_INSTALLED,
}

sealed interface ShizukuResolutionOutcome<out T> {
    data class Executed<T>(val value: T) : ShizukuResolutionOutcome<T>
    data object PermissionRequested : ShizukuResolutionOutcome<Nothing>
    data class Stopped(val toastMessage: String) : ShizukuResolutionOutcome<Nothing>
    data class NotInstalled(val toastMessage: String) : ShizukuResolutionOutcome<Nothing>
}

interface ShizukuEnvironment {
    fun isInstalled(): Boolean
    fun isBinderAlive(): Boolean
    fun isPermissionGranted(): Boolean
    fun requestPermission(requestCode: Int): Boolean
    fun showToast(message: String)
}

class AndroidShizukuEnvironment(context: Context) : ShizukuEnvironment {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun isInstalled(): Boolean =
        runCatching {
            val pm = appContext.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(SHIZUKU_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(SHIZUKU_PACKAGE, 0)
            }
            true
        }.getOrDefault(false)

    override fun isBinderAlive(): Boolean =
        runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    override fun isPermissionGranted(): Boolean =
        runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

    override fun requestPermission(requestCode: Int): Boolean =
        runCatching {
            Shizuku.requestPermission(requestCode)
            true
        }.getOrDefault(false)

    override fun showToast(message: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
        } else {
            mainHandler.post {
                Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    }
}

/**
 * 4-state Shizuku availability handler invoked ONLY when a Shizuku action is needed.
 * Hard invariant: Tier 1 and Tier 2 triggers NEVER invoke or prompt this resolver.
 */
class ShizukuAvailabilityResolver(
    private val environment: ShizukuEnvironment,
) {
    fun resolveState(): ShizukuAvailabilityState {
        if (environment.isBinderAlive()) {
            return if (environment.isPermissionGranted()) {
                ShizukuAvailabilityState.INSTALLED_ALIVE_GRANTED
            } else {
                ShizukuAvailabilityState.INSTALLED_ALIVE_UNGRANTED
            }
        }
        return if (environment.isInstalled()) {
            ShizukuAvailabilityState.INSTALLED_STOPPED
        } else {
            ShizukuAvailabilityState.NOT_INSTALLED
        }
    }

    fun <T> resolveAndExecute(
        requestCode: Int = DEFAULT_REQUEST_CODE,
        action: () -> T,
    ): ShizukuResolutionOutcome<T> =
        when (resolveState()) {
            ShizukuAvailabilityState.INSTALLED_ALIVE_GRANTED ->
                ShizukuResolutionOutcome.Executed(action())

            ShizukuAvailabilityState.INSTALLED_ALIVE_UNGRANTED -> {
                environment.requestPermission(requestCode)
                ShizukuResolutionOutcome.PermissionRequested
            }

            ShizukuAvailabilityState.INSTALLED_STOPPED -> {
                environment.showToast(TOAST_INSTALLED_STOPPED)
                ShizukuResolutionOutcome.Stopped(TOAST_INSTALLED_STOPPED)
            }

            ShizukuAvailabilityState.NOT_INSTALLED -> {
                environment.showToast(TOAST_NOT_INSTALLED)
                ShizukuResolutionOutcome.NotInstalled(TOAST_NOT_INSTALLED)
            }
        }

    companion object {
        const val DEFAULT_REQUEST_CODE = 502
        const val TOAST_INSTALLED_STOPPED =
            "Shizuku is installed but not running. Start Shizuku to use this feature."
        const val TOAST_NOT_INSTALLED =
            "This action requires Shizuku, which is not installed."
    }
}
