package local.photoframe.core.slideshow

import local.photoframe.core.photo.PhotoEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class ShufflePlaylistTest {
    private fun playlist(seed: Long): ShufflePlaylist<String> = ShufflePlaylist(Random(seed)) { it }

    private fun names(
        count: Int,
        prefix: String = "p",
    ): List<String> = (1..count).map { "$prefix$it.jpg" }

    private fun ShufflePlaylist<String>.take(count: Int): List<String> = (1..count).map { requireNotNull(next()) }

    private fun assertPermutation(
        expected: List<String>,
        actual: List<String>,
    ) {
        assertEquals(expected.size, actual.size)
        assertEquals(expected.toSet(), actual.toSet())
        assertEquals(actual.size, actual.toSet().size)
    }

    @Test
    fun fullCycleShowsEachOfFiftyPhotosOnce() {
        val selection = names(50)
        val list = playlist(1)
        list.setSelection(selection)
        assertPermutation(selection, list.take(50))
    }

    @Test
    fun newCycleDoesNotStartWithLastPhotoOfPreviousCycle() {
        for (seed in 0L until 200L) {
            val list = playlist(seed)
            list.setSelection(names(2))
            val shown = list.take(20)
            for (i in 1 until shown.size) assertNotEquals("seed $seed index $i", shown[i - 1], shown[i])
        }
    }

    @Test
    fun selectionOfOnePhotoKeepsReturningIt() {
        val list = playlist(3)
        list.setSelection(listOf("only.jpg"))
        assertEquals(List(5) { "only.jpg" }, list.take(5))
    }

    @Test
    fun emptySelectionReturnsNothing() {
        val list = playlist(4)
        assertNull(list.next())
        list.setSelection(emptyList())
        assertNull(list.next())
        assertNull(list.next())
    }

    @Test
    fun selectionChangeTakesEffectAtNextItem() {
        val list = playlist(5)
        list.setSelection(names(10, "all"))
        val current = list.next()
        val birthday = names(3, "birthday")
        list.setSelection(birthday)
        assertEquals(10, list.size)
        assertTrue(current!!.startsWith("all"))
        assertPermutation(birthday, list.take(3))
        assertEquals(3, list.size)
    }

    @Test
    fun lastSelectionBeforeNextItemWins() {
        val list = playlist(6)
        list.setSelection(names(4, "a"))
        list.setSelection(names(4, "b"))
        assertTrue(list.take(4).all { it.startsWith("b") })
    }

    @Test
    fun sameSelectionInAnotherOrderKeepsCycleProgress() {
        val selection = names(20)
        val list = playlist(7)
        list.setSelection(selection)
        val first = list.take(8)
        list.setSelection(selection.reversed())
        val rest = list.take(12)
        assertPermutation(selection, first + rest)
    }

    @Test
    fun sameSelectionReturnsNewestInstances() {
        val old = PhotoEntry("a.jpg", 1, 1, emptySet(), null)
        val updated = old.copy(keywords = setOf("sam"))
        val list = ShufflePlaylist<PhotoEntry>(Random(8)) { it.relativePath }
        list.setSelection(listOf(old, PhotoEntry("b.jpg", 1, 1, emptySet(), null)))
        val shown = list.next()!!
        list.setSelection(listOf(updated, PhotoEntry("b.jpg", 1, 1, emptySet(), null)))
        val second = list.next()!!
        assertNotEquals(shown.relativePath, second.relativePath)
        val third = list.next()!!
        val fourth = list.next()!!
        val a = listOf(third, fourth).first { it.relativePath == "a.jpg" }
        assertSame(updated, a)
    }

    @Test
    fun changedSelectionDoesNotRepeatItemJustShown() {
        for (seed in 0L until 200L) {
            val list = playlist(seed)
            list.setSelection(listOf("x.jpg", "y.jpg", "z.jpg"))
            val shown = requireNotNull(list.next())
            val other = if (shown == "x.jpg") "y.jpg" else "x.jpg"
            list.setSelection(listOf(shown, other))
            assertEquals("seed $seed", other, list.next())
        }
    }

    @Test
    fun emptySelectionThenNonEmptyResumes() {
        val list = playlist(9)
        list.setSelection(names(3))
        list.next()
        list.setSelection(emptyList())
        assertNull(list.next())
        list.setSelection(names(3))
        assertPermutation(names(3), list.take(3))
    }

    @Test
    fun duplicatePathsAreShownOncePerCycle() {
        val list = playlist(10)
        list.setSelection(listOf("a.jpg", "b.jpg", "a.jpg", "c.jpg"))
        assertPermutation(listOf("a.jpg", "b.jpg", "c.jpg"), list.take(3))
        assertEquals(3, list.size)
    }

    @Test
    fun sameSeedGivesSameSequence() {
        val first = playlist(11).apply { setSelection(names(30)) }.take(90)
        val second = playlist(11).apply { setSelection(names(30)) }.take(90)
        assertEquals(first, second)
    }

    @Test
    fun everyCycleIsPermutationWithoutBoundaryRepeatOverManySeeds() {
        for (seed in 0L until 500L) {
            val size = 1 + (seed % 60).toInt()
            val selection = names(size)
            val list = playlist(seed)
            list.setSelection(selection)
            var previous: String? = null
            repeat(3) { cycle ->
                val shown = list.take(size)
                assertPermutation(selection, shown)
                if (size > 1 && previous != null) {
                    assertNotEquals("seed $seed size $size cycle $cycle", previous, shown.first())
                }
                previous = shown.last()
            }
        }
    }

    @Test
    fun tenThousandItemCycleIsPermutation() {
        val selection = names(10_000)
        val list = playlist(12)
        list.setSelection(selection)
        val firstCycle = list.take(10_000)
        assertPermutation(selection, firstCycle)
        val secondCycle = list.take(10_000)
        assertPermutation(selection, secondCycle)
        assertNotEquals(firstCycle.last(), secondCycle.first())
    }
}
