package local.photoframe.core.config

import local.photoframe.core.json.JsonArray
import local.photoframe.core.json.JsonBoolean
import local.photoframe.core.json.JsonObject
import local.photoframe.core.json.JsonParser
import local.photoframe.core.json.JsonString
import local.photoframe.core.json.JsonValue
import local.photoframe.core.testing.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameConfigLoaderTest {
    @Test
    fun missingFileRunsWithDefaultsAndNoNotice() {
        // frame-config spec, "Card without a configuration file".
        val result = FrameConfigLoader.load(null)
        assertSame(ConfigLoadResult.Missing, result)
        assertEquals(30, result.config.intervalSeconds)
        assertEquals(null, result.config.night)
        assertTrue(result.config.modes.isEmpty())
        assertFalse(result.showsErrorNotice)
        assertTrue(result.problems.isEmpty())
    }

    @Test
    fun validFileIsLoaded() {
        // frame-config spec, "Valid file is applied".
        val result = FrameConfigLoader.load("{\"schemaVersion\": 1, \"intervalSeconds\": 20}")
        assertEquals(ConfigLoadResult.Loaded(FrameConfig(intervalSeconds = 20)), result)
        assertFalse(result.showsErrorNotice)
    }

    @Test
    fun invalidJsonRunsWithDefaultsAndShowsTheNotice() {
        // frame-config spec, "Invalid file does not stop the frame".
        val result = FrameConfigLoader.load("{\"schemaVersion\": 1,")
        assertTrue(result is ConfigLoadResult.Rejected)
        assertEquals(FrameConfig.DEFAULTS, result.config)
        assertTrue(result.showsErrorNotice)
        assertEquals(1, result.problems.size)
    }

    @Test
    fun emptyFileIsRejectedNotMissing() {
        val result = FrameConfigLoader.load("")
        assertTrue(result is ConfigLoadResult.Rejected)
        assertTrue(result.showsErrorNotice)
    }

    @Test
    fun rejectedFileListsEveryProblem() {
        // frame-config spec, "Problems are readable on the tablet".
        val text =
            "{\"schemaVersion\": 1, \"intervalSeconds\": 2, " +
                "\"modes\": [{\"name\": \"M\", \"date\": \"02-30\", \"effect\": \"none\"}]}"
        val result = FrameConfigLoader.load(text)
        assertEquals(FrameConfig.DEFAULTS, result.config)
        assertEquals(listOf("$.intervalSeconds", "$.modes[0].date"), result.problems.map { it.path })
        for (problem in result.problems) assertTrue(problem.toString().contains("line 1, column"))
    }

    @Test
    fun correctedFileClearsTheNotice() {
        // frame-config spec, "Corrected file".
        val rejected = FrameConfigLoader.load("{\"schemaVersion\": 1, \"intervall\": 20}")
        assertTrue(rejected.showsErrorNotice)
        val corrected = FrameConfigLoader.load("{\"schemaVersion\": 1, \"intervalSeconds\": 20}")
        assertFalse(corrected.showsErrorNotice)
        assertEquals(20, corrected.config.intervalSeconds)
        assertTrue(corrected.problems.isEmpty())
    }

    @Test
    fun exampleFileLoads() {
        val result = FrameConfigLoader.load(Fixtures.text("frame.example.json"))
        assertTrue(result is ConfigLoadResult.Loaded)
        assertEquals(2, result.config.modes.size)
    }

    @Test
    fun schemaIsJsonAndClosesEveryObject() {
        // Every object schema must forbid unknown members and allow "$comment",
        // matching the validator (frame-config spec, "Documented format").
        val schema = JsonParser.parse(Fixtures.text("frame.schema.json")) as JsonObject
        assertEquals(JsonString("https://json-schema.org/draft/2020-12/schema"), schema["\$schema"])
        val objectSchemas = ArrayList<JsonObject>()
        collectObjectSchemas(schema, objectSchemas)
        // Root, night, captionStyle, range, mode and filter.
        assertEquals(6, objectSchemas.size)
        for (node in objectSchemas) {
            assertEquals(JsonBoolean(false), node["additionalProperties"])
            assertTrue((node["properties"] as JsonObject).members.containsKey(FrameConfigValidator.COMMENT_KEY))
        }
    }

    private fun collectObjectSchemas(
        value: JsonValue,
        into: MutableList<JsonObject>,
    ) {
        when (value) {
            is JsonObject -> {
                if (value["type"] == JsonString("object")) into.add(value)
                value.members.values.forEach { collectObjectSchemas(it, into) }
            }

            is JsonArray -> {
                value.items.forEach { collectObjectSchemas(it, into) }
            }

            else -> {}
        }
    }
}
