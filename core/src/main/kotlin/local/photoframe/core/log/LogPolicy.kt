package local.photoframe.core.log

/**
 * How the logger reacts to misuse: an unknown event, an invalid, forbidden
 * or reserved field name, a repeated field, or a photo path that isn't
 * relative (decision D-011).
 *
 * - [strict] `true` (the default, used by tests and debug builds): misuse
 *   throws [IllegalArgumentException] at the call site, so mistakes surface
 *   immediately.
 * - [strict] `false` (release builds): misuse never throws. The entry is
 *   replaced by a fixed `error.unexpected` entry that names only the misuse
 *   category, so one wrong log call can't crash the unattended frame, the
 *   crash handler can't crash-loop, and no private data reaches the log.
 */
object LogPolicy {
    @Volatile
    var strict: Boolean = true
}

/** Kinds of logging misuse, written in the fallback entry's `logMisuse` field. */
enum class LogMisuse(
    val wire: String,
) {
    INVALID_FIELD_NAME("invalid_field_name"),
    FORBIDDEN_FIELD_NAME("forbidden_field_name"),
    RESERVED_FIELD_NAME("reserved_field_name"),
    INVALID_PHOTO_PATH("invalid_photo_path"),
    UNKNOWN_EVENT("unknown_event"),
    REPEATED_FIELD("repeated_field"),
}
