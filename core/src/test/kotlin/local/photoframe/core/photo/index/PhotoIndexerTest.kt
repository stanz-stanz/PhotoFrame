package local.photoframe.core.photo.index

import local.photoframe.core.photo.meta.JpegBuilder.jpeg
import local.photoframe.core.photo.meta.JpegBuilder.xmpPacket
import local.photoframe.core.photo.meta.JpegBuilder.xmpPayload
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class PhotoIndexerTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val volume = "1234-ABCD"
    private val root by lazy { temp.newFolder("photos") }
    private val store by lazy { PhotoIndexStore(temp.newFolder("internal")) }

    /** Relative paths of every file the indexer read. */
    private val reads = ArrayList<String>()

    // Each call advances 3 ms, so durations are exact.
    private var ticks = 0L
    private val ticker = {
        ticks += 3_000_000L
        ticks
    }

    private fun indexer(failOn: String? = null) =
        PhotoIndexer(
            readMetadata = { f ->
                val rel = f.relativeTo(root).invariantSeparatorsPath
                if (rel == failOn) throw IOException("card removed")
                reads.add(rel)
                PhotoIndexer.readFile(f)
            },
            nanoTime = ticker,
        )

    // Modification times 10 s apart, whole seconds, so any file system keeps them.
    private var nextMtime = 1_600_000_000_000L

    private fun photo(
        path: String,
        vararg keywords: String,
    ): File {
        val f = File(root, path)
        requireNotNull(f.parentFile).mkdirs()
        f.writeBytes(jpeg(xmpPayload(xmpPacket(subjects = keywords.toList()))))
        nextMtime += 10_000L
        assertTrue(f.setLastModified(nextMtime))
        return f
    }

    private fun refresh(failOn: String? = null): IndexResult {
        reads.clear()
        return indexer(failOn).refresh(root, store, volume)
    }

    @Test
    fun firstScanReadsEveryPhotoAndSavesTheIndex() {
        photo("a.jpg", "Sam")
        photo("2024/b.jpg")
        val result = refresh()
        assertEquals(listOf("2024/b.jpg", "a.jpg"), reads)
        assertEquals(listOf("2024/b.jpg", "a.jpg"), result.entries.map { it.relativePath })
        assertEquals(setOf("sam"), result.entries[1].keywords)
        assertEquals(IndexStats(2, 2, 0, result.stats.durationMillis), result.stats)
        assertEquals(result.entries, store.load(volume).entries)
    }

    @Test
    fun unchangedRescanReadsNoMetadata() {
        photo("a.jpg", "Sam")
        photo("2024/b.jpg")
        val first = refresh()
        val second = refresh()
        assertEquals(emptyList<String>(), reads)
        assertEquals(first.entries, second.entries)
        assertEquals(IndexStats(2, 0, 0, second.stats.durationMillis), second.stats)
    }

    @Test
    fun addedPhotoIsReadAndDeletedPhotoIsDropped() {
        photo("a.jpg")
        val gone = photo("b.jpg")
        refresh()
        assertTrue(gone.delete())
        photo("c.jpg")
        val result = refresh()
        assertEquals(listOf("c.jpg"), reads)
        assertEquals(listOf("a.jpg", "c.jpg"), result.entries.map { it.relativePath })
        assertEquals(1, result.stats.rereadCount)
        assertEquals(1, result.stats.removedCount)
        assertEquals(2, result.stats.totalCount)
    }

    @Test
    fun photoWithChangedSizeIsRead() {
        val f = photo("a.jpg", "Sam")
        photo("b.jpg")
        refresh()
        val mtime = f.lastModified()
        f.writeBytes(jpeg(xmpPayload(xmpPacket(subjects = listOf("Sam", "Beach")))))
        assertTrue(f.setLastModified(mtime))
        val result = refresh()
        assertEquals(listOf("a.jpg"), reads)
        assertEquals(setOf("sam", "beach"), result.entries[0].keywords)
    }

    @Test
    fun photoWithChangedModificationTimeIsRead() {
        val f = photo("a.jpg")
        photo("b.jpg")
        refresh()
        assertTrue(f.setLastModified(f.lastModified() + 60_000L))
        val result = refresh()
        assertEquals(listOf("a.jpg"), reads)
        assertEquals(f.lastModified(), result.entries[0].modifiedMillis)
    }

    @Test
    fun corruptIndexTriggersFullRebuildWithWarning() {
        photo("a.jpg")
        photo("b.jpg")
        refresh()
        store.fileFor(volume).writeText("not json")
        val result = refresh()
        assertEquals(listOf("a.jpg", "b.jpg"), reads)
        assertTrue(result.storeWarning!!.contains("corrupt"))
        assertEquals(2, store.load(volume).entries!!.size)
    }

    @Test
    fun oldFormatIndexTriggersFullRebuildWithWarning() {
        photo("a.jpg")
        refresh()
        val file = store.fileFor(volume)
        file.writeText(file.readText().replace("\"formatVersion\":1", "\"formatVersion\":0"))
        val result = refresh()
        assertEquals(listOf("a.jpg"), reads)
        assertTrue(result.storeWarning!!.contains("formatVersion"))
        assertNull(refresh().storeWarning)
    }

    @Test
    fun unreadableMetadataIsIndexedWithWarningNamingTheFile() {
        val f = File(root, "sub/bad.jpg")
        requireNotNull(f.parentFile).mkdirs()
        f.writeBytes(jpeg(xmpPayload("<x:xmpmeta><broken")))
        photo("good.jpg", "Sam")
        val result = refresh()
        val bad = result.entries.single { it.relativePath == "sub/bad.jpg" }
        assertEquals(emptySet<String>(), bad.keywords)
        assertNull(bad.captureDateTime)
        assertTrue(result.warnings.isNotEmpty())
        assertTrue(result.warnings.all { it.relativePath == "sub/bad.jpg" })
    }

    @Test
    fun readErrorAbortsAndLeavesStoredIndexByteIdentical() {
        photo("a.jpg")
        photo("b.jpg")
        refresh()
        val before = store.fileFor(volume).readBytes()
        photo("c.jpg")
        photo("d.jpg")
        try {
            refresh(failOn = "d.jpg")
            throw AssertionError("expected IOException")
        } catch (expected: IOException) {
            assertEquals("card removed", expected.message)
        }
        assertEquals(listOf("c.jpg"), reads)
        assertArrayEquals(before, store.fileFor(volume).readBytes())
        assertEquals(
            listOf(store.fileFor(volume).name),
            requireNotNull(store.fileFor(volume).parentFile)
                .list()!!
                .toList(),
        )
    }

    @Test
    fun scanErrorAbortsAndLeavesStoredIndexByteIdentical() {
        photo("a.jpg")
        refresh()
        val before = store.fileFor(volume).readBytes()
        val locked = File(root, "locked")
        photo("locked/b.jpg")
        assumeTrue("can't remove read permission here", locked.setReadable(false) && locked.listFiles() == null)
        try {
            refresh()
            throw AssertionError("expected IOException")
        } catch (expected: IOException) {
            assertArrayEquals(before, store.fileFor(volume).readBytes())
        } finally {
            locked.setReadable(true)
        }
    }

    @Test
    fun missingPhotosFolderGivesEmptyLibraryAndKeepsStoredIndex() {
        photo("a.jpg")
        refresh()
        val before = store.fileFor(volume).readBytes()
        assertTrue(root.deleteRecursively())
        val result = refresh()
        assertTrue(result.rootMissing)
        assertEquals(emptyList<Any>(), result.entries)
        assertEquals(IndexStats(0, 0, 0, result.stats.durationMillis), result.stats)
        assertArrayEquals(before, store.fileFor(volume).readBytes())
    }

    @Test
    fun storedIndexIsOnlyABaselineUntilAScanConfirmsIt() {
        photo("a.jpg", "Sam")
        photo("b.jpg")
        val first = refresh()
        // Card removed: the stored entries must not be served as the library.
        val removed = File(temp.root, "photos-away")
        assertTrue(root.renameTo(removed))
        val missing = refresh()
        assertTrue(missing.rootMissing)
        assertEquals(emptyList<Any>(), missing.entries)
        assertEquals(emptyList<String>(), reads)
        // Card back: the kept index is the baseline, so nothing is read again.
        assertTrue(removed.renameTo(root))
        val back = refresh()
        assertFalse(back.rootMissing)
        assertEquals(emptyList<String>(), reads)
        assertEquals(first.entries, back.entries)
    }

    @Test
    fun unlistableRootThrowsAndKeepsStoredIndex() {
        photo("a.jpg")
        refresh()
        val before = store.fileFor(volume).readBytes()
        assumeTrue("can't remove read permission here", root.setReadable(false) && root.listFiles() == null)
        try {
            refresh()
            throw AssertionError("expected IOException")
        } catch (expected: IOException) {
            assertArrayEquals(before, store.fileFor(volume).readBytes())
        } finally {
            root.setReadable(true)
        }
    }

    @Test
    fun durationComesFromTheInjectedTicker() {
        photo("a.jpg")
        // index() reads the ticker twice: 3 ms.
        assertEquals(3L, indexer().index(root, emptyList()).stats.durationMillis)
        // refresh() adds its own start and end around index(): 9 ms.
        assertEquals(9L, refresh().stats.durationMillis)
        assertFalse(refresh().rootMissing)
    }

    @Test
    fun indexWithoutStoreReusesGivenEntries() {
        photo("a.jpg", "Sam")
        val first = indexer().index(root, emptyList())
        reads.clear()
        val second = indexer().index(root, first.entries)
        assertEquals(emptyList<String>(), reads)
        assertEquals(first.entries, second.entries)
    }

    @Test
    fun cardWithoutIdentifierIsIndexedInFullAndNothingIsStored() {
        // Decision D-014.
        photo("a.jpg", "Sam")
        photo("b.jpg")
        for (key in listOf(null, "")) {
            reads.clear()
            val result = indexer().refresh(root, store, key)
            assertEquals(listOf("a.jpg", "b.jpg"), reads)
            assertEquals(2, result.entries.size)
            assertNull(result.saveWarning)
        }
        assertEquals(emptyList<File>(), store.indexFiles())
    }

    @Test
    fun failedSaveKeepsTheEntriesAndWarns() {
        // Decision D-014: a full internal storage must not stop the slideshow.
        photo("a.jpg", "Sam")
        val notADirectory = temp.newFile("not-a-directory")
        val result = indexer().refresh(root, PhotoIndexStore(notADirectory), volume)
        assertEquals(listOf("a.jpg"), result.entries.map { it.relativePath })
        assertTrue(result.saveWarning, result.saveWarning!!.startsWith("index not saved"))
    }

    @Test
    fun successfulSaveHasNoSaveWarning() {
        photo("a.jpg")
        assertNull(refresh().saveWarning)
    }
}
