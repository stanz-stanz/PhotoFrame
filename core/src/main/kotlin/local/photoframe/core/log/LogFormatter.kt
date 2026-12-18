package local.photoframe.core.log

import local.photoframe.core.json.Json
import local.photoframe.core.json.JsonObject
import local.photoframe.core.json.JsonValue
import local.photoframe.core.json.JsonWriter
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Formats one log entry as a single line of compact JSON (diagnostics spec,
 * "Structured log entries"). The line has exactly four keys, in this order:
 *
 * ```
 * {"ts":"2026-12-16T09:30:00.123+01:00","level":"info","event":"library.indexed","fields":{"photos":120}}
 * ```
 *
 * - `ts`: local time with milliseconds and a numeric zone offset (`Z` for UTC).
 * - `level`: [LogLevel.wire].
 * - `event`: one of [LogEvents.ALL].
 * - `fields`: an object, empty when the entry has none. Nesting keeps field
 *   names from ever colliding with the three keys above.
 *
 * All strings go through the shared escaper in `JsonStrings`, which also
 * escapes line breaks, so the line never contains a raw newline.
 */
object LogFormatter {
    private val TIMESTAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX")

    /**
     * Returns the entry as one line without a line terminator.
     *
     * Misuse (an unknown event, a repeated field, or a field refused when it
     * was built) throws [IllegalArgumentException] when [LogPolicy.strict] is
     * set. Otherwise the whole entry is replaced by the fixed misuse entry: an
     * `error`-level `error.unexpected` entry whose only field, [LogField.MISUSE_KEY],
     * names the misuse category (decision D-011). Building it can't fail, so
     * the crash handler can't loop on it.
     */
    fun format(
        time: ZonedDateTime,
        level: LogLevel,
        event: String,
        fields: List<LogField>,
    ): String {
        if (event !in LogEvents.ALL) return misuse(time, LogMisuse.UNKNOWN_EVENT, "unknown log event: \"$event\"")
        val members = LinkedHashMap<String, JsonValue>(fields.size * 2)
        for (field in fields) {
            field.misuse?.let { return misuse(time, it, "refused log field") }
            if (members.put(field.name, field.toJson()) != null) {
                return misuse(time, LogMisuse.REPEATED_FIELD, "repeated log field: \"${field.name}\"")
            }
        }
        return line(time, level, event, members)
    }

    private fun misuse(
        time: ZonedDateTime,
        kind: LogMisuse,
        message: String,
    ): String {
        if (LogPolicy.strict) throw IllegalArgumentException(message)
        val fields = LinkedHashMap<String, JsonValue>(2)
        fields[LogField.MISUSE_KEY] = Json.str(kind.wire)
        return line(time, LogLevel.ERROR, LogEvents.ERROR_UNEXPECTED, fields)
    }

    private fun line(
        time: ZonedDateTime,
        level: LogLevel,
        event: String,
        fields: Map<String, JsonValue>,
    ): String =
        JsonWriter.write(
            Json.obj(
                "ts" to Json.str(TIMESTAMP.format(time)),
                "level" to Json.str(level.wire),
                "event" to Json.str(event),
                "fields" to JsonObject(fields),
            ),
        )
}
