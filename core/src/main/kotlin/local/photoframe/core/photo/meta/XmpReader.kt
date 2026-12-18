package local.photoframe.core.photo.meta

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.StringReader
import java.time.DateTimeException
import java.time.LocalDateTime
import javax.xml.XMLConstants
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParserFactory

/**
 * What one XMP packet gives: raw keywords (not yet normalised), the first
 * valid date, and a reason when the packet could not be parsed.
 */
internal class XmpData(
    val keywords: List<String>,
    val createDate: LocalDateTime?,
    val error: String?,
)

/**
 * Reads `dc:subject` keywords and a capture date from an XMP packet with SAX,
 * namespaces on (design D3, D4). Other subject lists, such as
 * `lr:hierarchicalSubject`, are ignored.
 *
 * The date is `xmp:CreateDate`, else `photoshop:DateCreated`. Both may be
 * written as attributes of `rdf:Description` or as elements.
 */
internal object XmpReader {
    private const val NS_RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#"
    private const val NS_DC = "http://purl.org/dc/elements/1.1/"
    private const val NS_XMP = "http://ns.adobe.com/xap/1.0/"
    private const val NS_PHOTOSHOP = "http://ns.adobe.com/photoshop/1.0/"

    private const val DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl"
    private val DOCTYPE = "<!DOCTYPE".toByteArray(Charsets.US_ASCII)

    /**
     * `YYYY-MM-DD[Thh:mm[:ss[.s]][TZD]]`, the XMP date form. A date without a
     * time counts as midnight; a year or year-month alone is not matched
     * (decision D-009). The zone is ignored: the clock time is kept as
     * written, like the EXIF date.
     */
    private val XMP_DATE_TIME =
        Regex(
            """(\d{4})-(\d{2})-(\d{2})(?:T(\d{2}):(\d{2})(?::(\d{2})(?:[.,]\d+)?)?(?:Z|[+-]\d{2}:?\d{2})?)?""",
        )

    fun read(packet: ByteArray): XmpData {
        // XMP never uses a DTD. Refusing one up front avoids entity expansion
        // on parsers that ignore the security features below.
        if (indexOf(packet, DOCTYPE) >= 0) return malformed("DOCTYPE is not allowed in XMP")
        val handler = Handler()
        try {
            val parser = newFactory().newSAXParser()
            val reader = parser.xmlReader
            reader.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            reader.contentHandler = handler
            reader.errorHandler = handler
            reader.parse(InputSource(ByteArrayInputStream(packet, 0, lengthWithoutTrailingNuls(packet))))
        } catch (e: SAXException) {
            return malformed(e.message ?: e.javaClass.simpleName)
        } catch (e: IOException) {
            return malformed(e.message ?: e.javaClass.simpleName)
        } catch (e: ParserConfigurationException) {
            return malformed(e.message ?: e.javaClass.simpleName)
        } catch (e: RuntimeException) {
            // Some parser implementations throw unchecked exceptions on broken input.
            return malformed(e.message ?: e.javaClass.simpleName)
        }
        val date = handler.createDate?.let { parseXmpDate(it) } ?: handler.dateCreated?.let { parseXmpDate(it) }
        return XmpData(handler.keywords, date, null)
    }

    /** Parses an XMP date or date-time; returns null for partial or impossible values. */
    fun parseXmpDate(text: String): LocalDateTime? {
        val match = XMP_DATE_TIME.matchEntire(text.trim()) ?: return null
        val g = match.groupValues
        return try {
            LocalDateTime.of(
                g[1].toInt(),
                g[2].toInt(),
                g[3].toInt(),
                g[4].toIntOrZero(),
                g[5].toIntOrZero(),
                g[6].toIntOrZero(),
            )
        } catch (e: DateTimeException) {
            null
        }
    }

    private fun String.toIntOrZero(): Int = if (isEmpty()) 0 else toInt()

    private fun malformed(reason: String) = XmpData(emptyList(), null, "malformed XMP: $reason")

    private fun newFactory(): SAXParserFactory {
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = true
        factory.isValidating = false
        trySetFeature(factory, XMLConstants.FEATURE_SECURE_PROCESSING, true)
        trySetFeature(factory, DISALLOW_DOCTYPE, true)
        return factory
    }

    /** Android's parser rejects features it does not know; those are best effort here. */
    private fun trySetFeature(
        factory: SAXParserFactory,
        name: String,
        value: Boolean,
    ) {
        try {
            factory.setFeature(name, value)
        } catch (e: Exception) {
            // Not supported by this parser; the DOCTYPE check above still applies.
        }
    }

    private fun lengthWithoutTrailingNuls(packet: ByteArray): Int {
        var end = packet.size
        while (end > 0 && packet[end - 1].toInt() == 0) end--
        return end
    }

    private fun indexOf(
        haystack: ByteArray,
        needle: ByteArray,
    ): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    private enum class Capture { NONE, KEYWORD, CREATE_DATE, DATE_CREATED }

    private class Handler : DefaultHandler() {
        val keywords = ArrayList<String>()
        var createDate: String? = null
        var dateCreated: String? = null

        private var depth = 0
        private var subjectDepth = -1
        private var capture = Capture.NONE
        private var captureDepth = -1
        private val text = StringBuilder()

        override fun startElement(
            uri: String?,
            localName: String?,
            qName: String?,
            attributes: Attributes,
        ) {
            depth++
            readDateAttributes(attributes)
            if (capture != Capture.NONE) return
            when {
                uri == NS_DC && localName == "subject" -> {
                    subjectDepth = depth
                }

                subjectDepth > 0 && uri == NS_RDF && localName == "li" -> {
                    startCapture(Capture.KEYWORD)
                }

                uri == NS_XMP && localName == "CreateDate" && createDate == null -> {
                    startCapture(Capture.CREATE_DATE)
                }

                uri == NS_PHOTOSHOP && localName == "DateCreated" && dateCreated == null -> {
                    startCapture(
                        Capture.DATE_CREATED,
                    )
                }
            }
            // A one-value subject written as an attribute of rdf:Description.
            if (uri == NS_RDF &&
                localName == "Description"
            ) {
                attributes.getValue(NS_DC, "subject")?.let { keywords.add(it) }
            }
        }

        override fun endElement(
            uri: String?,
            localName: String?,
            qName: String?,
        ) {
            if (depth == captureDepth) {
                val value = text.toString()
                when (capture) {
                    Capture.KEYWORD -> keywords.add(value)
                    Capture.CREATE_DATE -> createDate = value
                    Capture.DATE_CREATED -> dateCreated = value
                    Capture.NONE -> Unit
                }
                capture = Capture.NONE
                captureDepth = -1
            }
            if (depth == subjectDepth) subjectDepth = -1
            depth--
        }

        override fun characters(
            ch: CharArray,
            start: Int,
            length: Int,
        ) {
            if (capture != Capture.NONE) text.append(ch, start, length)
        }

        override fun error(e: org.xml.sax.SAXParseException) = throw e

        override fun fatalError(e: org.xml.sax.SAXParseException) = throw e

        private fun startCapture(kind: Capture) {
            capture = kind
            captureDepth = depth
            text.setLength(0)
        }

        private fun readDateAttributes(attributes: Attributes) {
            if (createDate == null) createDate = attributes.getValue(NS_XMP, "CreateDate")
            if (dateCreated == null) dateCreated = attributes.getValue(NS_PHOTOSHOP, "DateCreated")
        }
    }
}
