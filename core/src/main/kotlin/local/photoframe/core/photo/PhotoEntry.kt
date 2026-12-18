package local.photoframe.core.photo

import java.time.LocalDateTime

/**
 * One indexed photo (design D6). Shared by the metadata reader, the index,
 * photo selection and the slideshow.
 *
 * @property relativePath path below `PhotoFrame/photos`, using `/` separators.
 * @property keywords keywords already normalised with [Keywords.normalize].
 * @property captureDateTime local capture date-time, or null when unknown.
 * @property orientation EXIF orientation 1..8; 1 when missing or invalid.
 */
data class PhotoEntry(
    val relativePath: String,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    val keywords: Set<String>,
    val captureDateTime: LocalDateTime?,
    val orientation: Int = Orientation.NORMAL,
)

/** EXIF orientation values (TIFF tag 0x0112). */
object Orientation {
    const val NORMAL = 1
    const val MAX = 8

    /** Returns [value] when it is a valid EXIF orientation, otherwise [NORMAL]. */
    fun sanitize(value: Int?): Int = if (value != null && value in NORMAL..MAX) value else NORMAL
}
