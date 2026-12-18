package local.photoframe.core.log

/**
 * Receives each formatted log entry (design D11). The logcat and file sinks
 * live in `:app`.
 *
 * [line] is one complete JSON object with no trailing newline; a file sink
 * adds its own line terminator. [level] is passed alongside so a sink can map
 * it (logcat priority) or prioritise by it (drop `debug` first) without
 * parsing the line. A sink should not throw; if it does, the [Logger]
 * ignores the failure and still calls the other sinks.
 */
fun interface LogSink {
    fun write(
        level: LogLevel,
        line: String,
    )
}

/** Keeps every line in memory, in order. For tests, on the JVM and on the device. */
class MemoryLogSink : LogSink {
    private val entries = ArrayList<String>()

    @Synchronized
    override fun write(
        level: LogLevel,
        line: String,
    ) {
        entries.add(line)
    }

    /** A copy of the lines written so far. */
    @Synchronized
    fun lines(): List<String> = ArrayList(entries)

    @Synchronized
    fun clear() {
        entries.clear()
    }
}
