package local.photoframe.core.mode

import local.photoframe.core.config.DateRule
import local.photoframe.core.config.Effect
import local.photoframe.core.config.ModeDefinition
import local.photoframe.core.time.FrameClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime
import java.time.MonthDay
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class ModeResolverTest {
    private class MutableClock(
        var now: ZonedDateTime,
    ) : FrameClock {
        override fun now(): ZonedDateTime = now
    }

    private val lisbon: ZoneId = ZoneId.of("Europe/Lisbon")

    private fun at(
        text: String,
        zone: ZoneId = lisbon,
    ): ZonedDateTime = LocalDateTime.parse(text).atZone(zone)

    private fun resolver(
        clock: FrameClock,
        buildYear: Int = 2026,
    ) = ModeResolver(clock, buildYear)

    private fun resolverAt(
        text: String,
        buildYear: Int = 2026,
    ) = resolver(FrameClock { at(text) }, buildYear)

    private fun md(text: String): MonthDay = MonthDay.parse("--$text")

    private fun dateMode(
        name: String,
        date: String,
        priority: Int = 0,
        order: Int = 0,
        caption: String? = null,
        effect: Effect = Effect.CONFETTI,
    ) = ModeDefinition(
        name,
        DateRule.SingleDate(md(date)),
        effect,
        caption = caption,
        priority = priority,
        order = order,
    )

    private fun rangeMode(
        name: String,
        from: String,
        to: String,
        priority: Int = 0,
        order: Int = 0,
    ) = ModeDefinition(name, DateRule.DateRange(md(from), md(to)), Effect.SNOW, priority = priority, order = order)

    private val birthday = dateMode("Sam birthday", "03-14", priority = 20, caption = "Happy birthday, Sam")

    @Test
    fun singleDateIsActiveOnTheDay() {
        val state = resolverAt("2026-03-14T09:00:00").resolve(listOf(birthday))
        assertSame(birthday, state.mode)
        assertEquals(ModeSource.DATE_RULE, state.source)
        assertTrue(state.clockValid)
        assertEquals("Happy birthday, Sam", state.mode?.caption)
        assertEquals(Effect.CONFETTI, state.mode?.effect)
    }

    @Test
    fun singleDateIsInactiveTheDayAfter() {
        val state = resolverAt("2026-03-15T00:00:00").resolve(listOf(birthday))
        assertNull(state.mode)
        assertEquals(ModeSource.NONE, state.source)
    }

    @Test
    fun singleDateCoversWholeDayBoundaries() {
        assertNull(resolverAt("2026-03-13T23:59:59").resolve(listOf(birthday)).mode)
        assertSame(birthday, resolverAt("2026-03-14T00:00:00").resolve(listOf(birthday)).mode)
        assertSame(birthday, resolverAt("2026-03-14T23:59:59").resolve(listOf(birthday)).mode)
        assertNull(resolverAt("2026-03-15T00:00:00").resolve(listOf(birthday)).mode)
    }

    @Test
    fun leapDayModeIsActiveOnTwentyEighthInCommonYears() {
        val leap = dateMode("Leap", "02-29")
        assertSame(leap, resolverAt("2027-02-28T12:00:00").resolve(listOf(leap)).mode)
        assertSame(leap, resolverAt("2026-02-28T23:59:59").resolve(listOf(leap)).mode)
        assertNull(resolverAt("2026-03-01T00:00:00").resolve(listOf(leap)).mode)
        assertNull(resolverAt("2027-03-01T00:00:00").resolve(listOf(leap)).mode)
    }

    @Test
    fun leapDayModeIsActiveOnlyOnTwentyNinthInLeapYears() {
        val leap = dateMode("Leap", "02-29")
        for (year in listOf(2024, 2028)) {
            val r = { time: String -> resolverAt("$year-$time", buildYear = 2024).resolve(listOf(leap)).mode }
            assertNull("$year 28 Feb", r("02-28T23:59:59"))
            assertSame("$year 29 Feb start", leap, r("02-29T00:00:00"))
            assertSame("$year 29 Feb end", leap, r("02-29T23:59:59"))
            assertNull("$year 1 Mar", r("03-01T00:00:00"))
        }
    }

    @Test
    fun rangeWithinYearIsActive() {
        val christmas = rangeMode("Christmas", "12-01", "12-26")
        assertSame(christmas, resolverAt("2026-12-10T09:00:00").resolve(listOf(christmas)).mode)
        assertNull(resolverAt("2026-12-27T00:00:00").resolve(listOf(christmas)).mode)
    }

    @Test
    fun rangeAcrossNewYearIsActive() {
        val holidays = rangeMode("Holidays", "12-20", "01-06")
        assertSame(holidays, resolverAt("2027-01-03T09:00:00").resolve(listOf(holidays)).mode)
        assertSame(holidays, resolverAt("2026-12-31T23:59:59").resolve(listOf(holidays)).mode)
        assertSame(holidays, resolverAt("2027-01-01T00:00:00").resolve(listOf(holidays)).mode)
        assertSame(holidays, resolverAt("2027-01-06T23:59:59").resolve(listOf(holidays)).mode)
        assertNull(resolverAt("2027-01-07T00:00:00").resolve(listOf(holidays)).mode)
        assertNull(resolverAt("2026-12-19T23:59:59").resolve(listOf(holidays)).mode)
    }

    @Test
    fun birthdayDuringChristmasWinsByPriority() {
        val christmas = rangeMode("Christmas", "12-01", "12-26", priority = 10, order = 0)
        val bday = dateMode("Birthday", "12-20", priority = 20, order = 1)
        val modes = listOf(christmas, bday)
        assertSame(bday, resolverAt("2026-12-20T09:00:00").resolve(modes).mode)
        assertSame(christmas, resolverAt("2026-12-21T00:00:00").resolve(modes).mode)
        assertSame(christmas, resolverAt("2026-12-19T23:59:59").resolve(modes).mode)
    }

    @Test
    fun equalPriorityGoesToLowerOrder() {
        val second = dateMode("Second", "05-01", priority = 5, order = 1)
        val first = dateMode("First", "05-01", priority = 5, order = 0)
        val state = resolverAt("2026-05-01T12:00:00").resolve(listOf(second, first))
        assertSame(first, state.mode)
    }

    @Test
    fun equalPriorityAndOrderGoesToFirstListed() {
        val a = dateMode("A", "05-01", priority = 5)
        val b = dateMode("B", "05-01", priority = 5)
        assertSame(a, resolverAt("2026-05-01T12:00:00").resolve(listOf(a, b)).mode)
    }

    @Test
    fun noModesMeansNoneActive() {
        val state = resolverAt("2026-05-01T12:00:00").resolve(emptyList())
        assertNull(state.mode)
        assertEquals(ModeSource.NONE, state.source)
        assertTrue(state.clockValid)
    }

    @Test
    fun modeStartsWhileRunning() {
        val clock = MutableClock(at("2026-03-13T23:59:59"))
        val resolver = resolver(clock)
        val before = resolver.resolve(listOf(birthday))
        assertNull(before.mode)
        assertEquals(at("2026-03-14T00:00:00"), before.nextEvaluation)
        clock.now = before.nextEvaluation
        val after = resolver.resolve(listOf(birthday))
        assertSame(birthday, after.mode)
        assertEquals(at("2026-03-15T00:00:00"), after.nextEvaluation)
    }

    @Test
    fun nextEvaluationIsNextMidnightEvenAtMidnight() {
        val state = resolverAt("2026-06-10T00:00:00").resolve(emptyList())
        assertEquals(at("2026-06-11T00:00:00"), state.nextEvaluation)
        assertEquals(at("2026-06-10T00:00:00"), state.evaluatedAt)
    }

    @Test
    fun nextEvaluationHandlesShortDstDay() {
        // Europe/Lisbon moves from 01:00 to 02:00 on 2026-03-29, a 23-hour day.
        val state = resolverAt("2026-03-29T10:00:00").resolve(emptyList())
        assertEquals(at("2026-03-30T00:00:00"), state.nextEvaluation)
        val dayLength = Duration.between(at("2026-03-29T00:00:00"), state.nextEvaluation)
        assertEquals(Duration.ofHours(23), dayLength)
    }

    @Test
    fun nextEvaluationHandlesLongDstDay() {
        // Europe/Lisbon moves from 02:00 back to 01:00 on 2026-10-25, a 25-hour day.
        val state = resolverAt("2026-10-25T10:00:00").resolve(emptyList())
        val dayLength = Duration.between(at("2026-10-25T00:00:00"), state.nextEvaluation)
        assertEquals(Duration.ofHours(25), dayLength)
    }

    @Test
    fun timeZoneFromClockDecidesLocalDate() {
        val instant = ZonedDateTime.of(2026, 3, 14, 2, 0, 0, 0, ZoneOffset.UTC).toInstant()
        val utc = resolver(FrameClock { instant.atZone(ZoneOffset.UTC) }).resolve(listOf(birthday))
        val newYork = ZoneId.of("America/New_York")
        val ny = resolver(FrameClock { instant.atZone(newYork) }).resolve(listOf(birthday))
        assertSame(birthday, utc.mode)
        assertNull(ny.mode)
        assertEquals(ZonedDateTime.of(2026, 3, 14, 0, 0, 0, 0, newYork), ny.nextEvaluation)
    }

    @Test
    fun clockBeforeBuildYearIsInvalid() {
        val state = resolverAt("2010-01-01T00:00:00").resolve(listOf(dateMode("New year", "01-01")))
        assertNull(state.mode)
        assertEquals(ModeSource.INVALID_CLOCK, state.source)
        assertFalse(state.clockValid)
        assertEquals(at("2010-01-02T00:00:00"), state.nextEvaluation)
    }

    @Test
    fun buildYearBoundary() {
        val newYear = dateMode("New year", "01-01")
        val eve = dateMode("Eve", "12-31")
        val modes = listOf(newYear, eve)
        val before = resolverAt("2025-12-31T23:59:59").resolve(modes)
        assertFalse(before.clockValid)
        assertNull(before.mode)
        val after = resolverAt("2026-01-01T00:00:00").resolve(modes)
        assertTrue(after.clockValid)
        assertSame(newYear, after.mode)
    }

    @Test
    fun invalidClockBeatsOverride() {
        val clock = FrameClock { at("2010-01-01T12:00:00") }
        val r = resolver(clock)
        val state = r.resolve(listOf(birthday), r.override(birthday.name))
        assertNull(state.mode)
        assertEquals(ModeSource.INVALID_CLOCK, state.source)
    }

    @Test
    fun overrideTestsModeBeforeTheDayUntilMidnight() {
        val clock = MutableClock(at("2026-03-01T15:30:00"))
        val r = resolver(clock)
        val override = r.override(birthday.name)
        assertEquals(at("2026-03-02T00:00:00").toInstant(), override.expiresAt)

        val during = r.resolve(listOf(birthday), override)
        assertSame(birthday, during.mode)
        assertEquals(ModeSource.OVERRIDE, during.source)

        clock.now = at("2026-03-01T23:59:59")
        assertSame(birthday, r.resolve(listOf(birthday), override).mode)

        clock.now = at("2026-03-02T00:00:00")
        val expired = r.resolve(listOf(birthday), override)
        assertNull(expired.mode)
        assertEquals(ModeSource.NONE, expired.source)
    }

    @Test
    fun overrideToNoModeSuppressesDateRuleUntilMidnight() {
        val clock = MutableClock(at("2026-03-14T08:00:00"))
        val r = resolver(clock)
        val override = r.override(null)
        val during = r.resolve(listOf(birthday), override)
        assertNull(during.mode)
        assertEquals(ModeSource.OVERRIDE, during.source)

        clock.now = at("2026-03-15T00:00:00")
        val birthdayRange = rangeMode("Week", "03-14", "03-20")
        val after = r.resolve(listOf(birthdayRange), override)
        assertSame(birthdayRange, after.mode)
        assertEquals(ModeSource.DATE_RULE, after.source)
    }

    @Test
    fun overrideBeatsHigherPriorityDateRule() {
        val christmas = rangeMode("Christmas", "12-01", "12-26", priority = 10)
        val low = dateMode("Low", "06-01", priority = 0, order = 1)
        val r = resolverAt("2026-12-20T10:00:00")
        val state = r.resolve(listOf(christmas, low), r.override("Low"))
        assertSame(low, state.mode)
        assertEquals(ModeSource.OVERRIDE, state.source)
    }

    @Test
    fun overrideOfUnknownModeFallsBackToDateRules() {
        val r = resolverAt("2026-03-14T10:00:00")
        val state = r.resolve(listOf(birthday), r.override("Removed mode"))
        assertSame(birthday, state.mode)
        assertEquals(ModeSource.DATE_RULE, state.source)
    }

    @Test
    fun overrideIsNotInEffectBeforeItWasSet() {
        val override = ManualOverride.startingAt(birthday.name, at("2026-03-01T15:00:00"))
        val earlier = resolverAt("2026-03-01T14:59:59").resolve(listOf(birthday), override)
        assertNull(earlier.mode)
        assertEquals(ModeSource.NONE, earlier.source)
    }

    @Test
    fun overrideExpiryUsesZoneWhereItWasSet() {
        val override = ManualOverride.startingAt(null, at("2026-03-29T10:00:00"))
        assertEquals(at("2026-03-30T00:00:00").toInstant(), override.expiresAt)
        assertTrue(override.isInEffect(at("2026-03-29T23:59:59").toInstant()))
        assertFalse(override.isInEffect(at("2026-03-30T00:00:00").toInstant()))
    }
}
