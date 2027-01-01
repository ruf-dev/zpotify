package ru.zpotify.core.data

/**
 * Minimal self-contained JSON codec for [ListeningEvent] so pure JVM unit tests do not depend on
 * Android's unmocked org.json or extra serialization libraries.
 */
internal object ListeningOutboxJson {
    private const val HEX_RADIX = 16
    private const val UNICODE_HEX_DIGITS = 4
    private const val CONTROL_CHAR_LIMIT = 0x20

    fun encode(events: List<ListeningEvent>): String =
        buildString {
            append('[')
            events.forEachIndexed { index, event ->
                if (index > 0) append(',')
                appendEvent(event)
            }
            append(']')
        }

    fun decode(raw: String): List<ListeningEvent> {
        val parsed = runCatching { JsonParser(raw).parseValue() }.getOrNull() as? List<*> ?: return emptyList()
        return parsed.filterIsInstance<Map<*, *>>().mapNotNull(::toEvent)
    }

    @Suppress("LongMethod")
    private fun StringBuilder.appendEvent(event: ListeningEvent) {
        append('{')
        appendField("event_id", event.eventId)
        append(',')
        appendField("reporter_id", event.reporterId)
        append(',')
        appendField("session_id", event.sessionId)
        append(',')
        append("\"revision\":").append(event.revision).append(',')
        appendField("type", event.type.name)
        append(',')
        append("\"song_id\":").append(event.songId).append(',')
        append("\"file_id\":").append(event.fileId).append(',')
        appendField("song_title", event.songTitle)
        append(',')
        appendField("artist_names", event.artistNames)
        append(',')
        append("\"artist_uuids\":[")
        event.artistUuids.forEachIndexed { i, uuid ->
            if (i > 0) append(',')
            appendQuoted(uuid)
        }
        append("],\"source_type\":")
        appendQuoted(event.sourceType.name)
        append(',')
        appendField("source_id", event.sourceId)
        append(',')
        append("\"listened_ms\":").append(event.listenedMs).append(',')
        append("\"position_ms\":").append(event.positionMs).append(',')
        append("\"duration_ms\":").append(event.durationMs).append(',')
        if (event.endReason != null) {
            append("\"end_reason\":")
            appendQuoted(event.endReason.name)
            append(',')
        }
        append("\"occurred_at_ms\":").append(event.occurredAtMs)
        append('}')
    }

    private fun StringBuilder.appendField(
        key: String,
        value: String,
    ) {
        appendQuoted(key)
        append(':')
        appendQuoted(value)
    }

    private fun StringBuilder.appendQuoted(value: String) {
        val backslash = '\\'
        append('"')
        value.forEach { char ->
            when (char) {
                '"' -> {
                    append(backslash)
                    append('"')
                }

                '\\' -> {
                    append(backslash)
                    append(backslash)
                }

                '\n' -> {
                    append(backslash)
                    append('n')
                }

                '\r' -> {
                    append(backslash)
                    append('r')
                }

                '\t' -> {
                    append(backslash)
                    append('t')
                }

                '\b' -> {
                    append(backslash)
                    append('b')
                }

                '\u000C' -> {
                    append(backslash)
                    append('f')
                }

                else -> {
                    if (char.code < CONTROL_CHAR_LIMIT) {
                        append(backslash)
                        append("u%04x".format(char.code))
                    } else {
                        append(char)
                    }
                }
            }
        }
        append('"')
    }

    private fun toEvent(map: Map<*, *>): ListeningEvent? =
        runCatching { buildEventFromMap(map) }.getOrNull()?.takeIf(::isValidDecodedEvent)

