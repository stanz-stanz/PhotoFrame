package local.photoframe.core.effects

import local.photoframe.core.config.Effect
import local.photoframe.core.config.Intensity
import local.photoframe.core.json.JsonArray
import local.photoframe.core.json.JsonNumber
import local.photoframe.core.json.JsonObject
import local.photoframe.core.json.JsonParseException
import local.photoframe.core.json.JsonParser
import local.photoframe.core.json.JsonPosition
import local.photoframe.core.json.JsonString
import local.photoframe.core.json.JsonValue

/**
 * Loads and validates `effects.json` (task 9.1, design D9). Every problem is
 * collected, each with its JSON path and position.
 *
 * ```
 * {
 *   "formatVersion": 1,
 *   "effects": {
 *     "snow": {
 *       "low": {
 *         "maxParticles": 40,
 *         "spawnPerSecond": 2.5,
 *         "fallSpeedDpPerSecond": { "min": 30, "max": 70 },
 *         "sizeDp": { "min": 3, "max": 8 },
 *         "driftDpPerSecond": { "min": 5, "max": 25 },
 *         "colors": ["#FFFFFF", "#CCF0F6FF"]
 *       },
 *       "medium": { ... }, "high": { ... }
 *     },
 *     "confetti": { ... same, with "rotationDegreesPerSecond" instead of "driftDpPerSecond" ... }
 *   }
 * }
 * ```
 */
object EffectsLoader {
    const val FORMAT_VERSION = 1
    const val MAX_PARTICLES_LIMIT = 300

    private const val FORMAT_VERSION_FIELD = "formatVersion"
    private const val EFFECTS_FIELD = "effects"
    private const val MAX_PARTICLES = "maxParticles"
    private const val SPAWN_PER_SECOND = "spawnPerSecond"
    private const val FALL_SPEED = "fallSpeedDpPerSecond"
    private const val SIZE = "sizeDp"
    private const val DRIFT = "driftDpPerSecond"
    private const val ROTATION = "rotationDegreesPerSecond"
    private const val COLORS = "colors"
    private const val MIN = "min"
    private const val MAX = "max"

    private val COMMON_FIELDS = listOf(MAX_PARTICLES, SPAWN_PER_SECOND, FALL_SPEED, SIZE, COLORS)

    /** The motion field each effect has besides the common ones. */
    private val MOTION_FIELD = mapOf(Effect.SNOW to DRIFT, Effect.CONFETTI to ROTATION)

    /** Effects with an entry in the file: all but [Effect.NONE]. */
    private val EFFECTS = Effect.entries.filter { it != Effect.NONE }

    /** Parses and validates [text]. */
    fun load(text: String): EffectsLoadResult {
        val root =
            try {
                JsonParser.parse(text)
            } catch (e: JsonParseException) {
                return EffectsLoadResult.Rejected(listOf(EffectsProblem("$", e.position, e.reason)))
            }
        val problems = mutableListOf<EffectsProblem>()
        val settings = Validator(problems).root(root)
        return if (problems.isEmpty() && settings != null) {
            EffectsLoadResult.Loaded(EffectsCatalog(settings))
        } else {
            EffectsLoadResult.Rejected(problems)
        }
    }

