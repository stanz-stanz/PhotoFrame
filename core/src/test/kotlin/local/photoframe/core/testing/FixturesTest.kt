package local.photoframe.core.testing

import org.junit.Assert.assertEquals
import org.junit.Test

class FixturesTest {
    @Test
    fun classpathFixtureIsReadable() {
        assertEquals("classpath fixture ok", Fixtures.text("fixtures/sample.txt").trim())
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingFixtureFailsClearly() {
        Fixtures.bytes("fixtures/does-not-exist.bin")
    }
}
