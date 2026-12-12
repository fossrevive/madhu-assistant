/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

/**
 * Pure-Kotlin safe command builder and component validator for Tier 3 Shizuku operations
 * (compatible with Shizuku, Shizuku-Next, and Porter).
 * Rejects all shell metacharacters and malformed Android component names.
 */
object ShizukuCommandFormatter {

    private val PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")
    private val CLASS_REGEX = Regex(
        "^(\\.[a-zA-Z_][a-zA-Z0-9_]*(\\.[a-zA-Z_][a-zA-Z0-9_]*)*|" +
            "[a-zA-Z_][a-zA-Z0-9_]*(\\.[a-zA-Z_][a-zA-Z0-9_]*)+)$"
    )
    private val SAFE_PATH_REGEX = Regex("^/[a-zA-Z0-9_./-]+$")
    private val FORBIDDEN_SHELL_CHARS = charArrayOf(
        ';', '&', '|', '$', '`', '\n', '\r', '\u0000',
        '\'', '"', '<', '>', '(', ')', '{', '}', '\\', '*', '?', ' ', '\t',
    )

    fun containsForbiddenShellChars(value: String): Boolean =
        value.any { it in FORBIDDEN_SHELL_CHARS }

    fun validatePackageName(packageName: String): String {
        val trimmed = packageName.trim()
        require(trimmed.isNotEmpty() && !containsForbiddenShellChars(trimmed)) {
            "Rejected unsafe or blank package name"
        }
        require(PACKAGE_REGEX.matches(trimmed)) {
            "Invalid Android package name: '$trimmed'"
        }
        return trimmed
    }

    fun validateClassName(className: String): String {
        val trimmed = className.trim()
        require(trimmed.isNotEmpty() && !containsForbiddenShellChars(trimmed)) {
            "Rejected unsafe or blank class name"
        }
        require(CLASS_REGEX.matches(trimmed)) {
            "Invalid Android class name: '$trimmed'"
        }
        return trimmed
    }

    /**
     * Validates `<pkg>/<Component>` strictly, rejecting shell metacharacters (`;`, `&`, `|`, `$`, backticks, etc.).
     */
    fun validateComponentName(component: String): String {
        val trimmed = component.trim()
        require(trimmed.isNotEmpty() && !containsForbiddenShellChars(trimmed)) {
            "Component contains forbidden shell characters or whitespace"
        }
        val slashIndex = trimmed.indexOf('/')
        require(slashIndex > 0 && slashIndex < trimmed.lastIndex && trimmed.indexOf('/', slashIndex + 1) == -1) {
            "Component must be '<package>/<ClassName>', got '$trimmed'"
        }
        val pkg = validatePackageName(trimmed.substring(0, slashIndex))
        val cls = validateClassName(trimmed.substring(slashIndex + 1))
        return "$pkg/$cls"
    }

    fun formatComponentName(packageName: String, className: String): String =
        "${validatePackageName(packageName)}/${validateClassName(className)}"

    fun validateOutputPath(outputPath: String): String {
        val trimmed = outputPath.trim()
        require(trimmed.isNotEmpty() && !containsForbiddenShellChars(trimmed)) {
            "Unsafe output path"
        }
        require(!trimmed.contains("..")) {
            "Path traversal not permitted in output path"
        }
        require(SAFE_PATH_REGEX.matches(trimmed)) {
            "Invalid absolute output path: '$trimmed'"
        }
        return trimmed
    }

    fun buildClickTileCommand(component: String): List<String> =
        listOf("cmd", "statusbar", "click-tile", validateComponentName(component))

    fun buildClickTileCommandString(component: String): String =
        buildClickTileCommand(component).joinToString(" ")

    fun buildAmStartCommand(component: String): List<String> =
        listOf("am", "start", "-n", validateComponentName(component))

    fun buildAmStartCommandString(component: String): String =
        buildAmStartCommand(component).joinToString(" ")

    fun buildScreencapCommand(outputPath: String? = null): List<String> =
        if (outputPath == null) {
            listOf("screencap", "-p")
        } else {
            listOf("screencap", "-p", validateOutputPath(outputPath))
        }

    fun buildScreencapCommandString(outputPath: String? = null): String =
        buildScreencapCommand(outputPath).joinToString(" ")
}
