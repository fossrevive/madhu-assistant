/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ShizukuCommandFormatterTest {

    @Test
    fun `formats valid cmd statusbar click-tile commands`() {
        assertEquals(
            listOf("cmd", "statusbar", "click-tile", "com.example.assist/.AssistTileService"),
            ShizukuCommandFormatter.buildClickTileCommand("com.example.assist/.AssistTileService"),
        )
        assertEquals(
            "cmd statusbar click-tile com.example.assist/com.example.assist.AssistTileService",
            ShizukuCommandFormatter.buildClickTileCommandString("com.example.assist/com.example.assist.AssistTileService"),
        )
    }

    @Test
    fun `formats valid am start -n commands`() {
        assertEquals(
            listOf("am", "start", "-n", "dev.davidv.translator/.MainActivity"),
            ShizukuCommandFormatter.buildAmStartCommand("dev.davidv.translator/.MainActivity"),
        )
        assertEquals(
            "am start -n com.openai.chatgpt/com.openai.chatgpt.MainActivity",
            ShizukuCommandFormatter.buildAmStartCommandString("com.openai.chatgpt/com.openai.chatgpt.MainActivity"),
        )
    }

    @Test
    fun `formats valid screencap -p commands`() {
        assertEquals(
            listOf("screencap", "-p"),
            ShizukuCommandFormatter.buildScreencapCommand(),
        )
        assertEquals(
            "screencap -p",
            ShizukuCommandFormatter.buildScreencapCommandString(),
        )
        assertEquals(
            listOf("screencap", "-p", "/data/local/tmp/madhu_screen.png"),
            ShizukuCommandFormatter.buildScreencapCommand("/data/local/tmp/madhu_screen.png"),
        )
    }

    @Test
    fun `rejects shell injection metacharacters in component names and paths`() {
        val maliciousComponents = listOf(
            "com.example.app/.Tile;rm -rf /",
            "com.example.app/.Tile&id",
            "com.example.app/.Tile|cat /etc/passwd",
            "com.example.app/.Tile\$(whoami)",
            "com.example.app/.Tile`id`",
            "com.example.app/.Tile\nid",
            "com.example.app/.Tile > /sdcard/x",
            "com.example.app/.TileService\$Inner",
            "com.example.app/com.example.app.Tile;sh",
            "com.example.app",
            "/com.example.app.Tile",
            "com.example.app/a/b",
        )
        for (bad in maliciousComponents) {
            assertThrows("Expected rejection for $bad", IllegalArgumentException::class.java) {
                ShizukuCommandFormatter.buildClickTileCommand(bad)
            }
            assertThrows("Expected rejection for $bad", IllegalArgumentException::class.java) {
                ShizukuCommandFormatter.buildAmStartCommand(bad)
            }
        }

        val badPaths = listOf(
            "/data/local/tmp/a.png;id",
            "/data/local/tmp/a&b.png",
            "/data/local/tmp/a|b.png",
            "/data/local/tmp/\$HOME.png",
            "/data/local/tmp/`id`.png",
            "/data/local/../etc/passwd",
            "relative/path.png",
        )
        for (badPath in badPaths) {
            assertThrows("Expected path rejection for $badPath", IllegalArgumentException::class.java) {
                ShizukuCommandFormatter.buildScreencapCommand(badPath)
            }
        }
    }
}
