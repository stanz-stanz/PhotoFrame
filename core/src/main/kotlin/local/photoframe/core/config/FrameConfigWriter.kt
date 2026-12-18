package local.photoframe.core.config

import local.photoframe.core.json.Json
import local.photoframe.core.json.JsonValue
import local.photoframe.core.json.JsonWriter
import java.time.LocalTime
import java.time.MonthDay

/**
 * Writes a [FrameConfig] as a version 1 `frame.json` (design D15), so the
 * settings panel saves in the same format the validator reads. Optional
 * fields that are absent (no night, no caption, no filter) are left out.
 */
object FrameConfigWriter {
    fun write(config: FrameConfig): String {
        val root =
            linkedMapOf<String, JsonValue>(
                "schemaVersion" to Json.num(FrameConfig.SCHEMA_VERSION.toLong()),
                "intervalSeconds" to Json.num(config.intervalSeconds.toLong()),
            )
        config.night?.let { root["night"] = Json.obj("start" to time(it.start), "end" to time(it.end)) }
        root["captionStyle"] =
            Json.obj(
                "backgroundOpacity" to Json.num(config.captionStyle.backgroundOpacity.toLong()),
                "font" to Json.str(config.captionStyle.font.jsonName),
                "textSize" to Json.num(config.captionStyle.textSize.toLong()),
            )
        root["modes"] = Json.arr(config.modes.sortedBy { it.order }.map(::mode))
        return JsonWriter.write(Json.obj(*root.toList().toTypedArray()))
    }

    private fun mode(mode: ModeDefinition): JsonValue {
        val members = linkedMapOf<String, JsonValue>("name" to Json.str(mode.name))
        when (val rule = mode.rule) {
            is DateRule.SingleDate -> members["date"] = day(rule.date)
            is DateRule.DateRange -> members["range"] = range(rule)
        }
        members["effect"] = Json.str(mode.effect.jsonName)
        members["intensity"] = Json.str(mode.intensity.jsonName)
        mode.caption?.let { members["caption"] = Json.str(it) }
        members["priority"] = Json.num(mode.priority.toLong())
        mode.filter?.let { filter ->
            members["filter"] =
                Json.obj(
                    "keywords" to Json.arr(filter.keywords.map(Json::str)),
                    "captureRanges" to Json.arr(filter.captureRanges.map(::range)),
                )
        }
        return Json.obj(*members.toList().toTypedArray())
    }

    private fun range(range: DateRule.DateRange) = Json.obj("from" to day(range.from), "to" to day(range.to))

    private fun day(day: MonthDay) = Json.str(twoDigits(day.monthValue, "-", day.dayOfMonth))

    private fun time(time: LocalTime) = Json.str(twoDigits(time.hour, ":", time.minute))

    private fun twoDigits(
        a: Int,
        separator: String,
        b: Int,
    ) = a.toString().padStart(2, '0') + separator + b.toString().padStart(2, '0')
}
