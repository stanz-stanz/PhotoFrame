package local.photoframe.core.mode

import local.photoframe.core.config.DateRule
import local.photoframe.core.config.Effect
import local.photoframe.core.config.ModeDefinition
import local.photoframe.core.config.PhotoFilter
import local.photoframe.core.photo.PhotoEntry
import local.photoframe.core.time.FrameClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.MonthDay
import java.time.ZoneId
import java.time.ZonedDateTime

class PhotoSelectorTest {
    private fun md(text: String): MonthDay = MonthDay.parse("--$text")

    private fun photo(
        path: String,
        keywords: Set<String> = emptySet(),
        taken: String? = null,
    ) = PhotoEntry(path, 1000L, 0L, keywords, taken?.let { LocalDateTime.parse(it) })

    private fun mode(
        filter: PhotoFilter?,
        caption: String? = null,
    ) = ModeDefinition("M", DateRule.SingleDate(md("03-14")), Effect.CONFETTI, caption = caption, filter = filter)

    private fun paths(selection: PhotoSelection) = selection.photos.map { it.relativePath }

    private val sam = photo("sam.jpg", setOf("sam"), "2019-05-02T10:00:00")
    private val samXmas = photo("sam-xmas.jpg", setOf("sam", "christmas"), "2020-12-24T19:00:00")
    private val tree = photo("tree.jpg", setOf("christmas"), "2021-06-01T10:00:00")
    private val decemberUntagged = photo("dec.jpg", emptySet(), "2018-12-31T23:59:59")
    private val decemberFirst = photo("dec1.jpg", emptySet(), "2022-12-01T00:00:00")
    private val november = photo("nov.jpg", emptySet(), "2018-11-30T23:59:59")
    private val january = photo("jan.jpg", emptySet(), "2019-01-01T00:00:00")
    private val undated = photo("undated.jpg", emptySet(), null)
    private val undatedXmas = photo("undated-xmas.jpg", setOf("christmas"), null)
    private val all =
        listOf(sam, samXmas, tree, decemberUntagged, decemberFirst, november, january, undated, undatedXmas)

    @Test
    fun personFilterSelectsExactlyTaggedPhotos() {
        val selection = PhotoSelector.select(all, mode(PhotoFilter(keywords = setOf("Sam"))))
        assertEquals(listOf("sam.jpg", "sam-xmas.jpg"), paths(selection))
        assertEquals(SelectionReason.FILTERED, selection.reason)
        assertFalse(selection.usedFallback)
    }

    @Test
    fun keywordOrCaptureDateSelectsBoth() {
        val filter = PhotoFilter(setOf("christmas"), listOf(DateRule.DateRange(md("12-01"), md("12-31"))))
        val selection = PhotoSelector.select(all, mode(filter))
        assertEquals(
            listOf("sam-xmas.jpg", "tree.jpg", "dec.jpg", "dec1.jpg", "undated-xmas.jpg"),
            paths(selection),
        )
        assertFalse(selection.usedFallback)
    }

    @Test
    fun undatedPhotosMatchOnlyByKeyword() {
        val filter = PhotoFilter(captureRanges = listOf(DateRule.DateRange(md("01-01"), md("12-31"))))
        val selection = PhotoSelector.select(all, mode(filter))
        assertFalse(selection.photos.contains(undated))
        assertFalse(selection.photos.contains(undatedXmas))
        assertEquals(7, selection.photos.size)
    }

    @Test
    fun captureRangeAcrossNewYear() {
        val filter = PhotoFilter(captureRanges = listOf(DateRule.DateRange(md("12-31"), md("01-01"))))
        val selection = PhotoSelector.select(all, mode(filter))
        assertEquals(listOf("dec.jpg", "jan.jpg"), paths(selection))
    }

    @Test
    fun anyOfSeveralCaptureRangesMatches() {
        val filter =
            PhotoFilter(
                captureRanges =
                    listOf(
                        DateRule.DateRange(md("05-01"), md("05-03")),
                        DateRule.DateRange(md("11-30"), md("11-30")),
                    ),
            )
        assertEquals(listOf("sam.jpg", "nov.jpg"), paths(PhotoSelector.select(all, mode(filter))))
    }

