package local.photoframe.core.mode

import local.photoframe.core.config.DateRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.MonthDay

class DateRulesTest {
    private fun md(text: String): MonthDay = MonthDay.parse("--$text")

    private fun single(text: String): DateRule = DateRule.SingleDate(md(text))

    private fun range(
        from: String,
        to: String,
    ): DateRule = DateRule.DateRange(md(from), md(to))

    private fun date(text: String): LocalDate = LocalDate.parse(text)

    @Test
    fun singleDateMatchesOnlyThatDay() {
        val rule = single("03-14")
        assertTrue(DateRules.matches(rule, date("2026-03-14")))
        assertFalse(DateRules.matches(rule, date("2026-03-13")))
        assertFalse(DateRules.matches(rule, date("2026-03-15")))
    }

    @Test
    fun singleDateRecursEveryYear() {
        val rule = single("03-14")
        assertTrue(DateRules.matches(rule, date("2027-03-14")))
        assertTrue(DateRules.matches(rule, date("2030-03-14")))
    }

    @Test
    fun leapDayMatchesTwentyEighthInCommonYears() {
        val rule = single("02-29")
        for (year in listOf(2026, 2027)) {
            assertTrue("$year-02-28", DateRules.matches(rule, LocalDate.of(year, 2, 28)))
            assertFalse("$year-03-01", DateRules.matches(rule, LocalDate.of(year, 3, 1)))
            assertFalse("$year-02-27", DateRules.matches(rule, LocalDate.of(year, 2, 27)))
        }
    }

    @Test
    fun leapDayMatchesOnlyTwentyNinthInLeapYears() {
        val rule = single("02-29")
        for (year in listOf(2024, 2028)) {
            assertFalse("$year-02-28", DateRules.matches(rule, LocalDate.of(year, 2, 28)))
            assertTrue("$year-02-29", DateRules.matches(rule, LocalDate.of(year, 2, 29)))
            assertFalse("$year-03-01", DateRules.matches(rule, LocalDate.of(year, 3, 1)))
        }
    }

    @Test
    fun rangeWithinYearIsInclusive() {
        val rule = range("12-01", "12-26")
        assertTrue(DateRules.matches(rule, date("2026-12-01")))
        assertTrue(DateRules.matches(rule, date("2026-12-10")))
        assertTrue(DateRules.matches(rule, date("2026-12-26")))
        assertFalse(DateRules.matches(rule, date("2026-11-30")))
        assertFalse(DateRules.matches(rule, date("2026-12-27")))
    }

    @Test
    fun rangeAcrossNewYearMatchesBothSides() {
        val rule = range("12-20", "01-06")
        assertTrue(DateRules.matches(rule, date("2026-12-20")))
        assertTrue(DateRules.matches(rule, date("2026-12-31")))
        assertTrue(DateRules.matches(rule, date("2027-01-01")))
        assertTrue(DateRules.matches(rule, date("2027-01-03")))
        assertTrue(DateRules.matches(rule, date("2027-01-06")))
        assertFalse(DateRules.matches(rule, date("2027-01-07")))
        assertFalse(DateRules.matches(rule, date("2026-12-19")))
        assertFalse(DateRules.matches(rule, date("2026-06-15")))
    }

    @Test
    fun oneDayRangeMatchesOnlyThatDay() {
        val rule = range("07-04", "07-04")
        assertTrue(DateRules.matches(rule, date("2026-07-04")))
        assertFalse(DateRules.matches(rule, date("2026-07-05")))
    }

    @Test
    fun rangeEndingOnLeapDayEndsOnTwentyEighthInCommonYears() {
        val rule = range("02-20", "02-29")
        assertTrue(DateRules.matches(rule, date("2027-02-28")))
        assertFalse(DateRules.matches(rule, date("2027-03-01")))
        assertTrue(DateRules.matches(rule, date("2028-02-29")))
        assertFalse(DateRules.matches(rule, date("2028-03-01")))
    }

    @Test
    fun rangeStartingOnLeapDayStartsOnTwentyEighthInCommonYears() {
        val rule = range("02-29", "03-05")
        assertTrue(DateRules.matches(rule, date("2026-02-28")))
        assertFalse(DateRules.matches(rule, date("2026-02-27")))
        assertFalse(DateRules.matches(rule, date("2024-02-28")))
        assertTrue(DateRules.matches(rule, date("2024-02-29")))
        assertTrue(DateRules.matches(rule, date("2024-03-05")))
    }

    @Test
    fun leapDayOnlyRangeBehavesLikeSingleLeapDay() {
        val rule = range("02-29", "02-29")
        assertTrue(DateRules.matches(rule, date("2027-02-28")))
        assertFalse(DateRules.matches(rule, date("2028-02-28")))
        assertTrue(DateRules.matches(rule, date("2028-02-29")))
    }

    @Test
    fun wrapRangeFromLeapDayMatchesEveryDayInLeapAndCommonYears() {
        val rule = range("02-29", "02-28")
        for (year in listOf(2027, 2028)) {
            var day = LocalDate.of(year, 1, 1)
            while (day.year == year) {
                assertTrue(day.toString(), DateRules.matches(rule, day))
                day = day.plusDays(1)
            }
        }
    }

    @Test
    fun fullYearWrapRangeMatchesEveryDay() {
        val rule = range("01-02", "01-01")
        var day = date("2028-01-01")
        while (day.year == 2028) {
            assertTrue(day.toString(), DateRules.matches(rule, day))
            day = day.plusDays(1)
        }
    }
}
