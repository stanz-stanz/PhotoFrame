package local.photoframe.core.photo.meta

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

/** The two EXIF tags the frame uses; a null field is missing or invalid. */
class ExifData(
    val orientation: Int?,
    val dateTimeOriginal: LocalDateTime?,
)

/**
 * A minimal TIFF IFD reader (design D4). It reads Orientation (0x0112) from
 * IFD0 and DateTimeOriginal (0x9003) from the Exif sub-IFD (pointer 0x8769).
 *
 * Every offset is bounds-checked against the block. A bad offset or a wrong
 * type makes that tag missing; this reader never throws on bad input.
 */
object ExifReader {
    private const val TAG_ORIENTATION = 0x0112
    private const val TAG_EXIF_IFD = 0x8769
    private const val TAG_DATE_TIME_ORIGINAL = 0x9003

    private const val TYPE_ASCII = 2
    private const val TYPE_SHORT = 3
    private const val TYPE_LONG = 4
    private const val TYPE_IFD = 13

    private const val HEADER_SIZE = 8
    private const val TIFF_MAGIC = 42
    private const val ENTRY_SIZE = 12
    private const val INLINE_VALUE_SIZE = 4

    private val EXIF_DATE: DateTimeFormatter =
        DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT)

    fun read(tiff: ByteArray): ExifData {
        val reader = Tiff.open(tiff) ?: return ExifData(null, null)
        val ifd0 = reader.u32(4) ?: return ExifData(null, null)
        val orientationEntry = reader.findEntry(ifd0, TAG_ORIENTATION)
        val orientation = orientationEntry?.let { reader.integerValue(it) }
        val exifIfd = reader.findEntry(ifd0, TAG_EXIF_IFD)?.let { reader.offsetValue(it) }
        val date =
            exifIfd
                ?.let { reader.findEntry(it, TAG_DATE_TIME_ORIGINAL) }
                ?.let { reader.asciiValue(it) }
                ?.let { parseExifDate(it) }
        return ExifData(orientation, date)
    }

    /** Parses `YYYY:MM:DD HH:MM:SS`; returns null for blank or impossible dates such as all zeros. */
    fun parseExifDate(text: String): LocalDateTime? =
        try {
            LocalDateTime.parse(text.trim(), EXIF_DATE)
        } catch (e: DateTimeParseException) {
            null
        }

    /** One 12-byte IFD entry; [valueOffset] is where its 4-byte value field starts. */
    private class Entry(
        val type: Int,
        val count: Long,
        val valueOffset: Int,
    )

    private class Tiff(
        private val bytes: ByteArray,
        private val bigEndian: Boolean,
    ) {
        companion object {
            fun open(bytes: ByteArray): Tiff? {
                if (bytes.size < HEADER_SIZE) return null
                val order = bytes[0].toInt() and 0xFF
                if (order != (bytes[1].toInt() and 0xFF)) return null
                val reader =
                    when (order) {
                        'I'.code -> Tiff(bytes, bigEndian = false)
                        'M'.code -> Tiff(bytes, bigEndian = true)
                        else -> return null
                    }
                return if (reader.u16(2) == TIFF_MAGIC) reader else null
            }
        }

        fun u16(offset: Int): Int? {
            if (offset < 0 || offset > bytes.size - 2) return null
            val a = bytes[offset].toInt() and 0xFF
            val b = bytes[offset + 1].toInt() and 0xFF
            return if (bigEndian) (a shl 8) or b else (b shl 8) or a
        }

        fun u32(offset: Int): Long? {
            val high = u16(if (bigEndian) offset else offset + 2) ?: return null
            val low = u16(if (bigEndian) offset + 2 else offset) ?: return null
            return (high.toLong() shl 16) or low.toLong()
        }

        /** Finds [tag] in the IFD at [ifdOffset]; null when the IFD or the tag is missing. */
        fun findEntry(
            ifdOffset: Long,
            tag: Int,
        ): Entry? {
            if (ifdOffset < HEADER_SIZE || ifdOffset > bytes.size) return null
            val start = ifdOffset.toInt()
            val count = u16(start) ?: return null
            val entriesEnd = start.toLong() + 2 + count.toLong() * ENTRY_SIZE
            if (entriesEnd > bytes.size) return null
            for (i in 0 until count) {
                val entry = start + 2 + i * ENTRY_SIZE
                if (u16(entry) == tag) {
                    val type = u16(entry + 2) ?: return null
                    val valueCount = u32(entry + 4) ?: return null
                    return Entry(type, valueCount, entry + 8)
                }
            }
            return null
        }

        /** A single SHORT or LONG value. */
        fun integerValue(entry: Entry): Int? {
            if (entry.count != 1L) return null
            return when (entry.type) {
                TYPE_SHORT -> u16(entry.valueOffset)
                TYPE_LONG -> u32(entry.valueOffset)?.takeIf { it <= Int.MAX_VALUE }?.toInt()
                else -> null
            }
        }

        /** An offset to a sub-IFD, stored as LONG or IFD. */
        fun offsetValue(entry: Entry): Long? {
            if (entry.count != 1L || (entry.type != TYPE_LONG && entry.type != TYPE_IFD)) return null
            return u32(entry.valueOffset)
        }

        /** An ASCII value, cut at its first NUL. */
        fun asciiValue(entry: Entry): String? {
            if (entry.type != TYPE_ASCII || entry.count < 1) return null
            val start: Long =
                if (entry.count <=
                    INLINE_VALUE_SIZE
                ) {
                    entry.valueOffset.toLong()
                } else {
                    u32(entry.valueOffset) ?: return null
                }
            if (start < 0 || start + entry.count > bytes.size) return null
            val from = start.toInt()
            var end = from
            val limit = from + entry.count.toInt()
            while (end < limit && bytes[end].toInt() != 0) end++
            return String(bytes, from, end - from, Charsets.US_ASCII)
        }
    }
}
