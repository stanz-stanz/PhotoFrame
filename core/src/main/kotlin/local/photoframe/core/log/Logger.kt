package local.photoframe.core.log

import local.photoframe.core.time.FrameClock

/**
 * Structured logger (design D11). Formats each entry with [LogFormatter],
 * timestamped by [clock], and hands the line to every sink in order.
 *
 * Entries below [minLevel] are dropped before the clock is read or anything
 * is formatted. [minLevel] can be changed at any time from any thread.
 *
 * Misuse (an unknown event, an invalid or forbidden field name, a repeated
 * field) throws [IllegalArgumentException] so tests catch it at the call
 * site. A sink that throws does not stop the other sinks and never reaches
 * the caller, because the crash handler logs through this class.
 */
class Logger(
    private val clock: FrameClock,
    sinks: List<LogSink>,
    minLevel: LogLevel,
) {
    private val sinks: List<LogSink> = ArrayList(sinks)

    @Volatile
    var minLevel: LogLevel = minLevel

    fun isEnabled(level: LogLevel): Boolean = level.isAtLeast(minLevel)

    fun log(
        level: LogLevel,
        event: String,
        vararg fields: LogField,
    ) {
        if (!isEnabled(level)) return
        val line = LogFormatter.format(clock.now(), level, event, fields.asList())
        for (sink in sinks) {
            try {
                sink.write(level, line)
            } catch (ignored: Exception) {
                // A broken sink must not break logging to the others.
            }
        }
    }

    fun debug(
        event: String,
        vararg fields: LogField,
    ) = log(LogLevel.DEBUG, event, *fields)

    fun info(
        event: String,
        vararg fields: LogField,
    ) = log(LogLevel.INFO, event, *fields)

    fun warn(
        event: String,
        vararg fields: LogField,
    ) = log(LogLevel.WARN, event, *fields)

    fun error(
        event: String,
        vararg fields: LogField,
    ) = log(LogLevel.ERROR, event, *fields)

    /** Logs [error] at `error` level with its stack trace in the `error` field. */
    fun error(
        event: String,
        error: Throwable,
        vararg fields: LogField,
    ) = log(LogLevel.ERROR, event, *fields, LogField.exception(error))
}
