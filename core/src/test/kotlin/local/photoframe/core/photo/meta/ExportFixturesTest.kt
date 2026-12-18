package local.photoframe.core.photo.meta

import local.photoframe.core.photo.Orientation
import local.photoframe.core.testing.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * Reads the fixtures in the layout of real exported photos (task 2.4,
 * decision D-020), made by scripts/fixtures/make_export_fixtures.py.
 */
class ExportFixturesTest {
    private fun read(name: String) = PhotoMetadataReader.read(Fixtures.bytes("fixtures/exports/$name.jpg"))

    @Test
    fun onePersonGivesTheKeywordDateAndNormalOrientation() {
        val meta = read("one-person")
        assertEquals(setOf("sam"), meta.keywords)
        assertEquals(LocalDateTime.of(2026, 11, 27, 18, 4, 28), meta.captureDateTime)
        assertEquals(Orientation.NORMAL, meta.orientation)
        assertTrue(meta.warnings.isEmpty())
    }

    @Test
    fun twoPeopleGiveBothKeywords() {
        assertEquals(setOf("sam", "alex"), read("two-people").keywords)
    }

    @Test
    fun accentedNamesAreKept() {
        assertEquals(setOf("jos\u00e9", "in\u00eas"), read("accented-name").keywords)
    }

    @Test
    fun hierarchicalSubjectIsIgnoredAndDcSubjectUsed() {
        assertEquals(setOf("sam", "family"), read("hierarchical").keywords)
    }

    @Test
    fun noKeywordsGivesAnEmptySetAndTheDate() {
        val meta = read("no-keywords")
        assertTrue(meta.keywords.isEmpty())
        assertEquals(LocalDateTime.of(2026, 11, 27, 18, 9, 41), meta.captureDateTime)
        assertTrue(meta.warnings.isEmpty())
    }

    @Test
    fun noDateGivesAnUnknownDate() {
        val meta = read("no-date")
        assertEquals(setOf("alex"), meta.keywords)
        assertNull(meta.captureDateTime)
    }
}
