package local.photoframe.core.photo.meta

import local.photoframe.core.photo.Keywords
import local.photoframe.core.photo.Orientation
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.time.LocalDateTime

/**
 * The metadata of one photo, ready for the index.
 *
 * @property keywords `dc:subject` keywords, normalised with [Keywords.normalizeAll].
 * @property captureDateTime EXIF DateTimeOriginal, else the XMP date, else null.
 * @property orientation EXIF orientation 1..8, sanitised with [Orientation.sanitize].
 * @property warnings reasons to log with the file name; empty when all went well.
 */
data class PhotoMetadata(
    val keywords: Set<String>,
    val captureDateTime: LocalDateTime?,
    val orientation: Int,
    val warnings: List<String>,
)

/**
 * Reads keywords, capture date and orientation from a JPEG (design D4,
 * photo-library spec). Bad content never throws: a truncated, garbage or
 * malformed file gives what could be read plus warnings.
 */
object PhotoMetadataReader {
    /**
     * Reads from [input], which is positioned at the start of the file. Only the
     * segments before the image data are read. [input] is not closed.
     *
     * @throws java.io.IOException only when [input] itself fails, for example
     *   because the card was removed. End of file is not an error.
     */
    fun read(input: InputStream): PhotoMetadata {
        val blocks = JpegSegments.read(input)
        val warnings = ArrayList(blocks.warnings)
        val exif = blocks.exif?.let { ExifReader.read(it) }
        val xmp = blocks.xmp?.let { XmpReader.read(it) }
        xmp?.error?.let { warnings.add(it) }
        return PhotoMetadata(
            keywords = Keywords.normalizeAll(xmp?.keywords.orEmpty()),
            captureDateTime = exif?.dateTimeOriginal ?: xmp?.createDate,
            orientation = Orientation.sanitize(exif?.orientation),
            warnings = warnings,
        )
    }

    /** Reads from the whole file in [bytes]. Never throws. */
    fun read(bytes: ByteArray): PhotoMetadata = read(ByteArrayInputStream(bytes))
}
