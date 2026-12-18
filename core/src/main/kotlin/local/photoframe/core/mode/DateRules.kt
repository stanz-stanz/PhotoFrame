package local.photoframe.core.mode

import local.photoframe.core.config.DateRule
import java.time.LocalDate
import java.time.Month
import java.time.MonthDay

/**
 * Matches `MM-DD` date rules against a local date (modes spec, design D10).
 * Mode rules and photo-filter capture ranges use the same logic.
 */
object DateRules {
    private val LEAP_DAY: MonthDay = MonthDay.of(Month.FEBRUARY, 29)
    private val FEB_28: MonthDay = MonthDay.of(Month.FEBRUARY, 28)

    /** True when [rule] applies on [date]. */
    fun matches(
        rule: DateRule,
        date: LocalDate,
    ): Boolean =
        when (rule) {
            is DateRule.SingleDate -> inRange(rule.date, rule.date, date)
            is DateRule.DateRange -> inRange(rule.from, rule.to, date)
        }

    /**
     * True when [date] falls in the inclusive range [from]..[to]. When [from]
     * is later than [to], the range continues past 31 December. In a year with
     * no 29 February, an endpoint of `02-29` counts as `02-28`.
     */
    fun inRange(
        from: MonthDay,
        to: MonthDay,
        date: LocalDate,
    ): Boolean {
        // Decide the wrap before mapping 02-29, or `02-29..02-28` would shrink to one day in common years.
        val wraps = from > to
        val start = inYear(from, date)
        val end = inYear(to, date)
        val day = MonthDay.from(date)
        return if (wraps) {
            day >= start || day <= end
        } else {
            day >= start && day <= end
        }
    }

    private fun inYear(
        monthDay: MonthDay,
        date: LocalDate,
    ): MonthDay = if (monthDay == LEAP_DAY && !date.isLeapYear) FEB_28 else monthDay
}
