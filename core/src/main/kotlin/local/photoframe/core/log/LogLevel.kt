package local.photoframe.core.log

/**
 * Severity of a log entry (design D11), lowest first. [wire] is the exact
 * text written in the `level` key; it is fixed here rather than derived from
 * the enum name so a rename can't change the log format.
 */
enum class LogLevel(
    val wire: String,
) {
    DEBUG("debug"),
    INFO("info"),
    WARN("warn"),
    ERROR("error"),
    ;

    /** True when an entry at this level passes a filter set to [minimum]. */
    fun isAtLeast(minimum: LogLevel): Boolean = ordinal >= minimum.ordinal
}
