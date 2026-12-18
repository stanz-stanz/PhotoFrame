package local.photoframe.core.json

/** Line and column (both from 1) of a value's first character in the source text. */
data class JsonPosition(
    val line: Int,
    val column: Int,
) {
    override fun toString(): String = "line $line, column $column"

    companion object {
        /** Position for values built in code rather than parsed. */
        val NONE = JsonPosition(0, 0)
    }
}

/**
 * A parsed or constructed JSON value (RFC 8259). Parsed values carry the
 * position of their first character, so validators can point at the exact
 * place in `frame.json` (design D3).
 */
sealed class JsonValue {
    abstract val position: JsonPosition

    /** Short type name for error messages. */
    abstract val typeName: String
}

class JsonObject(
    /** Members in source order. Keys are unique (the parser rejects duplicates). */
    val members: Map<String, JsonValue>,
    /** Position of each member's key, for "unknown field" messages. */
    val keyPositions: Map<String, JsonPosition> = emptyMap(),
    override val position: JsonPosition = JsonPosition.NONE,
) : JsonValue() {
    override val typeName: String get() = "object"

    operator fun get(key: String): JsonValue? = members[key]

    fun keyPosition(key: String): JsonPosition = keyPositions[key] ?: position

    override fun equals(other: Any?): Boolean = other is JsonObject && other.members == members

    override fun hashCode(): Int = members.hashCode()

    override fun toString(): String = JsonWriter.write(this)
}

class JsonArray(
    val items: List<JsonValue>,
    override val position: JsonPosition = JsonPosition.NONE,
) : JsonValue() {
    override val typeName: String get() = "array"

    override fun equals(other: Any?): Boolean = other is JsonArray && other.items == items

    override fun hashCode(): Int = items.hashCode()

    override fun toString(): String = JsonWriter.write(this)
}

class JsonString(
    val value: String,
    override val position: JsonPosition = JsonPosition.NONE,
) : JsonValue() {
    override val typeName: String get() = "string"

    override fun equals(other: Any?): Boolean = other is JsonString && other.value == value

    override fun hashCode(): Int = value.hashCode()

    override fun toString(): String = JsonWriter.write(this)
}

/**
 * A number, kept as its source text so that integers of any size and decimal
 * values lose nothing until the caller chooses a type.
 */
class JsonNumber(
    val text: String,
    override val position: JsonPosition = JsonPosition.NONE,
) : JsonValue() {
    override val typeName: String get() = "number"

    /** True when the text has no fraction or exponent part. */
    val isInteger: Boolean get() = text.none { it == '.' || it == 'e' || it == 'E' }

    /** The value as a Long, or null when it isn't an integer or doesn't fit. */
    fun toLongOrNull(): Long? = if (isInteger) text.toLongOrNull() else null

    fun toDouble(): Double = text.toDouble()

    override fun equals(other: Any?): Boolean = other is JsonNumber && other.text == text

    override fun hashCode(): Int = text.hashCode()

    override fun toString(): String = text

    companion object {
        fun of(value: Long): JsonNumber = JsonNumber(value.toString())

        fun of(value: Int): JsonNumber = JsonNumber(value.toString())
    }
}

class JsonBoolean(
    val value: Boolean,
    override val position: JsonPosition = JsonPosition.NONE,
) : JsonValue() {
    override val typeName: String get() = "boolean"

    override fun equals(other: Any?): Boolean = other is JsonBoolean && other.value == value

    override fun hashCode(): Int = value.hashCode()

    override fun toString(): String = value.toString()
}

class JsonNull(
    override val position: JsonPosition = JsonPosition.NONE,
) : JsonValue() {
    override val typeName: String get() = "null"

    override fun equals(other: Any?): Boolean = other is JsonNull

    override fun hashCode(): Int = 0

    override fun toString(): String = "null"
}
