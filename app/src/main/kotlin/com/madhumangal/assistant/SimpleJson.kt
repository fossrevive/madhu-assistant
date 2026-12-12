/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

/**
 * Pure-Kotlin lightweight JSON parser and serializer so assistant slot storage
 * runs identically on Android and pure-JVM unit tests without org.json stubs.
 */
object SimpleJson {

    fun parseObject(json: String): Map<String, Any?> {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return emptyMap()
        val parser = Parser(trimmed)
        val result = parser.readObject()
        parser.skipWhitespace()
        require(parser.isAtEnd()) { "Unexpected trailing JSON content at index ${parser.pos}" }
        return result
    }

    fun parseArray(json: String): List<Any?> {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return emptyList()
        val parser = Parser(trimmed)
        val result = parser.readArray()
        parser.skipWhitespace()
        require(parser.isAtEnd()) { "Unexpected trailing JSON content at index ${parser.pos}" }
        return result
    }

    fun stringify(value: Any?, indent: Int = 0): String = buildString {
        appendJson(this, value, indent, 0)
    }

    private fun appendJson(sb: StringBuilder, value: Any?, indent: Int, depth: Int) {
        when (value) {
            null -> sb.append("null")
            is Boolean, is Int, is Long, is Double -> sb.append(value.toString())
            is String -> appendEscapedString(sb, value)
            is Map<*, *> -> {
                if (value.isEmpty()) {
                    sb.append("{}")
                    return
                }
                sb.append('{')
                val entries = value.entries.toList()
                entries.forEachIndexed { index, (k, v) ->
                    if (indent > 0) sb.append('\n').append(" ".repeat((depth + 1) * indent))
                    appendEscapedString(sb, k.toString())
                    sb.append(if (indent > 0) ": " else ":")
                    appendJson(sb, v, indent, depth + 1)
                    if (index < entries.lastIndex) sb.append(',')
                }
                if (indent > 0) sb.append('\n').append(" ".repeat(depth * indent))
                sb.append('}')
            }
            is Iterable<*> -> {
                val items = value.toList()
                if (items.isEmpty()) {
                    sb.append("[]")
                    return
                }
                sb.append('[')
                items.forEachIndexed { index, item ->
                    if (indent > 0) sb.append('\n').append(" ".repeat((depth + 1) * indent))
                    appendJson(sb, item, indent, depth + 1)
                    if (index < items.lastIndex) sb.append(',')
                }
                if (indent > 0) sb.append('\n').append(" ".repeat(depth * indent))
                sb.append(']')
            }
            else -> appendEscapedString(sb, value.toString())
        }
    }

    private fun appendEscapedString(sb: StringBuilder, raw: String) {
        sb.append('"')
        for (ch in raw) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private class Parser(private val src: String) {
        var pos: Int = 0
            private set

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun expect(expected: Char) {
            skipWhitespace()
            require(pos < src.length && src[pos] == expected) {
                "Expected '$expected' at index $pos"
            }
            pos++
        }

        fun readValue(): Any? {
            skipWhitespace()
            require(pos < src.length) { "Unexpected end of JSON at index $pos" }
            return when (src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't', 'f' -> readBoolean()
                'n' -> readNull()
                '-', in '0'..'9' -> readNumber()
                else -> error("Unexpected token '${src[pos]}' at index $pos")
            }
        }

        fun readObject(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val map = linkedMapOf<String, Any?>()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                expect(':')
                val value = readValue()
                map[key] = value
                skipWhitespace()
                require(pos < src.length) { "Unterminated JSON object" }
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> error("Expected ',' or '}' at index $pos")
                }
            }
        }

        fun readArray(): List<Any?> {
            expect('[')
            skipWhitespace()
            val list = mutableListOf<Any?>()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(readValue())
                skipWhitespace()
                require(pos < src.length) { "Unterminated JSON array" }
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> error("Expected ',' or ']' at index $pos")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\') {
                    require(pos < src.length) { "Unterminated escape sequence" }
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            require(pos + 4 <= src.length) { "Invalid unicode escape" }
                            val hex = src.substring(pos, pos + 4)
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> error("Unknown escape '\\$esc'")
                    }
                } else {
                    sb.append(ch)
                }
            }
            error("Unterminated JSON string")
        }

        private fun readBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else if (src.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                error("Invalid boolean at index $pos")
            }
        }

        private fun readNull(): Any? {
            require(src.startsWith("null", pos)) { "Invalid null at index $pos" }
            pos += 4
            return null
        }

        private fun readNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val raw = src.substring(start, pos)
            return if (isFloat) {
                raw.toDouble()
            } else {
                raw.toLongOrNull()?.let { if (it in Int.MIN_VALUE..Int.MAX_VALUE) it.toInt() else it }
                    ?: raw.toDouble()
            }
        }
    }
}
