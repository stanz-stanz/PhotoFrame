package local.photoframe.core.config

import local.photoframe.core.json.JsonArray
import local.photoframe.core.json.JsonNumber
import local.photoframe.core.json.JsonObject
import local.photoframe.core.json.JsonParseException
import local.photoframe.core.json.JsonParser
import local.photoframe.core.json.JsonPosition
import local.photoframe.core.json.JsonString
import local.photoframe.core.json.JsonStrings
import local.photoframe.core.json.JsonValue
import local.photoframe.core.photo.Keywords
import java.math.BigDecimal
import java.time.DateTimeException
import java.time.LocalTime
import java.time.MonthDay

/**
 * The outcome of validating one `frame.json` text.
 *
 * @property config the configuration, or null when [problems] is not empty.
 * @property problems every problem found, ordered by position in the file.
 */
data class ConfigValidation(
    val config: FrameConfig?,
    val problems: List<ConfigProblem>,
) {
    val isValid: Boolean get() = config != null
}

/**
 * Validates `frame.json` text against schema version 1 (frame-config spec,
 * "Validation"; `config/frame.schema.json` describes the same rules).
 *
 * It reports every problem it finds rather than stopping at the first, each
 * with a JSON path and the line and column from the parser. A value with the
 * wrong type is reported once and not looked into further. A member named
 * `$comment` is allowed in every object and ignored.
 */
object FrameConfigValidator {
    const val COMMENT_KEY = "\$comment"

    private val ROOT_KEYS = setOf("schemaVersion", "intervalSeconds", "night", "captionStyle", "modes", COMMENT_KEY)
    private val CAPTION_STYLE_KEYS = setOf("backgroundOpacity", "font", "textSize", COMMENT_KEY)
    private val NIGHT_KEYS = setOf("start", "end", COMMENT_KEY)
    private val MODE_KEYS =
        setOf("name", "date", "range", "effect", "intensity", "caption", "priority", "filter", COMMENT_KEY)
    private val RANGE_KEYS = setOf("from", "to", COMMENT_KEY)
    private val FILTER_KEYS = setOf("keywords", "captureRanges", COMMENT_KEY)
    private val IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")

    /** Parses and validates [text]. */
    fun validate(text: String): ConfigValidation {
        val root =
            try {
                JsonParser.parse(text)
            } catch (e: JsonParseException) {
                val problem = ConfigProblem("$", e.position, "not valid JSON: ${e.reason}")
                return ConfigValidation(null, listOf(problem))
            }
        val run = Run()
        val config = run.root(root)
        val problems = run.problems.sortedWith(compareBy({ it.position.line }, { it.position.column }))
        return if (problems.isEmpty() && config != null) {
            ConfigValidation(config, emptyList())
        } else {
            ConfigValidation(null, problems)
        }
    }

    /** Appends a member name to a JSON path, quoting it when it isn't a plain identifier. */
    private fun child(
        path: String,
        key: String,
    ): String = if (IDENTIFIER.matches(key)) "$path.$key" else "$path[${JsonStrings.quote(key)}]"

    /** One validation pass; collects problems as it walks the tree. */
    private class Run {
        val problems = ArrayList<ConfigProblem>()

        private fun report(
            path: String,
            position: JsonPosition,
            message: String,
        ) {
            problems.add(ConfigProblem(path, position, message))
        }

        private fun wrongType(
            path: String,
            value: JsonValue,
            expected: String,
        ) = report(path, value.position, "must be $expected, not ${article(value.typeName)}")

        private fun article(typeName: String): String =
            if (typeName == "null") {
                typeName
            } else if (typeName[0] in "aeiou") {
                "an $typeName"
            } else {
                "a $typeName"
            }

        /** Returns [value] as an object, or reports a type problem. Also reports unknown members. */
        private fun obj(
            path: String,
            value: JsonValue,
            allowed: Set<String>,
        ): JsonObject? {
            if (value !is JsonObject) {
                wrongType(path, value, "an object")
                return null
            }
            for (key in value.members.keys) {
                if (key !in allowed) report(child(path, key), value.keyPosition(key), "unknown field \"$key\"")
            }
            return value
        }

        private fun missing(
            parentPath: String,
            parent: JsonObject,
            key: String,
        ) = report(child(parentPath, key), parent.position, "missing required field \"$key\"")

