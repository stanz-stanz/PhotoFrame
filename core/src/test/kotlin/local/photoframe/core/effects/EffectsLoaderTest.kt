package local.photoframe.core.effects

import local.photoframe.core.config.Effect
import local.photoframe.core.config.Intensity
import local.photoframe.core.json.JsonPosition
import local.photoframe.core.testing.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class EffectsLoaderTest {
    @Test
    fun shippedFileLoadsWithAllPairs() {
        val catalog = loaded(Fixtures.text("effects.json"))
        for (effect in listOf(Effect.SNOW, Effect.CONFETTI)) {
            val counts =
                Intensity.entries.map { intensity ->
                    val settings = catalog.settings(effect, intensity)
                    assertNotNull("$effect $intensity", settings)
                    settings!!.maxParticles
                }
            assertTrue("$effect counts rise with intensity: $counts", counts[0] < counts[1] && counts[1] < counts[2])
            assertTrue("$effect high is within the design budget", counts[2] <= 150)
        }
        assertNotNull(catalog.settings(Effect.SNOW, Intensity.HIGH)!!.driftDpPerSecond)
        assertNull(catalog.settings(Effect.SNOW, Intensity.HIGH)!!.rotationDegreesPerSecond)
        assertNotNull(catalog.settings(Effect.CONFETTI, Intensity.HIGH)!!.rotationDegreesPerSecond)
        assertNull(catalog.settings(Effect.CONFETTI, Intensity.HIGH)!!.driftDpPerSecond)
        assertTrue(catalog.settings(Effect.CONFETTI, Intensity.MEDIUM)!!.colors.size > 1)
        for (intensity in Intensity.entries) assertNull(catalog.settings(Effect.NONE, intensity))
    }

    @Test
    fun validTemplateLoadsWithTypedValues() {
        val snowLow = loaded(VALID).settings(Effect.SNOW, Intensity.LOW)!!
        assertEquals(10, snowLow.maxParticles)
        assertEquals(2.5f, snowLow.spawnPerSecond)
        assertEquals(ValueRange(30f, 70f), snowLow.fallSpeedDpPerSecond)
        assertEquals(ValueRange(3f, 8f), snowLow.sizeDp)
        assertEquals(ValueRange(5f, 25f), snowLow.driftDpPerSecond)
        assertEquals(listOf(0xFFFFFFFF.toInt(), 0xCCF0F6FF.toInt()), snowLow.colors)
    }

    @Test
    fun rejectsSyntaxError() {
        val text = VALID.dropLast(2)
        val problem = singleProblem(text)
        assertEquals("$", problem.path)
    }

    @Test
    fun rejectsUnknownField() {
        val text = edit(VALID, "\"maxParticles\": 10,", "\"maxParticles\": 10, \"speed\": 1,")
        val problem = singleProblem(text)
        assertEquals("$.effects.snow.low.speed", problem.path)
        assertEquals(positionOf(text, "\"speed\""), problem.position)
    }

    @Test
    fun rejectsMotionFieldOfTheOtherEffect() {
        val text = edit(VALID, "\"driftDpPerSecond\": $RANGE", "\"rotationDegreesPerSecond\": $RANGE")
        val problems = rejected(text)
        assertEquals(
            listOf("$.effects.snow.low.rotationDegreesPerSecond", "$.effects.snow.low"),
            problems.map { it.path },
        )
        assertTrue(problems[1].message.contains("driftDpPerSecond"))
    }

    @Test
    fun rejectsEntryForNone() {
        val text = edit(VALID, "\"effects\": {", "\"effects\": { \"none\": {},")
        val problem = singleProblem(text)
        assertEquals("$.effects.none", problem.path)
        assertEquals(positionOf(text, "\"none\""), problem.position)
    }

    @Test
    fun rejectsMissingIntensity() {
        val text = edit(VALID, ", \"high\": $CONFETTI_ENTRY", "")
        val problem = singleProblem(text)
        assertEquals("$.effects.confetti", problem.path)
        assertTrue(problem.message, problem.message.contains("\"high\""))
        assertEquals(positionOf(text, "{ \"low\": $CONFETTI_ENTRY"), problem.position)
    }

    @Test
    fun rejectsMissingEffect() {
        val text =
            edit(VALID, "\"snow\": { \"low\": $SNOW_ENTRY, \"medium\": $SNOW_ENTRY, \"high\": $SNOW_ENTRY },", "")
        val problem = singleProblem(text)
        assertEquals("$.effects", problem.path)
        assertTrue(problem.message, problem.message.contains("\"snow\""))
    }

    @Test
    fun rejectsMinGreaterThanMax() {
        val text = edit(VALID, "\"sizeDp\": { \"min\": 3, \"max\": 8 }", "\"sizeDp\": { \"min\": 9, \"max\": 8 }")
        val problem = singleProblem(text)
        assertEquals("$.effects.snow.low.sizeDp", problem.path)
        assertEquals(positionOf(text, "{ \"min\": 9"), problem.position)
    }

    @Test
    fun rejectsNegativeValue() {
        val text = edit(VALID, "\"spawnPerSecond\": 2.5", "\"spawnPerSecond\": -2.5")
        val problem = singleProblem(text)
        assertEquals("$.effects.snow.low.spawnPerSecond", problem.path)
        assertEquals(positionOf(text, "-2.5"), problem.position)
    }

    @Test
    fun rejectsNegativeMaxParticles() {
        val text = edit(VALID, "\"maxParticles\": 10,", "\"maxParticles\": -1,")
        val problem = singleProblem(text)
        assertEquals("$.effects.snow.low.maxParticles", problem.path)
        assertEquals(positionOf(text, "-1"), problem.position)
    }

    @Test
    fun rejectsMaxParticlesOverLimit() {
        val text = edit(VALID, "\"maxParticles\": 10,", "\"maxParticles\": 301,")
        val problem = singleProblem(text)
        assertEquals("$.effects.snow.low.maxParticles", problem.path)
        assertEquals(positionOf(text, "301"), problem.position)
        loaded(edit(VALID, "\"maxParticles\": 10,", "\"maxParticles\": 300,"))
    }

    @Test
    fun rejectsFractionalMaxParticles() {
        val text = edit(VALID, "\"maxParticles\": 10,", "\"maxParticles\": 10.5,")
        assertEquals("$.effects.snow.low.maxParticles", singleProblem(text).path)
    }

    @Test
    fun rejectsBadColors() {
        for (bad in listOf("#FFF", "FFFFFF", "#GGGGGG", "#-12345", "#FFFFFFF", "#FFFFF\\u0660")) {
            val text = edit(VALID, "\"#FFFFFF\", \"#CCF0F6FF\"", "\"#FFFFFF\", \"$bad\"")
            val problem = singleProblem(text)
            assertEquals(bad, "$.effects.snow.low.colors[1]", problem.path)
            assertEquals(bad, positionOf(text, "\"$bad\""), problem.position)
        }
    }

    @Test
    fun rejectsWrongFormatVersion() {
        val text = edit(VALID, "\"formatVersion\": 1", "\"formatVersion\": 2")
        val problem = singleProblem(text)
        assertEquals("$.formatVersion", problem.path)
    }

    @Test
    fun rejectsWrongType() {
        val text = edit(VALID, "\"spawnPerSecond\": 2.5", "\"spawnPerSecond\": \"2.5\"")
        val problem = singleProblem(text)
        assertEquals("$.effects.snow.low.spawnPerSecond", problem.path)
    }

    @Test
    fun reportsEveryProblem() {
        var text = edit(VALID, "\"maxParticles\": 10,", "\"maxParticles\": 301,")
        text = edit(text, "\"formatVersion\": 1", "\"formatVersion\": 2")
        assertEquals(2, rejected(text).size)
    }

    private fun loaded(text: String): EffectsCatalog =
        when (val result = EffectsLoader.load(text)) {
            is EffectsLoadResult.Loaded -> result.catalog
            is EffectsLoadResult.Rejected -> throw AssertionError("rejected: ${result.problems}")
        }

    private fun rejected(text: String): List<EffectsProblem> =
        when (val result = EffectsLoader.load(text)) {
            is EffectsLoadResult.Loaded -> throw AssertionError("expected rejection")
            is EffectsLoadResult.Rejected -> result.problems
        }

    private fun singleProblem(text: String): EffectsProblem {
        val problems = rejected(text)
        if (problems.size != 1) fail("expected one problem, got $problems")
        return problems[0]
    }

    /** Replaces the first [old] in [text]; fails if it isn't there, so a typo can't pass silently. */
    private fun edit(
        text: String,
        old: String,
        new: String,
    ): String {
        val index = text.indexOf(old)
        if (index < 0) fail("template has no \"$old\"")
        return text.substring(0, index) + new + text.substring(index + old.length)
    }

    /** Line and column of the first [needle] in [text]. */
    private fun positionOf(
        text: String,
        needle: String,
    ): JsonPosition {
        val index = text.indexOf(needle)
        if (index < 0) fail("text has no \"$needle\"")
        val before = text.substring(0, index)
        val line = before.count { it == '\n' } + 1
        val column = index - (before.lastIndexOf('\n') + 1) + 1
        return JsonPosition(line, column)
    }

    private companion object {
        const val RANGE = "{ \"min\": 5, \"max\": 25 }"
        const val COLORS = "\"colors\": [\"#FFFFFF\", \"#CCF0F6FF\"]"
        const val SNOW_ENTRY =
            "{ \"maxParticles\": 10, \"spawnPerSecond\": 2.5, " +
                "\"fallSpeedDpPerSecond\": { \"min\": 30, \"max\": 70 }, " +
                "\"sizeDp\": { \"min\": 3, \"max\": 8 }, " +
                "\"driftDpPerSecond\": $RANGE, $COLORS }"
        const val CONFETTI_ENTRY =
            "{ \"maxParticles\": 20, \"spawnPerSecond\": 4, " +
                "\"fallSpeedDpPerSecond\": { \"min\": 80, \"max\": 160 }, " +
                "\"sizeDp\": { \"min\": 6, \"max\": 12 }, " +
                "\"rotationDegreesPerSecond\": { \"min\": 90, \"max\": 360 }, " +
                "\"colors\": [\"#E53935\", \"#FDD835\"] }"
        val VALID =
            "{\n" +
                "  \"formatVersion\": 1,\n" +
                "  \"effects\": {\n" +
                "    \"snow\": { \"low\": $SNOW_ENTRY, \"medium\": $SNOW_ENTRY, \"high\": $SNOW_ENTRY },\n" +
                "    \"confetti\": { \"low\": $CONFETTI_ENTRY, " +
                "\"medium\": $CONFETTI_ENTRY, \"high\": $CONFETTI_ENTRY }\n" +
                "  }\n" +
                "}\n"
    }
}
