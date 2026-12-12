/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.madhu.contract.ScreenQrContract

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF07090E),
                    surface = Color(0xFF0F141C),
                    primary = Color(0xFFA78BFA),
                )
            ) {
                AssistantHubScreen()
            }
        }
    }
}

@Composable
private fun AssistantHubScreen() {
    val context = LocalContext.current
    val router = remember { VoiceEngineRouter() }
    var plugins by remember { mutableStateOf(PluginDiscoveryRegistry.discoverAll(context)) }
    var routeStatus by remember {
        mutableStateOf(router.resolveRoute(router.resolveInstalledVoicePackages(context)))
    }

    Scaffold(containerColor = Color(0xFF07090E)) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Madhu Assistant v${BuildConfig.VERSION_NAME}",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF8FAFC),
            )
            Text(
                "Thin VoiceInteractionService hub • Zero bundled models • Zero INTERNET",
                fontSize = 12.sp,
                color = Color(0xFF94A3B8),
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0F141C),
                border = BorderStroke(1.dp, Color(0xFF222F3E)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Voice Engine Routing", fontWeight = FontWeight.Bold, color = Color(0xFFF8FAFC))
                    Text(
                        "Active Tier: ${routeStatus.activeTier.name}" +
                            if (routeStatus.isSilentSystemFallback) " (silent fallback)" else "",
                        fontSize = 12.sp,
                        color = Color(0xFFA78BFA),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure {
                                    Toast.makeText(context, "Open Settings -> Default Digital Assistant", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFA78BFA)),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Set Default", color = Color(0xFF07090E), fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(ScreenQrContract.ACTION_SCAN_SCREEN_QR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure {
                                    Toast.makeText(context, "Install Madhu QR plugin for screen QR scan", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Launch QR")
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0F141C),
                border = BorderStroke(1.dp, Color(0xFF222F3E)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val a11yGranted = MadhuAccessibilityService.isAccessibilityPermissionGranted(context)
                val a11yActive = MadhuAccessibilityService.isServiceActive()
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Protected-Screen Fallback (Opt-In)", fontWeight = FontWeight.Bold, color = Color(0xFFF8FAFC))
                    Text(
                        if (a11yGranted && a11yActive) {
                            "Madhu Accessibility fallback: Active (used only if VoiceInteraction read fails)"
                        } else if (a11yGranted) {
                            "Madhu Accessibility fallback: Granted (connecting...)"
                        } else {
                            "Madhu Accessibility fallback: Off by default. Enable only to read protected screens."
                        },
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8),
                    )
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(ScreenReadEscalationCoordinator.buildAccessibilitySettingsIntent())
                            }.onFailure {
                                Toast.makeText(context, "Open Settings -> Accessibility -> Madhu Screen Reader", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (a11yGranted) "Manage Accessibility Permission" else "Enable Madhu Accessibility")
                    }
                }
            }

            SlotManagerSection()

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0F141C),
                border = BorderStroke(1.dp, Color(0xFF222F3E)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Discovered Plugins (${plugins.size})", fontWeight = FontWeight.Bold, color = Color(0xFFF8FAFC))
                        OutlinedButton(onClick = {
                            plugins = PluginDiscoveryRegistry.discoverAll(context)
                            routeStatus = router.resolveRoute(router.resolveInstalledVoicePackages(context))
                        }) {
                            Text("Rescan", fontSize = 11.sp)
                        }
                    }
                    if (plugins.isEmpty()) {
                        Text(
                            "No external Madhu plugins installed yet; silent system STT fallback active.",
                            fontSize = 12.sp,
                            color = Color(0xFF94A3B8),
                        )
                    } else {
                        plugins.forEach { plugin ->
                            Text(
                                "${plugin.displayName} [${plugin.capability.key}] • ${plugin.packageName}",
                                fontSize = 12.sp,
                                color = Color(0xFFE2E8F0),
                            )
                        }
                    }
                }
            }

            SuggestionsBoxSection()
        }
    }
}