        private fun string(
            path: String,
            value: JsonValue,
        ): JsonString? {
            if (value is JsonString) return value
            wrongType(path, value, "a string")
            return null
        }

        /**
         * Returns an integer in [min]..[max], or reports a problem. Any number
         * with an integral value counts, however it is written (`30`, `30.0`,
         * `3e1`), as in JSON Schema (decision D-013).
         */
        private fun integer(
            path: String,
            value: JsonValue,
            min: Long,
            max: Long,
        ): Long? {
            if (value !is JsonNumber) {
                wrongType(path, value, "an integer")
                return null
            }
            val n = decimal(value)
            if (n != null && !isIntegral(n)) {
                wrongType(path, value, "an integer")
                return null
            }
            if (n == null || n < BigDecimal.valueOf(min) || n > BigDecimal.valueOf(max)) {
                report(path, value.position, "must be from $min to $max, not ${value.text}")
                return null
            }
            return n.longValueExact()
        }

        /** The exact value of [number], or null when its exponent is too large to represent. */
        private fun decimal(number: JsonNumber): BigDecimal? =
            try {
                BigDecimal(number.text)
            } catch (e: NumberFormatException) {
                null
            }

        // Zero is checked first: on JDK 8, stripTrailingZeros() leaves 0.0 with scale 1.
        private fun isIntegral(n: BigDecimal): Boolean = n.signum() == 0 || n.stripTrailingZeros().scale() <= 0

        fun root(value: JsonValue): FrameConfig? {
            val root = obj("$", value, ROOT_KEYS) ?: return null
            schemaVersion(root)
            val interval =
                root["intervalSeconds"]?.let {
                    integer(
                        "$.intervalSeconds",
                        it,
                        FrameConfig.MIN_INTERVAL_SECONDS.toLong(),
                        FrameConfig.MAX_INTERVAL_SECONDS.toLong(),
                    )
                }
            val night = root["night"]?.let { night("$.night", it) }
            val captionStyle = root["captionStyle"]?.let { captionStyle("$.captionStyle", it) }
            val modes = root["modes"]?.let { modes("$.modes", it) } ?: emptyList()
            if (problems.isNotEmpty()) return null
            return FrameConfig(
                intervalSeconds = interval?.toInt() ?: FrameConfig.DEFAULT_INTERVAL_SECONDS,
                night = night,
                modes = modes,
                captionStyle = captionStyle ?: CaptionStyle(),
            )
        }

        private fun captionStyle(
            path: String,
            value: JsonValue,
        ): CaptionStyle? {
            val style = obj(path, value, CAPTION_STYLE_KEYS) ?: return null
            val opacity =
                style["backgroundOpacity"]?.let {
                    integer(child(path, "backgroundOpacity"), it, 0, CaptionStyle.MAX_BACKGROUND_OPACITY.toLong())
                }
            val font =
                style["font"]?.let { value ->
                    val text = string(child(path, "font"), value) ?: return@let null
                    CaptionFont.fromJsonName(text.value).also {
                        if (it == null) {
                            val names = CaptionFont.entries.joinToString(", ") { font -> font.jsonName }
                            report(child(path, "font"), text.position, "must be one of $names, not \"${text.value}\"")
                        }
                    }
                }
            val size =
                style["textSize"]?.let {
                    integer(
                        child(path, "textSize"),
                        it,
                        CaptionStyle.MIN_TEXT_SIZE.toLong(),
                        CaptionStyle.MAX_TEXT_SIZE.toLong(),
                    )
                }
            return CaptionStyle(
                backgroundOpacity = opacity?.toInt() ?: CaptionStyle.DEFAULT_BACKGROUND_OPACITY,
                font = font ?: CaptionFont.SANS,
                textSize = size?.toInt() ?: CaptionStyle.DEFAULT_TEXT_SIZE,
            )
        }

        private fun schemaVersion(root: JsonObject) {
            val value = root["schemaVersion"]
            if (value == null) {
                missing("$", root, "schemaVersion")
                return
            }
            val n = (value as? JsonNumber)?.let { decimal(it) }
            if (value !is JsonNumber || (n != null && !isIntegral(n))) {
                wrongType("$.schemaVersion", value, "the integer ${FrameConfig.SCHEMA_VERSION}")
                return
            }
            if (n == null || n.compareTo(BigDecimal.valueOf(FrameConfig.SCHEMA_VERSION.toLong())) != 0) {
                report(
                    "$.schemaVersion",
                    value.position,
                    "unsupported schemaVersion ${value.text}; this app reads version ${FrameConfig.SCHEMA_VERSION}",
                )
            }
        }

