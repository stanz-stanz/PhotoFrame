package local.photoframe.core.log

/**
 * Every event name the frame logs (diagnostics spec, "Logged events"). The
 * [Logger] accepts only names listed in [ALL], so a new event must be added
 * here first.
 */
object LogEvents {
    const val APP_START = "app.start"
    const val CARD_MOUNTED = "card.mounted"
    const val CARD_REMOVED = "card.removed"
    const val LIBRARY_INDEXED = "library.indexed"
    const val CONFIG_LOADED = "config.loaded"
    const val CONFIG_REJECTED = "config.rejected"
    const val SETTINGS_SAVED = "settings.saved"
    const val MODE_CHANGED = "mode.changed"
    const val NIGHT_STARTED = "night.started"
    const val NIGHT_ENDED = "night.ended"
    const val PHOTO_UNREADABLE = "photo.unreadable"
    const val KIOSK_STATE = "kiosk.state"
    const val ERROR_UNEXPECTED = "error.unexpected"

    val ALL: Set<String> =
        setOf(
            APP_START,
            CARD_MOUNTED,
            CARD_REMOVED,
            LIBRARY_INDEXED,
            CONFIG_LOADED,
            CONFIG_REJECTED,
            SETTINGS_SAVED,
            MODE_CHANGED,
            NIGHT_STARTED,
            NIGHT_ENDED,
            PHOTO_UNREADABLE,
            KIOSK_STATE,
            ERROR_UNEXPECTED,
        )
}
