package local.photoframe.core.config

import local.photoframe.core.testing.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import java.time.MonthDay

class FrameConfigWriterTest {
    private fun roundTrip(config: FrameConfig): FrameConfig {
        val result = FrameConfigLoader.load(FrameConfigWriter.write(config))
        assertTrue("rejected: ${result.problems}", result is ConfigLoadResult.Loaded)
        return result.config
    }

    @Test
    fun defaultsRoundTrip() {
        assertEquals(FrameConfig.DEFAULTS, roundTrip(FrameConfig.DEFAULTS))
    }

    @Test
    fun everyFieldRoundTrips() {
        val config =
            FrameConfig(
                intervalSeconds = 20,
                night = NightPeriod(LocalTime.of(23, 0), LocalTime.of(7, 5)),
                captionStyle = CaptionStyle(backgroundOpacity = 0, font = CaptionFont.CURSIVE, textSize = 72),
                modes =
                    listOf(
                        ModeDefinition(
                            name = "Sam birthday",
                            rule = DateRule.SingleDate(MonthDay.of(2, 29)),
                            effect = Effect.CONFETTI,
                            intensity = Intensity.HIGH,
                            caption = "Feliz cumplea\u00f1os, Ren\u00e9e \"Sam\"",
                            priority = 20,
                            filter = PhotoFilter(setOf("sam", "ren\u00e9e")),
                            order = 0,
                        ),
                        ModeDefinition(
                            name = "Christmas",
                            rule = DateRule.DateRange(MonthDay.of(12, 1), MonthDay.of(1, 6)),
                            effect = Effect.SNOW,
                            priority = -1,
                            filter =
                                PhotoFilter(
                                    setOf("christmas"),
                                    listOf(DateRule.DateRange(MonthDay.of(12, 20), MonthDay.of(1, 2))),
                                ),
                            order = 1,
                        ),
                        ModeDefinition(
                            name = "Quiet",
                            rule = DateRule.SingleDate(MonthDay.of(5, 1)),
                            effect = Effect.NONE,
                            order = 2,
                        ),
                    ),
            )
        assertEquals(config, roundTrip(config))
    }

    @Test
    fun exampleFileRoundTrips() {
        val example = FrameConfigLoader.load(Fixtures.text("frame.example.json")).config
        assertEquals(example, roundTrip(example))
    }
}