        private fun night(
            path: String,
            value: JsonValue,
        ): NightPeriod? {
            val night = obj(path, value, NIGHT_KEYS) ?: return null
            val start = requiredTime(path, night, "start")
            val end = requiredTime(path, night, "end")
            if (start == null || end == null) return null
            if (start == end) {
                report(path, night.position, "start and end must differ")
                return null
            }
            return NightPeriod(start, end)
        }

        private fun requiredTime(
            parentPath: String,
            parent: JsonObject,
            key: String,
        ): LocalTime? {
            val path = child(parentPath, key)
            val value = parent[key]
            if (value == null) {
                missing(parentPath, parent, key)
                return null
            }
            val text = string(path, value) ?: return null
            val time = parseTime(text.value)
            if (time ==
                null
            ) {
                report(path, text.position, "must be a time HH:mm from 00:00 to 23:59, not \"${text.value}\"")
            }
            return time
        }

        private fun modes(
            path: String,
            value: JsonValue,
        ): List<ModeDefinition>? {
            if (value !is JsonArray) {
                wrongType(path, value, "an array")
                return null
            }
            val firstNamePath = HashMap<String, String>()
            val result = ArrayList<ModeDefinition>()
            value.items.forEachIndexed { index, item ->
                val mode = mode("$path[$index]", item, index, firstNamePath)
                if (mode != null) result.add(mode)
            }
            return result
        }

