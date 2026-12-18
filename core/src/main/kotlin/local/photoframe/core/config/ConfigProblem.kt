package local.photoframe.core.config

import local.photoframe.core.json.JsonPosition

/**
 * One reason a `frame.json` was rejected (frame-config spec, "Validation").
 *
 * @property path JSON path of the offending value, such as `$.modes[1].date`.
 *   A missing field is named by the path it should have had.
 * @property position line and column in the file. For a missing field this is
 *   the position of the object that should contain it.
 * @property message plain-English description, naming the field or value.
 */
data class ConfigProblem(
    val path: String,
    val position: JsonPosition,
    val message: String,
) {
    /** One line for the maintenance screen and the log. */
    override fun toString(): String = "$path ($position): $message"
}
