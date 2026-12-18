package local.photoframe.core.json

/** A syntax error, with the position where parsing stopped. */
class JsonParseException(
    val reason: String,
    val position: JsonPosition,
) : Exception("$reason at $position")

/**
 * Strict RFC 8259 parser (design D3).
 *
 * - Accepts exactly one value, surrounded by optional whitespace. A leading
 *   UTF-8 byte order mark is ignored, because some Mac editors write one.
 * - Rejects duplicate object keys, since a configuration with two values for
 *   one field is a mistake, not a choice.
 * - Rejects nesting deeper than [maxDepth] instead of overflowing the stack.
 */
class JsonParser private constructor(
    private val text: String,
    private val maxDepth: Int,
) {
    private var index = 0
    private var line = 1
    private var lineStart = 0

    companion object {
        const val DEFAULT_MAX_DEPTH = 128
        private const val BOM = '\uFEFF'

        /** Parses [text] as one JSON value. Throws [JsonParseException] on any syntax error. */
        fun parse(
            text: String,
            maxDepth: Int = DEFAULT_MAX_DEPTH,
        ): JsonValue = JsonParser(text, maxDepth).parseDocument()
    }

    private fun parseDocument(): JsonValue {
        if (text.isNotEmpty() && text[0] == BOM) index = 1
        skipWhitespace()
        if (atEnd()) throw error("empty document")
        val value = parseValue(depth = 0)
        skipWhitespace()
        if (!atEnd()) throw error("unexpected character '${describe(peek())}' after the end of the value")
        return value
    }

    private fun parseValue(depth: Int): JsonValue {
        if (depth > maxDepth) throw error("nesting deeper than $maxDepth levels")
        val start = position()
        return when (val c = peek()) {
            '{' -> {
                parseObject(start, depth)
            }

            '[' -> {
                parseArray(start, depth)
            }

            '"' -> {
                JsonString(parseString(), start)
            }

            't' -> {
                parseLiteral("true", start) { JsonBoolean(true, it) }
            }

            'f' -> {
                parseLiteral("false", start) { JsonBoolean(false, it) }
            }

            'n' -> {
                parseLiteral("null", start) { JsonNull(it) }
            }

            else -> {
                if (c == '-' ||
                    c in '0'..'9'
                ) {
                    parseNumber(start)
                } else {
                    throw error("unexpected character '${describe(c)}'")
                }
            }
        }
    }

    private fun parseObject(
        start: JsonPosition,
        depth: Int,
    ): JsonObject {
        index++ // '{'
        val members = LinkedHashMap<String, JsonValue>()
        val keyPositions = HashMap<String, JsonPosition>()
        skipWhitespace()
        if (peekOrNull() == '}') {
            index++
            return JsonObject(members, keyPositions, start)
        }
        while (true) {
            skipWhitespace()
            if (peekOrNull() != '"') throw error("expected a string key")
            val keyPosition = position()
            val key = parseString()
            if (key in members) throw JsonParseException("duplicate key \"$key\"", keyPosition)
            skipWhitespace()
            expect(':')
            skipWhitespace()
            members[key] = parseValue(depth + 1)
            keyPositions[key] = keyPosition
            skipWhitespace()
            when (peekOrNull()) {
                ',' -> {
                    index++
                }

                '}' -> {
                    index++
                    return JsonObject(members, keyPositions, start)
                }

                else -> {
                    throw error("expected ',' or '}' in object")
                }
            }
        }
    }

    private fun parseArray(
        start: JsonPosition,
        depth: Int,
    ): JsonArray {
        index++ // '['
        val items = ArrayList<JsonValue>()
        skipWhitespace()
        if (peekOrNull() == ']') {
            index++
            return JsonArray(items, start)
        }
        while (true) {
            skipWhitespace()
            items.add(parseValue(depth + 1))
            skipWhitespace()
            when (peekOrNull()) {
                ',' -> {
                    index++
                }

                ']' -> {
                    index++
                    return JsonArray(items, start)
                }

                else -> {
                    throw error("expected ',' or ']' in array")
                }
            }
        }
    }

    private fun parseString(): String {
        index++ // opening quote
        val sb = StringBuilder()
        while (true) {
            if (atEnd()) throw error("unterminated string")
            val c = text[index]
            when {
                c == '"' -> {
                    index++
                    return sb.toString()
                }

                c == '\\' -> {
                    index++
                    parseEscape(sb)
                }

                c < '\u0020' -> {
                    throw error("unescaped control character in string")
                }

                else -> {
                    sb.append(c)
                    index++
                }
            }
        }
    }

    private fun parseEscape(sb: StringBuilder) {
        if (atEnd()) throw error("unterminated escape")
        when (val c = text[index++]) {
            '"' -> {
                sb.append('"')
            }

            '\\' -> {
                sb.append('\\')
            }

            '/' -> {
                sb.append('/')
            }

            'b' -> {
                sb.append('\b')
            }

            'f' -> {
                sb.append('\u000C')
            }

            'n' -> {
                sb.append('\n')
            }

            'r' -> {
                sb.append('\r')
            }

            't' -> {
                sb.append('\t')
            }

            'u' -> {
                sb.append(parseHex4())
            }

            else -> {
                index--
                throw error("invalid escape '\\${describe(c)}'")
            }
        }
    }

    private fun parseHex4(): Char {
        if (index + 4 > text.length) throw error("incomplete \\u escape")
        var value = 0
        for (i in 0 until 4) {
            val digit = Character.digit(text[index], 16)
            if (digit < 0) throw error("invalid hex digit in \\u escape")
            value = value * 16 + digit
            index++
        }
        // Lone surrogates are kept as-is; RFC 8259 allows them in the grammar.
        return value.toChar()
    }

    private fun parseNumber(start: JsonPosition): JsonNumber {
        val begin = index
        if (peekOrNull() == '-') index++
        when (peekOrNull()) {
            '0' -> index++
            in '1'..'9' -> skipDigits()
            else -> throw error("invalid number")
        }
        if (peekOrNull() == '.') {
            index++
            if (peekOrNull() !in '0'..'9') throw error("digit expected after decimal point")
            skipDigits()
        }
        if (peekOrNull() == 'e' || peekOrNull() == 'E') {
            index++
            if (peekOrNull() == '+' || peekOrNull() == '-') index++
            if (peekOrNull() !in '0'..'9') throw error("digit expected in exponent")
            skipDigits()
        }
        return JsonNumber(text.substring(begin, index), start)
    }

    private fun skipDigits() {
        while (peekOrNull() in '0'..'9') index++
    }

    private inline fun parseLiteral(
        word: String,
        start: JsonPosition,
        build: (JsonPosition) -> JsonValue,
    ): JsonValue {
        if (!text.startsWith(word, index)) throw error("invalid literal")
        index += word.length
        return build(start)
    }

    private fun skipWhitespace() {
        while (!atEnd()) {
            when (text[index]) {
                ' ', '\t', '\r' -> {
                    index++
                }

                '\n' -> {
                    index++
                    line++
                    lineStart = index
                }

                else -> {
                    return
                }
            }
        }
    }

    private fun expect(c: Char) {
        if (peekOrNull() != c) throw error("expected '$c'")
        index++
    }

    private fun atEnd(): Boolean = index >= text.length

    private fun peek(): Char = if (atEnd()) throw error("unexpected end of input") else text[index]

    private fun peekOrNull(): Char? = if (atEnd()) null else text[index]

    private fun position(): JsonPosition = JsonPosition(line, index - lineStart + 1)

    private fun error(reason: String): JsonParseException {
        val r = if (atEnd() && !reason.contains("end of input")) "$reason (unexpected end of input)" else reason
        return JsonParseException(r, position())
    }

    private fun describe(c: Char): String = if (c < '\u0020') "\\u%04x".format(c.code) else c.toString()
}
