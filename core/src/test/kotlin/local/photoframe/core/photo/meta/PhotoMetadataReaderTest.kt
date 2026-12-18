package local.photoframe.core.photo.meta

import local.photoframe.core.photo.Keywords
import local.photoframe.core.photo.Orientation
import local.photoframe.core.photo.meta.JpegBuilder.exifPayload
import local.photoframe.core.photo.meta.JpegBuilder.jpeg
import local.photoframe.core.photo.meta.JpegBuilder.tiff
import local.photoframe.core.photo.meta.JpegBuilder.xmpPacket
import local.photoframe.core.photo.meta.JpegBuilder.xmpPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class PhotoMetadataReaderTest {
    private val christmasEve = LocalDateTime.of(2019, 12, 24, 18, 30, 0)

    private fun read(bytes: ByteArray) = PhotoMetadataReader.read(bytes)

    // --- keywords ---

    @Test
    fun personKeywordFromDcSubjectIsNormalised() {
        val meta = read(jpeg(xmpPayload(xmpPacket(subjects = listOf("Sam", " Beach ")))))
        assertEquals(setOf("sam", "beach"), meta.keywords)
        assertTrue(meta.warnings.isEmpty())
    }

    @Test
    fun hierarchicalSubjectIsIgnored() {
        val packet =
            xmpPacket(
                subjects = listOf("Sam", "Family"),
                hierarchical = listOf("People|Sam", "Places|Lisbon"),
            )
        val meta = read(jpeg(xmpPayload(packet)))
        assertEquals(setOf("sam", "family"), meta.keywords)
    }

    @Test
    fun decomposedAccentMatchesComposedFilter() {
        val decomposed = "Jose\u0301"
        val meta = read(jpeg(xmpPayload(xmpPacket(subjects = listOf(decomposed)))))
        assertEquals(setOf(Keywords.normalize("Jos\u00e9")), meta.keywords)
    }

    @Test
    fun xmlEntitiesInKeywordsAreDecoded() {
        val meta = read(jpeg(xmpPayload(xmpPacket(subjects = listOf("Tom &amp; Jerry")))))
        assertEquals(setOf("tom & jerry"), meta.keywords)
    }

    @Test
    fun noXmpGivesNoKeywordsAndNoWarning() {
        val meta = read(jpeg(exifPayload(tiff(bigEndian = false, orientation = 1))))
        assertTrue(meta.keywords.isEmpty())
        assertTrue(meta.warnings.isEmpty())
    }

    @Test
    fun malformedXmpGivesNoKeywordsAndAWarning() {
        val broken = xmpPacket(subjects = listOf("Sam")).replace("</rdf:Bag>", "</rdf:Bagg>")
        val meta =
            read(
                jpeg(
                    exifPayload(tiff(bigEndian = false, dateTimeOriginal = "2019:12:24 18:30:00")),
                    xmpPayload(broken),
                ),
            )
        assertTrue(meta.keywords.isEmpty())
        assertEquals(1, meta.warnings.size)
        assertTrue(meta.warnings[0], meta.warnings[0].startsWith("malformed XMP"))
        // The EXIF block is independent of the broken XMP and still counts.
        assertEquals(christmasEve, meta.captureDateTime)
    }

    @Test
    fun xmpWithDoctypeIsRefused() {
        val packet = "<!DOCTYPE x [<!ENTITY a \"aaaa\">]>" + xmpPacket(subjects = listOf("&a;"))
        val meta = read(jpeg(xmpPayload(packet)))
        assertTrue(meta.keywords.isEmpty())
        assertTrue(meta.warnings.single().startsWith("malformed XMP"))
    }

    // --- capture date ---

    @Test
    fun exifDateIsReadInBothByteOrders() {
        for (bigEndian in listOf(false, true)) {
            val meta = read(jpeg(exifPayload(tiff(bigEndian, dateTimeOriginal = "2019:12:24 18:30:00"))))
            assertEquals("bigEndian=$bigEndian", christmasEve, meta.captureDateTime)
        }
    }

    @Test
    fun exifDateWinsOverXmpDate() {
        val xmp = xmpPacket(descriptionAttributes = "xmp:CreateDate=\"2001-01-01T00:00:00\"")
        val meta = read(jpeg(exifPayload(tiff(false, dateTimeOriginal = "2019:12:24 18:30:00")), xmpPayload(xmp)))
        assertEquals(christmasEve, meta.captureDateTime)
    }

    @Test
    fun xmpCreateDateAttributeIsTheFallback() {
        val xmp = xmpPacket(descriptionAttributes = "xmp:CreateDate=\"2019-12-24T18:30:00.00+01:00\"")
        assertEquals(christmasEve, read(jpeg(xmpPayload(xmp))).captureDateTime)
    }

    @Test
    fun xmpCreateDateElementIsTheFallback() {
        val xmp = xmpPacket(extraElements = "   <xmp:CreateDate>2019-12-24T18:30Z</xmp:CreateDate>\n")
        assertEquals(christmasEve, read(jpeg(xmpPayload(xmp))).captureDateTime)
    }

    @Test
    fun photoshopDateCreatedIsUsedWhenCreateDateIsMissing() {
        val asAttribute = xmpPacket(descriptionAttributes = "photoshop:DateCreated=\"2019-12-24T18:30:00\"")
        assertEquals(christmasEve, read(jpeg(xmpPayload(asAttribute))).captureDateTime)
        val asElement = xmpPacket(extraElements = "<photoshop:DateCreated>2019-12-24T18:30:00</photoshop:DateCreated>")
        assertEquals(christmasEve, read(jpeg(xmpPayload(asElement))).captureDateTime)
    }

    @Test
    fun invalidExifDateFallsBackToXmp() {
        val xmp = xmpPacket(descriptionAttributes = "xmp:CreateDate=\"2019-12-24T18:30:00\"")
        val meta = read(jpeg(exifPayload(tiff(false, dateTimeOriginal = "0000:00:00 00:00:00")), xmpPayload(xmp)))
        assertEquals(christmasEve, meta.captureDateTime)
    }

    @Test
    fun invalidDatesMeanUnknown() {
        val badExif =
            listOf(
                "0000:00:00 00:00:00",
                "    :  :     :  :  ",
                "2019:02:30 10:00:00",
                "2019:12:24 25:00:00",
                "garbage",
                "",
            )
        for (value in badExif) {
            val meta = read(jpeg(exifPayload(tiff(false, dateTimeOriginal = value))))
            assertNull("EXIF '$value'", meta.captureDateTime)
            assertTrue(meta.warnings.isEmpty())
        }
        val badXmp = listOf("0000-00-00T00:00:00", "2019-13-01T00:00:00", "yesterday", "")
        for (value in badXmp) {
            val xmp = xmpPacket(descriptionAttributes = "xmp:CreateDate=\"$value\"")
            assertNull("XMP '$value'", read(jpeg(xmpPayload(xmp))).captureDateTime)
        }
    }

    @Test
    fun xmpDateWithoutTimeCountsAsMidnight() {
        // Decision D-009: a full date is known; a year or year-month alone is not.
        val dateOnly = xmpPacket(descriptionAttributes = "xmp:CreateDate=\"2019-12-24\"")
        assertEquals(LocalDateTime.of(2019, 12, 24, 0, 0), read(jpeg(xmpPayload(dateOnly))).captureDateTime)
        for (value in listOf("1985", "1985-07", "2019-02-30")) {
            val xmp = xmpPacket(descriptionAttributes = "photoshop:DateCreated=\"$value\"")
            assertNull("XMP '$value'", read(jpeg(xmpPayload(xmp))).captureDateTime)
        }
    }

    @Test
    fun noDateAnywhereMeansUnknown() {
        val meta =
            read(jpeg(exifPayload(tiff(false, orientation = 1)), xmpPayload(xmpPacket(subjects = listOf("Sam")))))
        assertNull(meta.captureDateTime)
        assertEquals(setOf("sam"), meta.keywords)
    }

    @Test
    fun badExifIfdOffsetMeansMissingDate() {
        for (offset in listOf(0L, 3L, 0xFFFFFFF0L, 100_000L)) {
            val meta =
                read(jpeg(exifPayload(tiff(true, dateTimeOriginal = "2019:12:24 18:30:00", exifIfdOffset = offset))))
            assertNull("offset $offset", meta.captureDateTime)
        }
    }

    // --- orientation ---

    @Test
    fun allEightOrientationsInBothByteOrders() {
        for (bigEndian in listOf(false, true)) {
            for (value in 1..8) {
                val meta = read(jpeg(exifPayload(tiff(bigEndian, orientation = value))))
                assertEquals("bigEndian=$bigEndian", value, meta.orientation)
            }
        }
    }

    @Test
    fun orientationStoredAsLongIsAccepted() {
        val meta = read(jpeg(exifPayload(tiff(false, orientation = 6, orientationType = JpegBuilder.TYPE_LONG))))
        assertEquals(6, meta.orientation)
    }

    @Test
    fun missingOrInvalidOrientationIsNormal() {
        assertEquals(Orientation.NORMAL, read(jpeg()).orientation)
        assertEquals(Orientation.NORMAL, read(jpeg(exifPayload(tiff(false, orientation = 0)))).orientation)
        assertEquals(Orientation.NORMAL, read(jpeg(exifPayload(tiff(true, orientation = 9)))).orientation)
        val wrongType = tiff(false, orientation = 6, orientationType = JpegBuilder.TYPE_ASCII)
        assertEquals(Orientation.NORMAL, read(jpeg(exifPayload(wrongType))).orientation)
    }

    // --- broken files ---

    @Test
    fun everyTruncationOfAFullFileIsTolerated() {
        val full =
            jpeg(
                exifPayload(tiff(true, orientation = 6, dateTimeOriginal = "2019:12:24 18:30:00")),
                xmpPayload(xmpPacket(subjects = listOf("Sam"))),
            )
        val fullMeta = read(full)
        assertEquals(setOf("sam"), fullMeta.keywords)
        assertTrue(fullMeta.warnings.isEmpty())
        val sosEnd = indexOfSos(full) + 2
        for (length in 0 until full.size) {
            val meta = read(full.copyOf(length))
            if (length < sosEnd) {
                assertTrue("length $length", meta.warnings.isNotEmpty())
            } else {
                assertEquals("length $length", fullMeta, meta)
            }
        }
    }

    @Test
    fun truncatedInsideXmpGivesNoKeywordsAndATruncationWarning() {
        val full = jpeg(xmpPayload(xmpPacket(subjects = listOf("Sam"))))
        val meta = read(full.copyOf(full.size / 2))
        assertTrue(meta.keywords.isEmpty())
        assertTrue(meta.warnings.single().startsWith("truncated JPEG"))
    }

    @Test
    fun truncatedAfterExifKeepsTheExifData() {
        val exifOnly = jpeg(exifPayload(tiff(false, orientation = 3)))
        val full = jpeg(exifPayload(tiff(false, orientation = 3)), xmpPayload(xmpPacket(subjects = listOf("Sam"))))
        // In exifOnly, SOS sits where the XMP segment starts in full; cut 10 bytes into it.
        val meta = read(full.copyOf(indexOfSos(exifOnly) + 10))
        assertEquals(3, meta.orientation)
        assertTrue(meta.warnings.single().startsWith("truncated JPEG"))
    }

    @Test
    fun notAJpegGivesAWarning() {
        val meta = read("hello, not a photo".toByteArray(Charsets.US_ASCII))
        assertTrue(meta.keywords.isEmpty())
        assertNull(meta.captureDateTime)
        assertEquals(Orientation.NORMAL, meta.orientation)
        assertTrue(meta.warnings.single().startsWith("not a JPEG"))
    }

    @Test
    fun garbageWhereAMarkerShouldBeGivesAWarning() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x12, 0x34, 0x56)
        assertTrue(read(bytes).warnings.single().startsWith("corrupt JPEG"))
    }

    @Test
    fun randomBytesNeverThrow() {
        val random = java.util.Random(42)
        repeat(2000) {
            val bytes = ByteArray(random.nextInt(300))
            random.nextBytes(bytes)
            if (random.nextBoolean() && bytes.size >= 2) {
                bytes[0] = 0xFF.toByte()
                bytes[1] = 0xD8.toByte()
            }
            read(bytes)
        }
    }

    @Test
    fun randomTiffBytesNeverThrow() {
        val random = java.util.Random(7)
        repeat(2000) {
            val bytes = ByteArray(8 + random.nextInt(200))
            random.nextBytes(bytes)
            bytes[0] = 'M'.code.toByte()
            bytes[1] = 'M'.code.toByte()
            bytes[2] = 0
            bytes[3] = 42
            bytes[4] = 0
            bytes[5] = 0
            bytes[6] = 0
            bytes[7] = 8
            ExifReader.read(bytes)
        }
    }

    private fun indexOfSos(bytes: ByteArray): Int {
        for (i in 0 until bytes.size - 1) {
            if (bytes[i] == 0xFF.toByte() && bytes[i + 1] == 0xDA.toByte()) return i
        }
        return -1
    }
}
