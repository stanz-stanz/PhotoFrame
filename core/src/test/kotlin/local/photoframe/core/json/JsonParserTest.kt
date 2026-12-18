package local.photoframe.core.json

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class JsonParserTest {
    // Conformance cases in the style of the JSONTestSuite "y_" (must accept)
    // and "n_" (must reject) files, covering each RFC 8259 grammar rule.
    private val mustAccept =
        listOf(
            "{}",
            "[]",
            "0",
            "-0",
            "1",
            "-1",
            "123456789012345678901234567890",
            "1.5",
            "-1.5e10",
            "1E+2",
            "1e-2",
            "0.0",
            "\"\"",
            "\"text\"",
            "true",
            "false",
            "null",
            " [ 1 , 2 ] ",
            "\t\r\n{\"a\" : [ {\"b\":null} ] }\n",
            "[\"\\\"\\\\\\/\\b\\f\\n\\r\\t\"]",
            "[\"\\u0041\\u00e9\\ud83d\\ude00\"]",
            "[[[[[[[[[[1]]]]]]]]]]",
            "{\"a\":1,\"b\":[true,false,null],\"c\":{\"d\":\"e\"}}",
            "\uFEFF{\"bom\":true}",
            "[\"\u00e9\u4e2d\"]",
        )

    private val mustReject =
        listOf(
            "",
            "   ",
            "{",
            "}",
            "[1,]",
            "[,1]",
            "[1 2]",
            "{\"a\":1,}",
            "{\"a\" 1}",
            "{a:1}",
            "{'a':1}",
            "{\"a\":1}{",
            "[1]x",
            "01",
            "-",
            "1.",
            ".5",
            "1e",
            "1e+",
            "+1",
            "0x10",
            "NaN",
            "Infinity",
            "tru",
            "nul",
            "True",
            "\"unterminated",
            "\"bad escape \\x\"",
            "\"short \\u12\"",
            "\"bad hex \\u12g4\"",
            "[\"raw\nnewline\"]",
            "[\"raw\ttab\"]",
            "{\"a\":1,\"a\":2}",
            "// comment\n1",
            "[1] // comment",
        )

    @Test
    fun acceptsEveryValidDocument() {
        for (doc in mustAccept) {
            try {
                JsonParser.parse(doc)
            } catch (e: JsonParseException) {
                fail("should accept ${JsonStrings.quote(doc)} but got: ${e.message}")
            }
        }
    }

    @Test
    fun rejectsEveryInvalidDocument() {
        for (doc in mustReject) {
            try {
                JsonParser.parse(doc)
                fail("should reject ${JsonStrings.quote(doc)}")
            } catch (expected: JsonParseException) {
                // Rejected as required.
            }
        }
    }

    @Test
    fun decodesEscapesAndSurrogatePairs() {
        val value = JsonParser.parse("\"A\\u00e9\\ud83d\\ude00\\n\"") as JsonString
        assertEquals("A\u00e9\uD83D\uDE00\n", value.value)
    }

    @Test
    fun keepsNumbersAsSourceText() {
        val big = JsonParser.parse("123456789012345678901234567890") as JsonNumber
        assertEquals("123456789012345678901234567890", big.text)
        assertEquals(null, big.toLongOrNull())
        val small = JsonParser.parse("42") as JsonNumber
        assertEquals(42L, small.toLongOrNull())
        val fraction = JsonParser.parse("2.5") as JsonNumber
        assertEquals(false, fraction.isInteger)
        assertEquals(null, fraction.toLongOrNull())
        assertEquals(2.5, fraction.toDouble(), 0.0)
    }

    @Test
    fun keepsMemberOrder() {
        val obj = JsonParser.parse("{\"z\":1,\"a\":2,\"m\":3}") as JsonObject
        assertEquals(listOf("z", "a", "m"), obj.members.keys.toList())
    }

    @Test
    fun reportsValueAndKeyPositions() {
        val text = "{\n  \"interval\": 20,\n  \"modes\": [\n    {\"name\": \"x\"}\n  ]\n}"
        val root = JsonParser.parse(text) as JsonObject
        assertEquals(JsonPosition(1, 1), root.position)
        assertEquals(JsonPosition(2, 3), root.keyPosition("interval"))
        assertEquals(JsonPosition(2, 15), root["interval"]!!.position)
        val modes = root["modes"] as JsonArray
        assertEquals(JsonPosition(3, 12), modes.position)
        val mode = modes.items[0] as JsonObject
        assertEquals(JsonPosition(4, 5), mode.position)
        assertEquals(JsonPosition(4, 6), mode.keyPosition("name"))
    }

    @Test
    fun reportsErrorPosition() {
        val e = parseError("{\n  \"a\": 1,\n  \"b\": tru\n}")
        assertEquals(JsonPosition(3, 8), e.position)
        assertTrue(e.message!!.contains("line 3, column 8"))
    }

    @Test
    fun reportsDuplicateKeyAtSecondKey() {
        val e = parseError("{\"a\":1,\n \"a\":2}")
        assertEquals(JsonPosition(2, 2), e.position)
        assertTrue(e.reason.contains("duplicate key"))
    }

    @Test
    fun reportsUnexpectedEndOfInput() {
        val e = parseError("[1, 2")
        assertTrue(e.reason, e.reason.contains("end of input"))
    }

    @Test
    fun acceptsNestingUpToTheLimitAndRejectsDeeper() {
        val ok = "[".repeat(JsonParser.DEFAULT_MAX_DEPTH) + "]".repeat(JsonParser.DEFAULT_MAX_DEPTH)
        JsonParser.parse(ok)
        val tooDeep = "[".repeat(JsonParser.DEFAULT_MAX_DEPTH + 2) + "]".repeat(JsonParser.DEFAULT_MAX_DEPTH + 2)
        val e = parseError(tooDeep)
        assertTrue(e.reason.contains("nesting"))
    }

    @Test
    fun survivesVeryDeepInputWithoutStackOverflow() {
        val hostile = "[".repeat(100_000)
        val e = parseError(hostile)
        assertTrue(e.reason.contains("nesting"))
    }

    private fun parseError(text: String): JsonParseException {
        try {
            JsonParser.parse(text)
        } catch (e: JsonParseException) {
            return e
        }
        throw AssertionError("expected a parse error for ${JsonStrings.quote(text)}")
    }
}