    @Test
    fun leapDayCaptureRangeUsesCaptureYear() {
        val feb28Common = photo("feb28-2027.jpg", taken = "2027-02-28T12:00:00")
        val feb28Leap = photo("feb28-2028.jpg", taken = "2028-02-28T12:00:00")
        val feb29Leap = photo("feb29-2024.jpg", taken = "2024-02-29T12:00:00")
        val filter = PhotoFilter(captureRanges = listOf(DateRule.DateRange(md("02-29"), md("02-29"))))
        val selection = PhotoSelector.select(listOf(feb28Common, feb28Leap, feb29Leap), mode(filter))
        assertEquals(listOf("feb28-2027.jpg", "feb29-2024.jpg"), paths(selection))
    }

    @Test
    fun keywordsCompareNormalisedOnBothSides() {
        val decomposed = photo("jose.jpg", setOf("Jose\u0301 "))
        val other = photo("other.jpg", setOf("jose"))
        val filter = PhotoFilter(keywords = setOf("  JOS\u00c9"))
        assertEquals(listOf("jose.jpg"), paths(PhotoSelector.select(listOf(other, decomposed), mode(filter))))
    }

    @Test
    fun noActiveModeFallsBackToAll() {
        val selection = PhotoSelector.select(all, null)
        assertSame(all, selection.photos)
        assertEquals(SelectionReason.NO_MODE, selection.reason)
        assertTrue(selection.usedFallback)
    }

    @Test
    fun modeWithoutFilterFallsBackToAll() {
        val selection = PhotoSelector.select(all, mode(null))
        assertSame(all, selection.photos)
        assertEquals(SelectionReason.NO_FILTER, selection.reason)
        assertTrue(selection.usedFallback)
    }

    @Test
    fun emptyFilterFallsBackToAll() {
        val selection = PhotoSelector.select(all, mode(PhotoFilter()))
        assertSame(all, selection.photos)
        assertEquals(SelectionReason.NO_FILTER, selection.reason)
    }

    @Test
    fun birthdayBeforeAnyoneIsTaggedShowsAllWithCaptionAndEffect() {
        val bday = mode(PhotoFilter(keywords = setOf("Sam")), caption = "Happy birthday, Sam")
        val clock = FrameClock { ZonedDateTime.of(2026, 3, 14, 9, 0, 0, 0, ZoneId.of("Europe/Lisbon")) }
        val state = ModeResolver(clock, 2026).resolve(listOf(bday))
        val untagged = listOf(tree, decemberUntagged, undated)
        val selection = PhotoSelector.select(untagged, state.mode)
        assertSame(untagged, selection.photos)
        assertEquals(SelectionReason.NO_MATCH, selection.reason)
        assertTrue(selection.usedFallback)
        assertEquals("Happy birthday, Sam", state.mode?.caption)
        assertEquals(Effect.CONFETTI, state.mode?.effect)
    }

    @Test
    fun emptyLibraryIsReportedAsNoMatch() {
        val selection = PhotoSelector.select(emptyList(), mode(PhotoFilter(keywords = setOf("sam"))))
        assertTrue(selection.photos.isEmpty())
        assertEquals(SelectionReason.NO_MATCH, selection.reason)
    }

    @Test
    fun selectionScalesToThousandsOfPhotos() {
        val many =
            (0 until 20_000).map { i ->
                val keywords = if (i % 10 == 0) setOf("sam") else emptySet()
                PhotoEntry("p$i.jpg", 1000L, 0L, keywords, LocalDateTime.of(2020, (i % 12) + 1, 1, 0, 0))
            }
        val filter = PhotoFilter(setOf("sam"), listOf(DateRule.DateRange(md("12-01"), md("12-31"))))
        val selection = PhotoSelector.select(many, mode(filter))
        val expected = many.count { "sam" in it.keywords || it.captureDateTime?.monthValue == 12 }
        assertEquals(expected, selection.photos.size)
    }
}
