/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.madhumangal.assistant.ui.AssistantThemeMode
import com.madhumangal.assistant.ui.AssistantThemePrefs
import com.madhumangal.assistant.ui.HubTabScreen
import com.madhumangal.assistant.ui.MadhuAssistantTheme
import com.madhumangal.assistant.ui.SettingsFeedbackTabScreen
import com.madhumangal.assistant.ui.SlotsPluginsTabScreen
import com.madhumangal.assistant.ui.loadHubSnapshot

internal enum class HubTab(val title: String, val iconRes: Int) {
    HUB("Hub", R.drawable.ic_nav_hub),
    SLOTS_PLUGINS("Slots & Plugins", R.drawable.ic_nav_plugins),
    SETTINGS("Settings", R.drawable.ic_nav_settings),
}

internal class BackPressExitTracker(
    private val windowMs: Long = DEFAULT_EXIT_WINDOW_MS,
) {
    private var lastBackPressMs: Long = Long.MIN_VALUE

    fun onBackPressed(nowMs: Long): Boolean {
        val elapsed = nowMs - lastBackPressMs
        if (lastBackPressMs != Long.MIN_VALUE && elapsed in 0..windowMs) {
            lastBackPressMs = Long.MIN_VALUE
            return true
        }
        lastBackPressMs = nowMs
        return false
    }

    companion object {
        const val DEFAULT_EXIT_WINDOW_MS = 2_000L
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            var themeMode by rememberSaveable { mutableStateOf(AssistantThemePrefs.load(context)) }
            MadhuAssistantTheme(mode = themeMode) {
                AssistantCommandHub(
                    themeMode = themeMode,
                    onSelectTheme = { mode ->
                        AssistantThemePrefs.save(context, mode)
                        themeMode = mode
                    },
                    onExitApp = { finish() },
                )
            }
        }
    }
}

@Composable
private fun AssistantCommandHub(
    themeMode: AssistantThemeMode,
    onSelectTheme: (AssistantThemeMode) -> Unit,
    onExitApp: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val repository = remember { AssistantSlotRepository(SharedPrefsSlotStorage(context)) }
    val voiceRouter = remember { VoiceEngineRouter() }
    val exitTracker = remember { BackPressExitTracker() }

    var selectedTab by rememberSaveable { mutableStateOf(HubTab.HUB) }
    val tabBackStack = remember { mutableStateListOf<HubTab>() }
    var snapshot by remember {
        mutableStateOf(loadHubSnapshot(context, repository, voiceRouter))
    }

    val navigateToTab = remember {
        { target: HubTab ->
            if (target != selectedTab) {
                if (target == HubTab.HUB) {
                    tabBackStack.clear()
                } else {
                    if (tabBackStack.lastOrNull() != selectedTab) {
                        tabBackStack.add(selectedTab)
                    }
                }
                selectedTab = target
            }
        }
    }

    BackHandler {
        when {
            tabBackStack.isNotEmpty() -> {
                selectedTab = tabBackStack.removeAt(tabBackStack.lastIndex)
            }
            selectedTab != HubTab.HUB -> {
                selectedTab = HubTab.HUB
            }
            exitTracker.onBackPressed(SystemClock.elapsedRealtime()) -> {
                onExitApp()
            }
            else -> {
                Toast.makeText(context, "Press back again to exit", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val refreshSnapshot = remember(context, repository, voiceRouter) {
        { snapshot = loadHubSnapshot(context, repository, voiceRouter) }
    }

    // Refresh Default Assistant, Accessibility, Shizuku 4-state, Plugins & Voice Route
    // whenever returning from Android Settings or switching back to the app.
    DisposableEffect(lifecycleOwner, refreshSnapshot) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshSnapshot()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                HubTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { navigateToTab(tab) },
                        icon = { Icon(painterResource(tab.iconRes), contentDescription = tab.title) },
                        label = { Text(tab.title) },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            when (selectedTab) {
                HubTab.HUB -> HubTabScreen(
                    snapshot = snapshot,
                    onToggleAttachForSlot = { slot ->
                        repository.upsertSlot(slot.copy(attachScreenDefault = !slot.attachScreenDefault))
                        refreshSnapshot()
                    },
                    onOpenSlotsTab = { navigateToTab(HubTab.SLOTS_PLUGINS) },
                )
                HubTab.SLOTS_PLUGINS -> SlotsPluginsTabScreen(
                    snapshot = snapshot,
                    repository = repository,
                    onRefresh = refreshSnapshot,
                )
                HubTab.SETTINGS -> SettingsFeedbackTabScreen(
                    snapshot = snapshot,
                    repository = repository,
                    themeMode = themeMode,
                    onSelectTheme = onSelectTheme,
                    onRefresh = refreshSnapshot,
                )
            }
        }
    }
}
