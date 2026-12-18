package local.photoframe.core.json

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class JsonWriterTest {
    @Test
    fun escapesQuotesBackslashesAndControlCharacters() {
        assertEquals("\"a\\\"b\\\\c\\n\\r\\t\\b\\f\\u0001\"", JsonStrings.quote("a\"b\\c\n\r\t\b\u000C\u0001"))
    }

    @Test
    fun escapesLineSeparatorsSoLogLinesStayOneLine() {
        val quoted = JsonStrings.quote("a\u2028b\u2029c\nd")
        assertEquals("\"a\\u2028b\\u2029c\\nd\"", quoted)
        assertFalse(quoted.contains('\n'))
    }

    @Test
    fun keepsNonAsciiTextAsIs() {
        assertEquals("\"Jos\u00e9 \u4e2d \uD83D\uDE00\"", JsonStrings.quote("Jos\u00e9 \u4e2d \uD83D\uDE00"))
    }

    @Test
    fun writesCompactObjectsInMemberOrder() {
        val value =
            Json.obj(
                "z" to Json.num(1),
                "a" to Json.arr(listOf(Json.bool(true), Json.nul(), Json.str("x"))),
            )
        assertEquals("{\"z\":1,\"a\":[true,null,\"x\"]}", JsonWriter.write(value))
    }

    @Test
    fun roundTripsThroughTheParser() {
        val text = "{\"name\":\"Sam \\\"A\\\" \u00e9\",\"n\":-1.5e3,\"list\":[1,{\"k\":null}],\"ok\":false}"
        val parsed = JsonParser.parse(text)
        val rewritten = JsonWriter.write(parsed)
        assertEquals(parsed, JsonParser.parse(rewritten))
        assertEquals(text, rewritten)
    }

    @Test
    fun everyCharacterRoundTrips() {
        val all = String(CharArray(0x3000) { it.toChar() })
        val parsed = JsonParser.parse(JsonStrings.quote(all)) as JsonString
        assertEquals(all, parsed.value)
    }
}
