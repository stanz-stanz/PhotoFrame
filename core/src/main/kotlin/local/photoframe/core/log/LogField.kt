package local.photoframe.core.log

import local.photoframe.core.json.Json
import local.photoframe.core.json.JsonNull
import local.photoframe.core.json.JsonNumber
import local.photoframe.core.json.JsonValue
import java.io.PrintWriter
import java.io.StringWriter

/**
 * One named, typed value in a log entry's `fields` object.
 *
 * Privacy rule (diagnostics spec, "No photo content in logs"): the log never
 * holds photo pixels, keywords or captions, and identifies a photo only by
 * its path relative to the photo folder. To make that hard to break:
 * - a photo is logged only through [photo], which takes the relative path
 *   string and nothing else, under the fixed key [PHOTO_KEY], which the
 *   other factories refuse;
 * - every field name is checked when the field is built, and any name that
 *   contains `keyword` or `caption` (any case, singular or plural) is
 *   refused.
 * Don't pass keyword or caption text as the value of any other field either.
 *
 * Names start with a lowercase ASCII letter, followed by ASCII letters,
 * digits or `_` (for example `durationMs`).
 *
 * A refused field throws [IllegalArgumentException] when [LogPolicy.strict]
 * is set. Otherwise the factory returns a marker field, and the entry that
 * contains it is logged as the fixed misuse entry instead (decision D-011).
 */
sealed class LogField(
    val name: String,
) {
    internal abstract fun toJson(): JsonValue

    /** The misuse this field stands for, or null for a valid field. */
    internal open val misuse: LogMisuse? get() = null

    private class Text(
        name: String,
        val value: String,
    ) : LogField(name) {
        override fun toJson(): JsonValue = Json.str(value)
    }

    private class Whole(
        name: String,
        val value: Long,
    ) : LogField(name) {
        override fun toJson(): JsonValue = Json.num(value)
    }

    private class Flag(
        name: String,
        val value: Boolean,
    ) : LogField(name) {
        override fun toJson(): JsonValue = Json.bool(value)
    }

    private class Decimal(
        name: String,
        val value: Double,
    ) : LogField(name) {
        // NaN and the infinities are not valid JSON numbers, so they become null.
        override fun toJson(): JsonValue =
            if (value.isNaN() || value.isInfinite()) JsonNull() else JsonNumber(value.toString())
    }

    private class Texts(
        name: String,
        val values: List<String>,
    ) : LogField(name) {
        override fun toJson(): JsonValue = Json.arr(values.map { Json.str(it) })
    }

    /** Stands in for a refused field when [LogPolicy.strict] is off. Never written. */
    private class Misused(
        override val misuse: LogMisuse,
    ) : LogField(MISUSE_KEY) {
        override fun toJson(): JsonValue = JsonNull()
    }

    companion object {
        /** Key of the field written by [photo]. */
        const val PHOTO_KEY = "photo"

        /** Key of the field written by [exception]. */
        const val ERROR_KEY = "error"

        /** Key of the field in the fixed misuse entry that names the misuse category. */
        const val MISUSE_KEY = "logMisuse"

        private val FORBIDDEN_NAME_PARTS = listOf("keyword", "caption")

        fun string(
            name: String,
            value: String,
        ): LogField = general(name) { Text(it, value) }

        fun long(
            name: String,
            value: Long,
        ): LogField = general(name) { Whole(it, value) }

        fun bool(
            name: String,
            value: Boolean,
        ): LogField = general(name) { Flag(it, value) }

        fun double(
            name: String,
            value: Double,
        ): LogField = general(name) { Decimal(it, value) }

        fun strings(
            name: String,
            values: List<String>,
        ): LogField = general(name) { Texts(it, ArrayList(values)) }

        /**
         * The only way to identify a photo in the log: its path below the
         * photo folder, with `/` separators. Refuses absolute paths,
         * backslashes and empty, `.` or `..` segments.
         */
        fun photo(relativePath: String): LogField {
            val problem = pathProblem(relativePath)
            return if (problem == null) Text(PHOTO_KEY, relativePath) else refuse(LogMisuse.INVALID_PHOTO_PATH, problem)
        }

        /** [error] with its full stack trace (class, message, frames, causes) as one string. */
        fun exception(error: Throwable): LogField {
            val out = StringWriter()
            PrintWriter(out).use { error.printStackTrace(it) }
            return Text(ERROR_KEY, out.toString())
        }

        /** True when [name] would be refused because it names keyword or caption content. */
        fun isForbiddenName(name: String): Boolean {
            val lower = name.lowercase()
            return FORBIDDEN_NAME_PARTS.any { lower.contains(it) }
        }

        /** Builds a general-purpose field, or refuses [name]; [PHOTO_KEY] is reserved for [photo]. */
        private inline fun general(
            name: String,
            make: (String) -> LogField,
        ): LogField =
            when {
                !isValidName(name) -> {
                    refuse(LogMisuse.INVALID_FIELD_NAME, "invalid log field name: \"$name\"")
                }

                isForbiddenName(name) -> {
                    refuse(
                        LogMisuse.FORBIDDEN_FIELD_NAME,
                        "log field \"$name\" is not allowed: keywords and captions are never logged",
                    )
                }

                name == PHOTO_KEY || name == MISUSE_KEY -> {
                    refuse(LogMisuse.RESERVED_FIELD_NAME, "log field \"$name\" is reserved")
                }

                else -> {
                    make(name)
                }
            }

        /** Throws in strict mode; otherwise returns the marker for [kind]. */
        private fun refuse(
            kind: LogMisuse,
            message: String,
        ): LogField {
            if (LogPolicy.strict) throw IllegalArgumentException(message)
            return Misused(kind)
        }

        private fun isValidName(name: String): Boolean =
            name.isNotEmpty() && name[0] in 'a'..'z' && name.all { isNameChar(it) }

        private fun isNameChar(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_'

        private fun pathProblem(path: String): String? =
            when {
                path.isEmpty() -> {
                    "photo path is empty"
                }

                path.startsWith("/") -> {
                    "photo path must be relative to the photo folder"
                }

                path.contains('\\') -> {
                    "photo path must use / separators"
                }

                path.split('/').any { it.isEmpty() || it == "." || it == ".." } -> {
                    "photo path has an empty, . or .. segment"
                }

                else -> {
                    null
                }
            }
    }
}
