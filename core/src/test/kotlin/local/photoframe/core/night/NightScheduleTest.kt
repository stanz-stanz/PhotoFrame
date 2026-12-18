package local.photoframe.core.night

import local.photoframe.core.config.NightPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class NightScheduleTest {
    @Test
    fun bootAtTwoInsideNightAcrossMidnight() {
        val state = NightSchedule.state(OVERNIGHT, at("2027-01-12T02:00"))
        assertTrue(state.isNight)
        assertEquals(at("2027-01-12T07:00"), state.nextTransition)
    }

    @Test
    fun exactlyStartIsNight() {
        val state = NightSchedule.state(OVERNIGHT, at("2027-01-12T23:00"))
        assertTrue(state.isNight)
        assertEquals(at("2027-01-13T07:00"), state.nextTransition)
    }

    @Test
    fun exactlyEndIsDay() {
        val state = NightSchedule.state(OVERNIGHT, at("2027-01-12T07:00"))
        assertFalse(state.isNight)
        assertEquals(at("2027-01-12T23:00"), state.nextTransition)
    }

    @Test
    fun secondBeforeStartIsDay() {
        val state = NightSchedule.state(OVERNIGHT, at("2027-01-12T22:59:59"))
        assertFalse(state.isNight)
        assertEquals(at("2027-01-12T23:00"), state.nextTransition)
    }

    @Test
    fun sameDayPeriod() {
        val period = NightPeriod(LocalTime.of(1, 0), LocalTime.of(5, 0))
        assertEquals(NightState(false, at("2027-01-13T01:00")), NightSchedule.state(period, at("2027-01-12T23:30")))
        assertEquals(NightState(true, at("2027-01-13T05:00")), NightSchedule.state(period, at("2027-01-13T01:00")))
        assertEquals(NightState(true, at("2027-01-13T05:00")), NightSchedule.state(period, at("2027-01-13T04:59:59")))
        assertEquals(NightState(false, at("2027-01-14T01:00")), NightSchedule.state(period, at("2027-01-13T05:00")))
    }

    @Test
    fun noPeriodIsNeverNight() {
        assertEquals(NightState(false, null), NightSchedule.state(null, at("2027-01-12T02:00")))
        assertNull(NightSchedule.wakeScreenOffAt(null, at("2027-01-12T02:00")))
    }

    @Test
    fun springForwardNightIsSevenHours() {
        val start = at("2027-03-27T23:00")
        assertEquals(ZoneOffset.ofHours(1), start.offset)
        val state = NightSchedule.state(OVERNIGHT, start)
        assertTrue(state.isNight)
        val end = state.nextTransition!!
        assertEquals(LocalDateTime.parse("2027-03-28T07:00"), end.toLocalDateTime())
        assertEquals(ZoneOffset.ofHours(2), end.offset)
        assertEquals(Duration.ofHours(7), Duration.between(start, end))
        assertTrue(NightSchedule.state(OVERNIGHT, at("2027-03-28T03:00")).isNight)
    }

    @Test
    fun fallBackNightIsNineHours() {
        val start = at("2027-10-30T23:00")
        assertEquals(ZoneOffset.ofHours(2), start.offset)
        val state = NightSchedule.state(OVERNIGHT, start)
        assertTrue(state.isNight)
        val end = state.nextTransition!!
        assertEquals(LocalDateTime.parse("2027-10-31T07:00"), end.toLocalDateTime())
        assertEquals(ZoneOffset.ofHours(1), end.offset)
        assertEquals(Duration.ofHours(9), Duration.between(start, end))
        val secondTwoThirty = at("2027-10-31T02:30").withLaterOffsetAtOverlap()
        assertEquals(ZoneOffset.ofHours(1), secondTwoThirty.offset)
        assertEquals(NightState(true, end), NightSchedule.state(OVERNIGHT, secondTwoThirty))
    }

    @Test
    fun startInSpringGapMovesToGapEnd() {
        val state = NightSchedule.state(GAP_START, at("2026-03-29T01:59"))
        assertFalse(state.isNight)
        assertEquals(OffsetDateTime.parse("2026-03-29T03:00+02:00"), state.nextTransition!!.toOffsetDateTime())
        assertTrue(NightSchedule.state(GAP_START, at("2026-03-29T03:00")).isNight)
    }

    @Test
    fun endInSpringGapMovesToGapEnd() {
        val state = NightSchedule.state(GAP_END, at("2026-03-28T23:00"))
        assertTrue(state.isNight)
        assertEquals(OffsetDateTime.parse("2026-03-29T03:00+02:00"), state.nextTransition!!.toOffsetDateTime())
        assertFalse(NightSchedule.state(GAP_END, at("2026-03-29T03:00")).isNight)
    }

    @Test
    fun startInAutumnOverlapUsesFirstOccurrence() {
        val state = NightSchedule.state(GAP_START, at("2026-10-25T01:00"))
        assertFalse(state.isNight)
        assertEquals(OffsetDateTime.parse("2026-10-25T02:30+02:00"), state.nextTransition!!.toOffsetDateTime())
        val second = at("2026-10-25T02:30").withLaterOffsetAtOverlap()
        assertEquals(ZoneOffset.ofHours(1), second.offset)
        val during = NightSchedule.state(GAP_START, second)
        assertTrue(during.isNight)
        assertEquals(at("2026-10-25T06:00"), during.nextTransition)
    }

    @Test
    fun endInAutumnOverlapUsesFirstOccurrence() {
        val state = NightSchedule.state(GAP_END, at("2026-10-24T23:00"))
        assertTrue(state.isNight)
        assertEquals(OffsetDateTime.parse("2026-10-25T02:30+02:00"), state.nextTransition!!.toOffsetDateTime())
        val second = at("2026-10-25T02:30").withLaterOffsetAtOverlap()
        assertEquals(NightState(false, at("2026-10-25T22:00")), NightSchedule.state(GAP_END, second))
    }

    @Test
    fun nightsThatMeetAtSpringGapCountAsOne() {
        // 03:00-02:30: on 29 March 2026 the night ends at 02:30, which is 03:00, exactly when the next begins.
        val period = NightPeriod(LocalTime.of(3, 0), LocalTime.of(2, 30))
        val state = NightSchedule.state(period, at("2026-03-28T12:00"))
        assertTrue(state.isNight)
        assertEquals(OffsetDateTime.parse("2026-03-30T02:30+02:00"), state.nextTransition!!.toOffsetDateTime())
        assertTrue(NightSchedule.state(period, at("2026-03-29T03:00")).isNight)
    }

    @Test
    fun stateFlipsExactlyAtReportedTransitionsAcrossDstDays() {
        val periods =
            listOf(
                OVERNIGHT,
                NightPeriod(LocalTime.of(1, 0), LocalTime.of(5, 0)),
                NightPeriod(LocalTime.of(2, 30), LocalTime.of(6, 0)),
                NightPeriod(LocalTime.of(22, 0), LocalTime.of(2, 30)),
                NightPeriod(LocalTime.of(3, 0), LocalTime.of(2, 30)),
            )
        val sweeps =
            listOf("2026-03-27T12:00", "2026-10-23T12:00", "2027-03-26T12:00", "2027-10-29T12:00").map { at(it) }
        for (period in periods) {
            for (from in sweeps) {
                var t = from
                val until = from.plusDays(4)
                while (t.isBefore(until)) {
                    val state = NightSchedule.state(period, t)
                    val next = state.nextTransition!!
                    assertTrue("$period $t", next.isAfter(t))
                    assertEquals("$period $t", state.isNight, NightSchedule.state(period, next.minusNanos(1)).isNight)
                    assertEquals("$period $next", !state.isNight, NightSchedule.state(period, next).isNight)
                    t = t.plusMinutes(7)
                }
            }
        }
    }

    @Test
    fun wakeNearNightEndStaysOn() {
        assertNull(NightSchedule.wakeScreenOffAt(OVERNIGHT, at("2027-01-12T06:58")))
        assertNull(NightSchedule.wakeScreenOffAt(OVERNIGHT, at("2027-01-12T06:55")))
        assertEquals(
            at("2027-01-12T06:59:59"),
            NightSchedule.wakeScreenOffAt(OVERNIGHT, at("2027-01-12T06:54:59")),
        )
    }

    @Test
    fun wakeAtTwoTurnsOffFiveMinutesLater() {
        assertEquals(at("2027-01-12T02:05"), NightSchedule.wakeScreenOffAt(OVERNIGHT, at("2027-01-12T02:00")))
    }

    @Test
    fun wakeDuringDayReturnsNull() {
        assertNull(NightSchedule.wakeScreenOffAt(OVERNIGHT, at("2027-01-12T12:00")))
    }

    @Test
    fun wakeAcrossSpringForwardUsesRealMinutes() {
        val press = at("2027-03-28T01:58")
        val offAt = NightSchedule.wakeScreenOffAt(OVERNIGHT, press)!!
        assertEquals(LocalDateTime.parse("2027-03-28T03:03"), offAt.toLocalDateTime())
        assertEquals(Duration.ofMinutes(5), Duration.between(press, offAt))
    }

    private companion object {
        val MADRID: ZoneId = ZoneId.of("Europe/Madrid")
        val OVERNIGHT = NightPeriod(LocalTime.of(23, 0), LocalTime.of(7, 0))
        val GAP_START = NightPeriod(LocalTime.of(2, 30), LocalTime.of(6, 0))
        val GAP_END = NightPeriod(LocalTime.of(22, 0), LocalTime.of(2, 30))

        fun at(local: String): ZonedDateTime = ZonedDateTime.of(LocalDateTime.parse(local), MADRID)
    }
}
