package local.photoframe.core.json

/**
 * The single JSON string escaper (design D3). The writer, the index and the
 * logger all quote strings through it, so they can't disagree.
 */
object JsonStrings {
    private const val HEX = "0123456789abcdef"

    /** Appends [value] to [out] as a quoted, escaped JSON string. */
    fun appendQuoted(
        out: StringBuilder,
        value: String,
    ) {
        out.append('"')
        for (c in value) {
            when (c) {
                '"' -> out.append("\\\"")

                '\\' -> out.append("\\\\")

                '\n' -> out.append("\\n")

                '\r' -> out.append("\\r")

                '\t' -> out.append("\\t")

                '\b' -> out.append("\\b")

                '\u000C' -> out.append("\\f")

                // Line and paragraph separators are valid JSON but break
                // line-oriented readers of the log, so escape them too.
                '\u2028', '\u2029' -> appendUnicodeEscape(out, c)

                else -> if (c < '\u0020') appendUnicodeEscape(out, c) else out.append(c)
            }
        }
        out.append('"')
    }

    /** Returns [value] as a quoted, escaped JSON string. */
    fun quote(value: String): String = StringBuilder(value.length + 2).also { appendQuoted(it, value) }.toString()

    private fun appendUnicodeEscape(
        out: StringBuilder,
        c: Char,
    ) {
        val code = c.code
        out
            .append("\\u")
            .append(HEX[(code shr 12) and 0xF])
            .append(HEX[(code shr 8) and 0xF])
            .append(HEX[(code shr 4) and 0xF])
            .append(HEX[code and 0xF])
    }
}

/** Serialises [JsonValue] trees as compact JSON on one line. */
object JsonWriter {
    fun write(value: JsonValue): String = StringBuilder().also { append(it, value) }.toString()

    fun append(
        out: StringBuilder,
        value: JsonValue,
    ) {
        when (value) {
            is JsonObject -> {
                out.append('{')
                var first = true
                for ((key, member) in value.members) {
                    if (!first) out.append(',')
                    first = false
                    JsonStrings.appendQuoted(out, key)
                    out.append(':')
                    append(out, member)
                }
                out.append('}')
            }

            is JsonArray -> {
                out.append('[')
                value.items.forEachIndexed { i, item ->
                    if (i > 0) out.append(',')
                    append(out, item)
                }
                out.append(']')
            }

            is JsonString -> {
                JsonStrings.appendQuoted(out, value.value)
            }

            is JsonNumber -> {
                out.append(value.text)
            }

            is JsonBoolean -> {
                out.append(value.value)
            }

            is JsonNull -> {
                out.append("null")
            }
        }
    }
}

/** Small builders for constructing trees in code, e.g. index entries and log events. */
object Json {
    fun obj(vararg members: Pair<String, JsonValue>): JsonObject = JsonObject(linkedMapOf(*members))

    fun arr(items: List<JsonValue>): JsonArray = JsonArray(items)

    fun str(value: String): JsonString = JsonString(value)

    fun num(value: Long): JsonNumber = JsonNumber.of(value)

    fun bool(value: Boolean): JsonBoolean = JsonBoolean(value)

    fun nul(): JsonNull = JsonNull()
}
