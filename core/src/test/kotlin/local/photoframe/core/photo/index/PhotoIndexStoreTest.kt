package local.photoframe.core.photo.index

import local.photoframe.core.photo.PhotoEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDateTime

class PhotoIndexStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    // Use times a minute apart, so file systems with coarse timestamps can't tie them.
    private var now = 1_700_000_000_000L

    private fun store(dir: File = temp.root) =
        PhotoIndexStore(dir) {
            now += 60_000L
            now
        }

    private fun entry(
        path: String,
        size: Long = 100L,
    ) = PhotoEntry(path, size, 1_600_000_000_000L, setOf("sam"), LocalDateTime.of(2019, 12, 24, 18, 30, 5), 1)

    private val sample = listOf(entry("a.jpg"), entry("2024/b.jpg", size = 7L))

    @Test
    fun savedIndexLoadsBack() {
        val s = store()
        s.save("1234-ABCD", sample)
        val loaded = s.load("1234-ABCD")
        assertEquals(sample, loaded.entries)
        assertNull(loaded.warning)
    }

    @Test
    fun saveCreatesAMissingDirectory() {
        val s = store(File(temp.root, "not/yet/there"))
        s.save("1234-ABCD", sample)
        assertEquals(sample, s.load("1234-ABCD").entries)
    }

    @Test
    fun missingFileIsNoIndexWithoutWarning() {
        val loaded = store().load("1234-ABCD")
        assertNull(loaded.entries)
        assertNull(loaded.warning)
    }

    @Test
    fun corruptFileIsNoIndexWithWarning() {
        val s = store()
        s.fileFor("1234-ABCD").writeText("{\"formatVersion\":1,\"entries\":[")
        val loaded = s.load("1234-ABCD")
        assertNull(loaded.entries)
        assertTrue(loaded.warning!!.contains("corrupt"))
    }

    @Test
    fun oldFormatVersionIsNoIndexWithWarning() {
        val s = store()
        s.fileFor("1234-ABCD").writeText("{\"formatVersion\":0,\"volume\":\"1234-ABCD\",\"entries\":[]}")
        val loaded = s.load("1234-ABCD")
        assertNull(loaded.entries)
        assertTrue(loaded.warning!!.contains("formatVersion"))
    }

    @Test
    fun invalidEntriesAreNoIndexWithWarning() {
        val s = store()
        val valid =
            "{\"path\":\"a.jpg\",\"size\":1,\"mtime\":2,\"keywords\":[],\"capture\":null,\"orientation\":1}"
        val bad =
            listOf(
                valid.replace("\"size\":1", "\"size\":\"1\""),
                valid.replace("\"size\":1", "\"size\":1.5"),
                valid.replace("\"size\":1", "\"size\":-1"),
                valid.replace("\"orientation\":1", "\"orientation\":9"),
                valid.replace("\"capture\":null", "\"capture\":\"2019-13-01T00:00:00\""),
                valid.replace("\"keywords\":[]", "\"keywords\":[1]"),
                valid.replace("\"path\":\"a.jpg\",", ""),
                "$valid,$valid",
                "[]",
            )
        for (entries in bad) {
            s.fileFor("k").writeText("{\"formatVersion\":1,\"volume\":\"k\",\"entries\":[$entries]}")
            val loaded = s.load("k")
            assertNull(entries, loaded.entries)
            assertNotNull(entries, loaded.warning)
        }
        s.fileFor("k").writeText("{\"formatVersion\":1,\"volume\":\"k\",\"entries\":[$valid]}")
        assertEquals(1, s.load("k").entries!!.size)
    }

    @Test
    fun indexForAnotherVolumeIsNotUsed() {
        val s = store()
        s.save("AAAA-1111", sample)
        s.fileFor("AAAA-1111").copyTo(s.fileFor("BBBB-2222"))
        assertNull(s.load("BBBB-2222").entries)
    }

    @Test
    fun saveLeavesNoTempFiles() {
        val s = store()
        s.save("1234-ABCD", sample)
        s.save("1234-ABCD", sample.take(1))
        assertEquals(listOf(s.fileFor("1234-ABCD").name), temp.root.list()!!.toList())
        assertEquals(sample.take(1), s.load("1234-ABCD").entries)
    }

    @Test
    fun leastRecentlyUsedVolumesBeyondThreeAreDeleted() {
        val s = store()
        s.save("A", sample)
        s.save("B", sample)
        s.save("C", sample)
        // Loading A makes B the least recently used.
        assertNotNull(s.load("A").entries)
        s.save("D", sample)
        assertEquals(listOf("D", "A", "C").map { s.fileFor(it).name }, s.indexFiles().map { it.name })
        assertNull(s.load("B").entries)
    }

    @Test
    fun otherFilesInTheDirectoryAreKept() {
        val s = store()
        val other = File(temp.root, "frame-state.json")
        other.writeText("{}")
        for (key in listOf("A", "B", "C", "D", "E")) s.save(key, sample)
        assertTrue(other.isFile)
        assertEquals(3, s.indexFiles().size)
    }

    @Test
    fun fileNamesKeepSafeCharactersAndEscapeTheRest() {
        assertEquals("photo-index-1234-ABCD.json", PhotoIndexStore.fileNameFor("1234-ABCD"))
        val names = listOf("a_b", "a.b", "a/b", "a\u00e9b", "../x").map { PhotoIndexStore.fileNameFor(it) }
        assertEquals(names.size, names.toSet().size)
        for (n in names) assertTrue(n, n.matches(Regex("[A-Za-z0-9_.-]+")) && !n.contains(".."))
        assertNotEquals(PhotoIndexStore.fileNameFor("a_b"), PhotoIndexStore.fileNameFor("a.b"))
    }

    @Test
    fun longVolumeKeysGetABoundedHashedFileName() {
        // Decision D-014: no key is refused for its length.
        val long1 = "x".repeat(500)
        val long2 = "x".repeat(499) + "y"
        val name1 = PhotoIndexStore.fileNameFor(long1)
        assertEquals("photo-index-_h".length + 64 + ".json".length, name1.length)
        assertTrue(name1.startsWith("photo-index-_h"))
        assertNotEquals(name1, PhotoIndexStore.fileNameFor(long2))
        assertEquals(name1, PhotoIndexStore.fileNameFor(long1))
        // 128 escaped characters still use the readable form.
        assertEquals("photo-index-" + "x".repeat(128) + ".json", PhotoIndexStore.fileNameFor("x".repeat(128)))
        val store = PhotoIndexStore(temp.newFolder("long"))
        store.save(long1, emptyList())
        assertEquals(emptyList<PhotoEntry>(), store.load(long1).entries)
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyVolumeKeyIsRejected() {
        PhotoIndexStore.fileNameFor("")
    }

    @Test
    fun tenThousandEntriesRoundTrip() {
        val orientations = 1..8
        val entries =
            (0 until 10_000).map { i ->
                PhotoEntry(
                    relativePath = "folder ${i % 97}/IMG_$i \"q\" \\ \u00e9\u0301.jpg",
                    sizeBytes = 1_000_000L + i,
                    modifiedMillis = 1_500_000_000_000L + i * 1_000L,
                    keywords = if (i % 3 == 0) emptySet() else setOf("sam", "jos\u00e9", "k$i", "tab\there"),
                    captureDateTime =
                        when (i % 3) {
                            0 -> null
                            1 -> LocalDateTime.of(2000 + i % 25, 1 + i % 12, 1 + i % 28, i % 24, i % 60, 0)
                            else -> LocalDateTime.of(2019, 12, 24, 18, 30, i % 60)
                        },
                    orientation = orientations.elementAt(i % 8),
                )
            }
        val s = store()
        s.save("1234-ABCD", entries)
        val bytes = s.fileFor("1234-ABCD").readBytes()
        assertEquals(entries, s.load("1234-ABCD").entries)
        // Saving what was loaded gives the same bytes.
        s.save("1234-ABCD", s.load("1234-ABCD").entries!!)
        assertArrayEquals(bytes, s.fileFor("1234-ABCD").readBytes())
    }
}
