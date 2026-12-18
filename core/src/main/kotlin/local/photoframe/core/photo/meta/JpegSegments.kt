package local.photoframe.core.photo.meta

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/** The APP1 payloads found before the image data of one JPEG (design D4). */
internal class JpegMetadataBlocks(
    /** The TIFF block of the first APP1 Exif segment, without the `Exif\0\0` header. */
    val exif: ByteArray?,
    /** The first standard XMP packet, without its namespace header. */
    val xmp: ByteArray?,
    /** Problems met while walking the segments, for the caller to log. */
    val warnings: List<String>,
)

/**
 * Walks the marker segments of a JPEG up to the start of scan (SOS) and keeps
 * the APP1 Exif and APP1 XMP payloads. It never reads the image data.
 *
 * A truncated file or a broken marker ends the walk with a warning; the blocks
 * found up to that point are still returned.
 */
internal object JpegSegments {
    private const val MARKER_PREFIX = 0xFF
    private const val SOI = 0xD8
    private const val EOI = 0xD9
    private const val SOS = 0xDA
    private const val APP1 = 0xE1
    private const val TEM = 0x01
    private const val RST0 = 0xD0
    private const val RST7 = 0xD7
    private const val MIN_SEGMENT_LENGTH = 2

    private val EXIF_HEADER =
        byteArrayOf('E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0)
    private val XMP_HEADER = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.US_ASCII)

    /**
     * Reads the segments from [input]. End of stream counts as truncation and
     * gives a warning; any other I/O error from [input] is passed on, because it
     * says nothing about the file's content.
     */
    fun read(input: InputStream): JpegMetadataBlocks {
        val data = DataInputStream(input)
        val warnings = ArrayList<String>()
        var exif: ByteArray? = null
        var xmp: ByteArray? = null
        try {
            if (data.readUnsignedByte() != MARKER_PREFIX || data.readUnsignedByte() != SOI) {
                warnings.add("not a JPEG: no start-of-image marker")
                return JpegMetadataBlocks(null, null, warnings)
            }
            while (true) {
                val marker = readMarker(data)
                if (marker == null) {
                    warnings.add("corrupt JPEG: expected a segment marker")
                    break
                }
                if (marker == SOS || marker == EOI) break
                if (marker == TEM || marker == SOI || marker in RST0..RST7) continue
                val length = data.readUnsignedShort()
                if (length < MIN_SEGMENT_LENGTH) {
                    warnings.add("corrupt JPEG: segment length $length")
                    break
                }
                val payloadLength = length - MIN_SEGMENT_LENGTH
                if (marker == APP1 && (exif == null || xmp == null)) {
                    val payload = ByteArray(payloadLength)
                    data.readFully(payload)
                    when {
                        exif == null && startsWith(payload, EXIF_HEADER) -> {
                            exif = payload.copyOfRange(EXIF_HEADER.size, payload.size)
                        }

                        xmp == null && startsWith(payload, XMP_HEADER) -> {
                            xmp = payload.copyOfRange(XMP_HEADER.size, payload.size)
                        }
                    }
                } else {
                    skipFully(data, payloadLength)
                }
            }
        } catch (e: EOFException) {
            warnings.add("truncated JPEG: end of file before the image data")
        }
        return JpegMetadataBlocks(exif, xmp, warnings)
    }

    /** Reads one marker, skipping fill bytes; returns null when no 0xFF prefix is found. */
    private fun readMarker(data: DataInputStream): Int? {
        if (data.readUnsignedByte() != MARKER_PREFIX) return null
        var marker = data.readUnsignedByte()
        while (marker == MARKER_PREFIX) marker = data.readUnsignedByte()
        return marker
    }

    private fun skipFully(
        data: DataInputStream,
        count: Int,
    ) {
        var remaining = count
        while (remaining > 0) {
            val skipped = data.skipBytes(remaining)
            if (skipped <= 0) {
                // skipBytes may stop early without reaching the end; one read tells which.
                data.readUnsignedByte()
                remaining -= 1
            } else {
                remaining -= skipped
            }
        }
    }

    private fun startsWith(
        payload: ByteArray,
        header: ByteArray,
    ): Boolean {
        if (payload.size < header.size) return false
        for (i in header.indices) if (payload[i] != header[i]) return false
        return true
    }
}
