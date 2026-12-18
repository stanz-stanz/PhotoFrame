package local.photoframe.core.photo.meta

import java.io.ByteArrayOutputStream

/**
 * Builds small JPEG files in code so that each edge case is visible in the
 * test that uses it. The image data is a stub: these readers stop at SOS.
 */
object JpegBuilder {
    const val TYPE_ASCII = 2
    const val TYPE_SHORT = 3
    const val TYPE_LONG = 4

    private const val TAG_ORIENTATION = 0x0112
    private const val TAG_EXIF_IFD = 0x8769
    private const val TAG_DATE_TIME_ORIGINAL = 0x9003
    private const val ENTRY_SIZE = 12
    private const val IFD0_OFFSET = 8

    /** SOI, the given APP1 segments in order, a stub SOS with scan bytes, then EOI. */
    fun jpeg(vararg app1Payloads: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0xFF)
        out.write(0xD8)
        // An APP0 JFIF segment first, as most encoders write, to prove other segments are skipped.
        segment(out, 0xE0, "JFIF\u0000".toByteArray(Charsets.US_ASCII) + byteArrayOf(1, 2, 0, 0, 1, 0, 1, 0, 0))
        for (payload in app1Payloads) segment(out, 0xE1, payload)
        segment(out, 0xDA, byteArrayOf(1, 1, 0, 0, 0x3F, 0))
        out.write(byteArrayOf(0x12, 0x34, 0xFF.toByte(), 0x00, 0x56))
        out.write(0xFF)
        out.write(0xD9)
        return out.toByteArray()
    }

    /** An APP1 Exif payload: `Exif\0\0` followed by [tiff]. */
    fun exifPayload(tiff: ByteArray): ByteArray =
        byteArrayOf('E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0) + tiff

    /** An APP1 XMP payload: the XMP namespace header, a NUL, then [packet] as UTF-8. */
    fun xmpPayload(packet: String): ByteArray =
        "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.US_ASCII) + packet.toByteArray(Charsets.UTF_8)

    /**
     * A TIFF block with IFD0 holding Orientation (when [orientation] is not null)
     * and, when [dateTimeOriginal] is not null, an Exif IFD holding it.
     * [exifIfdOffset] replaces the real Exif IFD pointer to test bad offsets.
     */
    fun tiff(
        bigEndian: Boolean,
        orientation: Int? = null,
        orientationType: Int = TYPE_SHORT,
        dateTimeOriginal: String? = null,
        exifIfdOffset: Long? = null,
    ): ByteArray {
        val w = TiffWriter(bigEndian)
        w.bytes(if (bigEndian) "MM" else "II")
        w.u16(42)
        w.u32(IFD0_OFFSET.toLong())

        val ifd0Count = (if (orientation != null) 1 else 0) + (if (dateTimeOriginal != null) 1 else 0)
        val ifd0Size = 2 + ifd0Count * ENTRY_SIZE + 4
        val exifIfdStart = IFD0_OFFSET + ifd0Size
        val exifIfdSize = 2 + ENTRY_SIZE + 4
        val dateBytes = dateTimeOriginal?.let { it.toByteArray(Charsets.US_ASCII) + 0.toByte() }

        w.u16(ifd0Count)
        if (orientation != null) {
            w.u16(TAG_ORIENTATION)
            w.u16(orientationType)
            w.u32(1)
            if (orientationType == TYPE_SHORT) {
                w.u16(orientation)
                w.u16(0)
            } else {
                w.u32(orientation.toLong())
            }
        }
        if (dateBytes != null) {
            w.u16(TAG_EXIF_IFD)
            w.u16(TYPE_LONG)
            w.u32(1)
            w.u32(exifIfdOffset ?: exifIfdStart.toLong())
        }
        w.u32(0)

        if (dateBytes != null) {
            w.u16(1)
            w.u16(TAG_DATE_TIME_ORIGINAL)
            w.u16(TYPE_ASCII)
            w.u32(dateBytes.size.toLong())
            w.u32((exifIfdStart + exifIfdSize).toLong())
            w.u32(0)
            w.raw(dateBytes)
        }
        return w.toByteArray()
    }

    /**
     * An XMP packet in the shape photo managers write. [subjects] go in `dc:subject`
     * and [hierarchical] in `lr:hierarchicalSubject`. [descriptionAttributes]
     * is inserted verbatim into the `rdf:Description` start tag, and
     * [extraElements] verbatim inside it.
     */
    fun xmpPacket(
        subjects: List<String> = emptyList(),
        hierarchical: List<String> = emptyList(),
        descriptionAttributes: String = "",
        extraElements: String = "",
    ): String {
        val sb = StringBuilder()
        sb.append("<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n")
        sb.append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">\n")
        sb.append(" <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n")
        sb.append("  <rdf:Description rdf:about=\"\"\n")
        sb.append("    xmlns:dc=\"http://purl.org/dc/elements/1.1/\"\n")
        sb.append("    xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\"\n")
        sb.append("    xmlns:photoshop=\"http://ns.adobe.com/photoshop/1.0/\"\n")
        sb.append("    xmlns:lr=\"http://ns.adobe.com/lightroom/1.0/\"\n")
        sb.append("    ").append(descriptionAttributes).append(">\n")
        if (subjects.isNotEmpty()) {
            sb.append("   <dc:subject>\n    <rdf:Bag>\n")
            for (s in subjects) sb.append("     <rdf:li>").append(s).append("</rdf:li>\n")
            sb.append("    </rdf:Bag>\n   </dc:subject>\n")
        }
        if (hierarchical.isNotEmpty()) {
            sb.append("   <lr:hierarchicalSubject>\n    <rdf:Bag>\n")
            for (s in hierarchical) sb.append("     <rdf:li>").append(s).append("</rdf:li>\n")
            sb.append("    </rdf:Bag>\n   </lr:hierarchicalSubject>\n")
        }
        sb.append(extraElements)
        sb.append("  </rdf:Description>\n </rdf:RDF>\n</x:xmpmeta>\n")
        sb.append(" ".repeat(64)).append("\n<?xpacket end=\"w\"?>")
        return sb.toString()
    }

    private fun segment(
        out: ByteArrayOutputStream,
        marker: Int,
        payload: ByteArray,
    ) {
        val length = payload.size + 2
        require(length <= 0xFFFF) { "segment too long" }
        out.write(0xFF)
        out.write(marker)
        out.write(length shr 8)
        out.write(length and 0xFF)
        out.write(payload)
    }

    private class TiffWriter(
        private val bigEndian: Boolean,
    ) {
        private val out = ByteArrayOutputStream()

        fun bytes(ascii: String) = out.write(ascii.toByteArray(Charsets.US_ASCII))

        fun raw(bytes: ByteArray) = out.write(bytes)

        fun u16(value: Int) {
            if (bigEndian) {
                out.write(value shr 8 and 0xFF)
                out.write(value and 0xFF)
            } else {
                out.write(value and 0xFF)
                out.write(value shr 8 and 0xFF)
            }
        }

        fun u32(value: Long) {
            val high = (value shr 16 and 0xFFFF).toInt()
            val low = (value and 0xFFFF).toInt()
            if (bigEndian) {
                u16(high)
                u16(low)
            } else {
                u16(low)
                u16(high)
            }
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }
}