    private fun buildEventFromMap(map: Map<*, *>): ListeningEvent {
        val endReason = (map["end_reason"] as? String)?.let { enumValueOf<ListeningEndReason>(it) }
        val uuids = (map["artist_uuids"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        return ListeningEvent(
            eventId = map.requiredString("event_id"),
            reporterId = map.requiredString("reporter_id"),
            sessionId = map.requiredString("session_id"),
            revision = map.requiredLong("revision").toInt(),
            type = enumValueOf(map.requiredString("type")),
            songId = map.requiredLong("song_id"),
            fileId = map.requiredLong("file_id"),
            songTitle = map["song_title"] as? String ?: "",
            artistNames = map["artist_names"] as? String ?: "",
            artistUuids = uuids,
            sourceType = enumValueOf(map.requiredString("source_type")),
            sourceId = map["source_id"] as? String ?: "",
            listenedMs = map["listened_ms"] as? Long ?: 0L,
            positionMs = map["position_ms"] as? Long ?: 0L,
            durationMs = map["duration_ms"] as? Long ?: 0L,
            endReason = endReason,
            occurredAtMs = map["occurred_at_ms"] as? Long ?: 0L,
        )
    }

    private fun isValidDecodedEvent(event: ListeningEvent): Boolean {
        val idsPresent = event.eventId.isNotBlank() && event.reporterId.isNotBlank() && event.sessionId.isNotBlank()
        val idsPositive = event.revision >= 1 && event.songId > 0L && event.fileId > 0L
        val finishedReasonOk = event.type != ListeningEventType.FINISHED || event.endReason != null
        return idsPresent && idsPositive && finishedReasonOk
    }

    private fun Map<*, *>.requiredString(key: String): String {
        val value = this[key] as? String ?: error("Missing string $key")
        return value
    }

    private fun Map<*, *>.requiredLong(key: String): Long {
        val value = this[key] as? Long ?: error("Missing number $key")
        return value
    }

    @Suppress("TooManyFunctions")
    private class JsonParser(
        private val text: String,
    ) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            val ch = peek()
            return when {
                ch == '{' -> parseObject()
                ch == '[' -> parseArray()
                ch == '"' -> parseString()
                ch == 't' -> parseLiteral("true", true)
                ch == 'f' -> parseLiteral("false", false)
                ch == 'n' -> parseLiteral("null", null)
                ch == '-' || ch.isDigit() -> parseNumber()
                else -> error("Unsupported JSON value")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val result = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                result[key] = parseValue()
                skipWhitespace()
                val next = peek()
                when (next) {
                    ',' -> {
                        pos++
                    }

                    '}' -> {
                        pos++
                        return result
                    }

                    else -> {
                        error("Expected object separator")
                    }
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val result = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return result
            }
            while (true) {
                result.add(parseValue())
                skipWhitespace()
                val next = peek()
                when (next) {
                    ',' -> {
                        pos++
                    }

                    ']' -> {
                        pos++
                        return result
                    }

                    else -> {
                        error("Expected array separator")
                    }
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when {
                    ch == '"' -> return sb.toString()
                    ch == '\\' -> sb.append(parseEscapedChar())
                    else -> sb.append(ch)
                }
            }
            error("Unterminated string")
        }

        private fun parseEscapedChar(): Char {
            require(pos < text.length) { "Incomplete escape" }
            val esc = text[pos++]
            return when (esc) {
                '"' -> '"'
                '\\' -> '\\'
                '/' -> '/'
                'b' -> '\b'
                'f' -> '\u000C'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> parseUnicodeEscape()
                else -> error("Unsupported escape")
            }
        }

        private fun parseUnicodeEscape(): Char {
            val end = pos + UNICODE_HEX_DIGITS
            require(end <= text.length) { "Short unicode escape" }
            val hex = text.substring(pos, end)
            pos = end
            return hex.toInt(HEX_RADIX).toChar()
        }

        private fun parseNumber(): Long {
            val start = pos
            if (peek() == '-') pos++
            while (pos < text.length && text[pos].isDigit()) pos++
            return text.substring(start, pos).toLong()
        }

        private fun parseLiteral(
            literal: String,
            value: Any?,
        ): Any? {
            require(text.startsWith(literal, pos)) { "Bad literal" }
            pos += literal.length
            return value
        }

        private fun expect(ch: Char) {
            require(peek() == ch) { "Expected delimiter" }
            pos++
        }

        private fun peek(): Char {
            require(pos < text.length) { "Unexpected end of JSON" }
            return text[pos]
        }

        private fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }
    }
}
