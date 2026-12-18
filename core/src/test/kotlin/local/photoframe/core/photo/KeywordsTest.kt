package local.photoframe.core.photo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeywordsTest {
    @Test
    fun caseAndSurroundingSpacesAreIgnored() {
        assertEquals("sam", Keywords.normalize("  Sam "))
    }

    @Test
    fun decomposedAndComposedAccentsCompareEqual() {
        val decomposed = "Jose\u0301"
        val composed = "Jos\u00e9"
        assertEquals(Keywords.normalize(composed), Keywords.normalize(decomposed))
    }

    @Test
    fun blankKeywordIsDropped() {
        assertNull(Keywords.normalize("   "))
        assertEquals(setOf("sam"), Keywords.normalizeAll(listOf("Sam", " ", "SAM")))
    }

    @Test
    fun invalidOrientationFallsBackToNormal() {
        assertEquals(Orientation.NORMAL, Orientation.sanitize(0))
        assertEquals(Orientation.NORMAL, Orientation.sanitize(9))
        assertEquals(Orientation.NORMAL, Orientation.sanitize(null))
        assertEquals(6, Orientation.sanitize(6))
    }
}