    private class Validator(
        private val problems: MutableList<EffectsProblem>,
    ) {
        fun root(value: JsonValue): Map<Effect, Map<Intensity, EffectSettings>>? {
            val obj = objectAt("$", value) ?: return null
            checkFields("$", obj, listOf(FORMAT_VERSION_FIELD, EFFECTS_FIELD))
            val versionPath = "$.$FORMAT_VERSION_FIELD"
            obj[FORMAT_VERSION_FIELD]?.let { version ->
                val number = integerAt(versionPath, version)
                if (number != null && number != FORMAT_VERSION.toLong()) {
                    problem(
                        versionPath,
                        version.position,
                        "unsupported format version $number, expected $FORMAT_VERSION",
                    )
                }
            }
            val effects = obj[EFFECTS_FIELD]?.let { objectAt("$.$EFFECTS_FIELD", it) } ?: return null
            checkFields("$.$EFFECTS_FIELD", effects, EFFECTS.map { it.jsonName })
            val result = LinkedHashMap<Effect, Map<Intensity, EffectSettings>>()
            for (effect in EFFECTS) {
                val path = "$.$EFFECTS_FIELD.${effect.jsonName}"
                val byIntensity = effects[effect.jsonName]?.let { intensities(path, effect, it) }
                if (byIntensity != null) result[effect] = byIntensity
            }
            return if (result.size == EFFECTS.size) result else null
        }

        private fun intensities(
            path: String,
            effect: Effect,
            value: JsonValue,
        ): Map<Intensity, EffectSettings>? {
            val obj = objectAt(path, value) ?: return null
            checkFields(path, obj, Intensity.entries.map { it.jsonName })
            val result = LinkedHashMap<Intensity, EffectSettings>()
            for (intensity in Intensity.entries) {
                val entry = obj[intensity.jsonName] ?: continue
                entry(path + "." + intensity.jsonName, effect, entry)?.let { result[intensity] = it }
            }
            return if (result.size == Intensity.entries.size) result else null
        }

        private fun entry(
            path: String,
            effect: Effect,
            value: JsonValue,
        ): EffectSettings? {
            val obj = objectAt(path, value) ?: return null
            val motionField = MOTION_FIELD.getValue(effect)
            checkFields(path, obj, COMMON_FIELDS + motionField)
            val before = problems.size
            val maxParticles =
                obj[MAX_PARTICLES]?.let { v ->
                    val n = integerAt("$path.$MAX_PARTICLES", v)
                    if (n != null && n < 0) {
                        negative("$path.$MAX_PARTICLES", v)
                    } else if (n != null && n > MAX_PARTICLES_LIMIT) {
                        problem("$path.$MAX_PARTICLES", v.position, "must be at most $MAX_PARTICLES_LIMIT, found $n")
                    }
                    n
                }
            val spawn = obj[SPAWN_PER_SECOND]?.let { nonNegativeAt("$path.$SPAWN_PER_SECOND", it) }
            val fall = obj[FALL_SPEED]?.let { range("$path.$FALL_SPEED", it) }
            val size = obj[SIZE]?.let { range("$path.$SIZE", it) }
            val motion = obj[motionField]?.let { range("$path.$motionField", it) }
            val colors = obj[COLORS]?.let { colors("$path.$COLORS", it) }
            if (problems.size != before ||
                maxParticles == null ||
                spawn == null ||
                fall == null ||
                size == null ||
                motion == null ||
                colors == null
            ) {
                return null
            }
            return EffectSettings(
                maxParticles = maxParticles.toInt(),
                spawnPerSecond = spawn,
                fallSpeedDpPerSecond = fall,
                sizeDp = size,
                driftDpPerSecond = if (effect == Effect.SNOW) motion else null,
                rotationDegreesPerSecond = if (effect == Effect.CONFETTI) motion else null,
                colors = colors,
            )
        }

        private fun range(
            path: String,
            value: JsonValue,
        ): ValueRange? {
            val obj = objectAt(path, value) ?: return null
            checkFields(path, obj, listOf(MIN, MAX))
            val min = obj[MIN]?.let { nonNegativeAt("$path.$MIN", it) }
            val max = obj[MAX]?.let { nonNegativeAt("$path.$MAX", it) }
            if (min == null || max == null) return null
            if (min > max) {
                problem(path, value.position, "min $min is greater than max $max")
                return null
            }
            return ValueRange(min, max)
        }

        private fun colors(
            path: String,
            value: JsonValue,
        ): List<Int>? {
            if (value !is JsonArray) {
                wrongType(path, value, "array")
                return null
            }
            if (value.items.isEmpty()) {
                problem(path, value.position, "must list at least one colour")
                return null
            }
            val result = ArrayList<Int>(value.items.size)
            value.items.forEachIndexed { i, item ->
                val itemPath = "$path[$i]"
                if (item !is JsonString) {
                    wrongType(itemPath, item, "string")
                } else {
                    val color = parseColor(item.value)
                    if (color == null) {
                        problem(itemPath, item.position, "colour \"${item.value}\" is not #RRGGBB or #AARRGGBB")
                    } else {
                        result.add(color)
                    }
                }
            }
            return if (result.size == value.items.size) result else null
        }

        /** Reports every unknown member of [obj] and every missing one of [allowed]. */
        private fun checkFields(
            path: String,
            obj: JsonObject,
            allowed: List<String>,
        ) {
            for (key in obj.members.keys) {
                if (key !in allowed) problem(childPath(path, key), obj.keyPosition(key), "unknown field \"$key\"")
            }
            for (key in allowed) {
                if (obj[key] == null) problem(path, obj.position, "missing field \"$key\"")
            }
        }

        private fun objectAt(
            path: String,
            value: JsonValue,
        ): JsonObject? {
            if (value is JsonObject) return value
            wrongType(path, value, "object")
            return null
        }

        private fun integerAt(
            path: String,
            value: JsonValue,
        ): Long? {
            if (value !is JsonNumber) {
                wrongType(path, value, "integer")
                return null
            }
            val n = value.toLongOrNull()
            if (n == null) problem(path, value.position, "must be an integer, found ${value.text}")
            return n
        }

        private fun nonNegativeAt(
            path: String,
            value: JsonValue,
        ): Float? {
            if (value !is JsonNumber) {
                wrongType(path, value, "number")
                return null
            }
            val d = value.toDouble()
            val f = d.toFloat()
            if (!d.isFinite() || !f.isFinite()) {
                problem(path, value.position, "number ${value.text} is out of range")
                return null
            }
            if (d < 0) {
                negative(path, value)
                return null
            }
            return f
        }

        private fun negative(
            path: String,
            value: JsonValue,
        ) = problem(path, value.position, "must not be negative, found $value")

        private fun wrongType(
            path: String,
            value: JsonValue,
            expected: String,
        ) = problem(path, value.position, "must be $expected, found ${value.typeName}")

        private fun problem(
            path: String,
            position: JsonPosition,
            message: String,
        ) {
            problems.add(EffectsProblem(path, position, message))
        }

        private fun childPath(
            path: String,
            key: String,
        ): String = "$path.$key"
    }

    /** `#RRGGBB` (opaque) or `#AARRGGBB` to an ARGB int, or null. */
    private fun parseColor(text: String): Int? {
        if (text.length != 7 && text.length != 9) return null
        if (text[0] != '#') return null
        val hex = text.substring(1)
        if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val value = hex.toLong(16)
        return if (hex.length == 6) (0xFF000000L or value).toInt() else value.toInt()
    }
}
