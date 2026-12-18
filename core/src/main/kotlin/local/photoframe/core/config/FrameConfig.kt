package local.photoframe.core.config

import java.time.LocalTime
import java.time.MonthDay

/**
 * The validated contents of `PhotoFrame/frame.json`, schema version 1
 * (frame-config spec). Field names in the file are given on each property.
 *
 * Example file:
 * ```
 * {
 *   "schemaVersion": 1,
 *   "intervalSeconds": 30,
 *   "night": { "start": "23:00", "end": "07:00" },
 *   "captionStyle": { "backgroundOpacity": 30, "font": "serif", "textSize": 40 },
 *   "modes": [
 *     {
 *       "name": "Sam birthday",
 *       "date": "03-14",
 *       "effect": "confetti",
 *       "intensity": "high",
 *       "caption": "Happy birthday, Sam",
 *       "priority": 20,
 *       "filter": { "keywords": ["Sam"] }
 *     },
 *     {
 *       "name": "Christmas",
 *       "range": { "from": "12-01", "to": "12-26" },
 *       "effect": "snow",
 *       "priority": 10,
 *       "filter": {
 *         "keywords": ["Christmas"],
 *         "captureRanges": [{ "from": "12-01", "to": "12-31" }]
 *       }
 *     }
 *   ]
 * }
 * ```
 */
data class FrameConfig(
    /** `intervalSeconds`: seconds each photo is shown, [MIN_INTERVAL_SECONDS]..[MAX_INTERVAL_SECONDS]. */
    val intervalSeconds: Int = DEFAULT_INTERVAL_SECONDS,
    /** `night`: when the screen is off; null means the screen stays on. */
    val night: NightPeriod? = null,
    /** `modes`: in file order, which breaks priority ties. */
    val modes: List<ModeDefinition> = emptyList(),
    /** `captionStyle`: how every mode's caption looks. */
    val captionStyle: CaptionStyle = CaptionStyle(),
) {
    companion object {
        const val SCHEMA_VERSION = 1
        const val DEFAULT_INTERVAL_SECONDS = 30
        const val MIN_INTERVAL_SECONDS = 5
        const val MAX_INTERVAL_SECONDS = 3600

        /** Settings used when `frame.json` is missing or rejected. */
        val DEFAULTS = FrameConfig()
    }
}

/**
 * `night`: `start` and `end` as `HH:mm`, local time. The period may continue
 * past midnight (start later than end). Start equal to end is rejected.
 */
data class NightPeriod(
    val start: LocalTime,
    val end: LocalTime,
)

/** `captionStyle`: the look of the caption, the same for every mode. */
data class CaptionStyle(
    /** `backgroundOpacity`: the dark band behind the text, in percent, 0 (none) to 100 (solid). */
    val backgroundOpacity: Int = DEFAULT_BACKGROUND_OPACITY,
    /** `font`: one of [CaptionFont]. */
    val font: CaptionFont = CaptionFont.SANS,
    /** `textSize`: in sp (Android's scaled pixels), [MIN_TEXT_SIZE]..[MAX_TEXT_SIZE]. */
    val textSize: Int = DEFAULT_TEXT_SIZE,
) {
    companion object {
        const val DEFAULT_BACKGROUND_OPACITY = 60
        const val MAX_BACKGROUND_OPACITY = 100
        const val DEFAULT_TEXT_SIZE = 34
        const val MIN_TEXT_SIZE = 16
        const val MAX_TEXT_SIZE = 72
    }
}

/** `font` values: font families every Android 8.1 device has. */
enum class CaptionFont(
    val jsonName: String,
) {
    SANS("sans"),
    LIGHT("light"),
    CONDENSED("condensed"),
    SERIF("serif"),
    MONO("mono"),
    CASUAL("casual"),
    CURSIVE("cursive"),
    ;

    companion object {
        fun fromJsonName(name: String): CaptionFont? = entries.firstOrNull { it.jsonName == name }
    }
}

/** One entry of `modes` (modes spec). */
data class ModeDefinition(
    /** `name`: shown on the maintenance screen and in logs. Unique in the file. */
    val name: String,
    /** Exactly one of `date` or `range`. */
    val rule: DateRule,
    /** `effect`: `snow`, `confetti` or `none`. */
    val effect: Effect,
    /** `intensity`: `low`, `medium` or `high`; defaults to `medium`. */
    val intensity: Intensity = Intensity.MEDIUM,
    /** `caption`: optional text shown while the mode is active. */
    val caption: String? = null,
    /** `priority`: higher wins; defaults to 0. */
    val priority: Int = 0,
    /** `filter`: optional photo filter; null means all photos. */
    val filter: PhotoFilter? = null,
    /** Position of the mode in the file, from 0. Breaks priority ties. */
    val order: Int = 0,
)

/** When a mode applies. Dates are `MM-DD` and recur every year. */
sealed class DateRule {
    /** `date`: one day. `02-29` applies on 28 February in common years. */
    data class SingleDate(
        val date: MonthDay,
    ) : DateRule()

    /** `range`: `from` and `to`, both inclusive; may continue past 31 December. */
    data class DateRange(
        val from: MonthDay,
        val to: MonthDay,
    ) : DateRule()
}

/** `filter`: a photo matches if it has any keyword or its capture date is in any range. */
data class PhotoFilter(
    /** `keywords`: normalised with `Keywords.normalize`. */
    val keywords: Set<String> = emptySet(),
    /** `captureRanges`: each `{ "from": "MM-DD", "to": "MM-DD" }`, inclusive, may wrap the year. */
    val captureRanges: List<DateRule.DateRange> = emptyList(),
) {
    val isEmpty: Boolean get() = keywords.isEmpty() && captureRanges.isEmpty()
}

/** `effect` values. */
enum class Effect(
    val jsonName: String,
) {
    SNOW("snow"),
    CONFETTI("confetti"),
    NONE("none"),
    ;

    companion object {
        fun fromJsonName(name: String): Effect? = entries.firstOrNull { it.jsonName == name }
    }
}

/** `intensity` values (overlay-effects spec). */
enum class Intensity(
    val jsonName: String,
) {
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high"),
    ;

    companion object {
        fun fromJsonName(name: String): Intensity? = entries.firstOrNull { it.jsonName == name }
    }
}