        private fun mode(
            path: String,
            value: JsonValue,
            index: Int,
            firstNamePath: MutableMap<String, String>,
        ): ModeDefinition? {
            val mode = obj(path, value, MODE_KEYS) ?: return null
            val name = modeName(path, mode, firstNamePath)
            val rule = dateRule(path, mode)
            val effect = effect(path, mode)
            val intensity =
                mode["intensity"]?.let { v ->
                    enumValue(child(path, "intensity"), v, Intensity.entries.map { it.jsonName }) {
                        Intensity.fromJsonName(it)
                    }
                }
            val caption = mode["caption"]?.let { caption(child(path, "caption"), it) }
            val priority =
                mode["priority"]?.let {
                    integer(child(path, "priority"), it, Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
                }
            val filter = mode["filter"]?.let { filter(child(path, "filter"), it) }
            if (name == null || rule == null || effect == null) return null
            return ModeDefinition(
                name = name,
                rule = rule,
                effect = effect,
                intensity = intensity ?: Intensity.MEDIUM,
                caption = caption,
                priority = priority?.toInt() ?: 0,
                filter = filter,
                order = index,
            )
        }

        private fun modeName(
            path: String,
            mode: JsonObject,
            firstNamePath: MutableMap<String, String>,
        ): String? {
            val value = mode["name"]
            if (value == null) {
                missing(path, mode, "name")
                return null
            }
            val namePath = child(path, "name")
            val text = string(namePath, value) ?: return null
            if (text.value.isBlank()) {
                report(namePath, text.position, "must not be blank")
                return null
            }
            val first = firstNamePath[text.value]
            if (first != null) {
                report(namePath, text.position, "duplicate mode name \"${text.value}\", already used at $first")
                return null
            }
            firstNamePath[text.value] = namePath
            return text.value
        }

        /** Exactly one of `date` and `range`, decided by which keys are present. */
        private fun dateRule(
            path: String,
            mode: JsonObject,
        ): DateRule? {
            val date = mode["date"]
            val range = mode["range"]
            if (date == null && range == null) {
                report(path, mode.position, "needs either \"date\" or \"range\"")
                return null
            }
            if (date != null && range != null) {
                report(path, mode.position, "has both \"date\" and \"range\"; use one")
            }
            val single = date?.let { monthDay(child(path, "date"), it) }?.let { DateRule.SingleDate(it) }
            val ranged = range?.let { range(child(path, "range"), it) }
            return if (date != null && range != null) null else single ?: ranged
        }

        private fun range(
            path: String,
            value: JsonValue,
        ): DateRule.DateRange? {
            val range = obj(path, value, RANGE_KEYS) ?: return null
            val from = requiredMonthDay(path, range, "from")
            val to = requiredMonthDay(path, range, "to")
            if (from == null || to == null) return null
            return DateRule.DateRange(from, to)
        }

        private fun requiredMonthDay(
            parentPath: String,
            parent: JsonObject,
            key: String,
        ): MonthDay? {
            val value = parent[key]
            if (value == null) {
                missing(parentPath, parent, key)
                return null
            }
            return monthDay(child(parentPath, key), value)
        }

        private fun monthDay(
            path: String,
            value: JsonValue,
        ): MonthDay? {
            val text = string(path, value) ?: return null
            val parsed = parseMonthDay(text.value)
            if (parsed == null) report(path, text.position, "must be a date MM-DD, not \"${text.value}\"")
            return parsed
        }

        private fun effect(
            path: String,
            mode: JsonObject,
        ): Effect? {
            val value = mode["effect"]
            if (value == null) {
                missing(path, mode, "effect")
                return null
            }
            return enumValue(child(path, "effect"), value, Effect.entries.map { it.jsonName }) {
                Effect.fromJsonName(it)
            }
        }

        private fun <T> enumValue(
            path: String,
            value: JsonValue,
            names: List<String>,
            lookup: (String) -> T?,
        ): T? {
            val text = string(path, value) ?: return null
            val result = lookup(text.value)
            if (result == null) {
                val allowed = names.joinToString(", ") { "\"$it\"" }
                report(path, text.position, "unknown value \"${text.value}\"; use one of $allowed")
            }
            return result
        }

        private fun caption(
            path: String,
            value: JsonValue,
        ): String? {
            val text = string(path, value) ?: return null
            if (text.value.isBlank()) {
                report(path, text.position, "must not be blank; leave the field out for no caption")
                return null
            }
            return text.value
        }

        private fun filter(
            path: String,
            value: JsonValue,
        ): PhotoFilter? {
            val filter = obj(path, value, FILTER_KEYS) ?: return null
            val keywords = filter["keywords"]?.let { keywords(child(path, "keywords"), it) }
            val ranges = filter["captureRanges"]?.let { captureRanges(child(path, "captureRanges"), it) }
            return PhotoFilter(keywords ?: emptySet(), ranges ?: emptyList())
        }

        private fun keywords(
            path: String,
            value: JsonValue,
        ): Set<String>? {
            if (value !is JsonArray) {
                wrongType(path, value, "an array")
                return null
            }
            val result = LinkedHashSet<String>()
            value.items.forEachIndexed { index, item ->
                val itemPath = "$path[$index]"
                val text = string(itemPath, item)
                if (text != null) {
                    val normalized = Keywords.normalize(text.value)
                    if (normalized == null) {
                        report(itemPath, text.position, "must not be blank")
                    } else {
                        result.add(normalized)
                    }
                }
            }
            return result
        }

        private fun captureRanges(
            path: String,
            value: JsonValue,
        ): List<DateRule.DateRange>? {
            if (value !is JsonArray) {
                wrongType(path, value, "an array")
                return null
            }
            return value.items.mapIndexedNotNull { index, item -> range("$path[$index]", item) }
        }
    }

    /** Strict `HH:mm`, 00:00 to 23:59, ASCII digits only. */
    private fun parseTime(text: String): LocalTime? {
        if (text.length != 5 || text[2] != ':') return null
        val hour = twoDigits(text, 0) ?: return null
        val minute = twoDigits(text, 3) ?: return null
        if (hour > 23 || minute > 59) return null
        return LocalTime.of(hour, minute)
    }

    /** Strict `MM-DD`, ASCII digits only. `02-29` is valid; `02-30` is not. */
    private fun parseMonthDay(text: String): MonthDay? {
        if (text.length != 5 || text[2] != '-') return null
        val month = twoDigits(text, 0) ?: return null
        val day = twoDigits(text, 3) ?: return null
        return try {
            MonthDay.of(month, day)
        } catch (e: DateTimeException) {
            null
        }
    }

    private fun twoDigits(
        text: String,
        at: Int,
    ): Int? {
        val a = text[at]
        val b = text[at + 1]
        if (a !in '0'..'9' || b !in '0'..'9') return null
        return (a - '0') * 10 + (b - '0')
    }
}
