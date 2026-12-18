package local.photoframe.core.night

import local.photoframe.core.config.NightPeriod
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Whether it is night now, and when that next changes. */
data class NightState(
    val isNight: Boolean,
    /** The next night start (if not night) or end (if night); null without a night period. */
    val nextTransition: ZonedDateTime?,
)

/**
 * The night period schedule (kiosk spec, design D8). All times are computed in
 * the zone of the given time, which is the [local.photoframe.core.time.FrameClock] zone.
 *
 * Each night is one interval of instants, from its start (inclusive) to its
 * end (exclusive). A night that starts later in the day than it ends
 * continues to the next day. On a daylight-saving day, a start or end that
 * falls in the skipped hour moves to the end of the gap (02:30 becomes 03:00
 * in Europe/Madrid), and one that falls in the repeated hour uses its first
 * occurrence, so a night begins and ends exactly once. When that makes one
 * night end exactly where the next begins, the two count as one night.
 */
object NightSchedule {
    /** How long the screen stays on after a power-button press at night. */
    val WAKE_DURATION: Duration = Duration.ofMinutes(5)

    fun state(
        period: NightPeriod?,
        now: ZonedDateTime,
    ): NightState {
        if (period == null) return NightState(isNight = false, nextTransition = null)
        val today = now.toLocalDate()
        var current = containing(period, now)
        if (current != null) {
            // Nights never overlap but can abut after a gap; follow them to the real end.
            while (true) current = containing(period, current!!.end) ?: break
            return NightState(isNight = true, nextTransition = current!!.end)
        }
        val nextStart =
            (-1L..2L)
                .mapNotNull { night(period, today.plusDays(it), now.zone)?.start }
                .filter { it.isAfter(now) }
                .minWithOrNull(Comparator { a, b -> a.toInstant().compareTo(b.toInstant()) })
        return NightState(isNight = false, nextTransition = nextStart)
    }

    /**
     * When the screen should turn off again after a power-button press at
     * [pressedAt]: [WAKE_DURATION] later. Returns null when it isn't night or
     * the night ends first (at or before that time), since the screen then
     * simply stays on.
     */
    fun wakeScreenOffAt(
        period: NightPeriod?,
        pressedAt: ZonedDateTime,
    ): ZonedDateTime? {
        val state = state(period, pressedAt)
        val end = state.nextTransition
        if (!state.isNight || end == null) return null
        val offAt = pressedAt.plus(WAKE_DURATION)
        return if (offAt.isBefore(end)) offAt else null
    }

    private class Night(
        val start: ZonedDateTime,
        val end: ZonedDateTime,
    )

    /** The night that contains [time], if any. */
    private fun containing(
        period: NightPeriod,
        time: ZonedDateTime,
    ): Night? {
        val date = time.toLocalDate()
        return listOf(date.minusDays(1), date)
            .mapNotNull { night(period, it, time.zone) }
            .firstOrNull { !time.isBefore(it.start) && time.isBefore(it.end) }
    }

    /** The night that starts on [date], or null if daylight saving leaves it empty. */
    private fun night(
        period: NightPeriod,
        date: LocalDate,
        zone: ZoneId,
    ): Night? {
        require(period.start != period.end) { "night start equals end: ${period.start}" }
        val start = resolve(date, period.start, zone)
        val endDate = if (period.end.isAfter(period.start)) date else date.plusDays(1)
        val end = resolve(endDate, period.end, zone)
        return if (end.isAfter(start)) Night(start, end) else null
    }

    /**
     * [date] at [time] in [zone]. A time in a spring-forward gap resolves to
     * the end of the gap; a time in a fall-back overlap to its first occurrence.
     */
    private fun resolve(
        date: LocalDate,
        time: LocalTime,
        zone: ZoneId,
    ): ZonedDateTime {
        val local = LocalDateTime.of(date, time)
        val rules = zone.rules
        if (rules.getValidOffsets(local).isEmpty()) {
            val gap = rules.getTransition(local)
            return ZonedDateTime.ofInstant(gap.instant, zone)
        }
        return ZonedDateTime.ofLocal(local, zone, null)
    }
}
