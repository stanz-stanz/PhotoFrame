package local.photoframe.core.photo.index

import local.photoframe.core.photo.meta.JpegBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files

class PhotoScannerTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun photo(
        root: File,
        path: String,
    ): File {
        val f = File(root, path)
        requireNotNull(f.parentFile).mkdirs()
        f.writeBytes(JpegBuilder.jpeg())
        return f
    }

    private fun paths(root: File) = PhotoScanner.scan(root).map { it.relativePath }

    @Test
    fun photosInNestedFoldersUseSlashPaths() {
        val root = temp.newFolder("photos")
        photo(root, "a.jpg")
        photo(root, "2024/b.jpg")
        photo(root, "2024/summer/c.jpeg")
        assertEquals(listOf("2024/b.jpg", "2024/summer/c.jpeg", "a.jpg"), paths(root))
    }

    @Test
    fun dotFilesAndDotFoldersAreSkipped() {
        val root = temp.newFolder("photos")
        photo(root, "IMG_1.jpg")
        photo(root, "._IMG_1.jpg")
        photo(root, ".hidden/d.jpg")
        photo(root, "sub/.trash/e.jpg")
        photo(root, "sub/._f.jpg")
        assertEquals(listOf("IMG_1.jpg"), paths(root))
    }

    @Test
    fun extensionsMatchInAnyCaseAndOtherFormatsAreIgnored() {
        val root = temp.newFolder("photos")
        for (name in listOf("a.JPG", "b.Jpeg", "c.jpeg", "d.jPg", "e.heic", "f.png", "g.jpg.txt", "jpg")) {
            photo(root, name)
        }
        assertEquals(listOf("a.JPG", "b.Jpeg", "c.jpeg", "d.jPg"), paths(root))
    }

    @Test
    fun folderNamedLikePhotoIsScannedAsFolder() {
        val root = temp.newFolder("photos")
        photo(root, "x.jpg/y.jpg")
        assertEquals(listOf("x.jpg/y.jpg"), paths(root))
    }

    @Test
    fun sizeAndModificationTimeAreReported() {
        val root = temp.newFolder("photos")
        val f = photo(root, "a.jpg")
        assertTrue(f.setLastModified(1_600_000_000_000L))
        val scanned = PhotoScanner.scan(root).single()
        assertEquals(f.length(), scanned.sizeBytes)
        assertEquals(f.lastModified(), scanned.modifiedMillis)
        assertEquals(f, scanned.file)
    }

    @Test
    fun emptyFolderGivesNoPhotos() {
        assertEquals(emptyList<String>(), paths(temp.newFolder("photos")))
    }

    @Test
    fun symlinkedFolderIsNotFollowed() {
        val root = temp.newFolder("photos")
        photo(root, "a/b.jpg")
        val linked =
            try {
                Files.createSymbolicLink(File(root, "a/loop").toPath(), root.toPath())
                true
            } catch (e: IOException) {
                false
            } catch (e: UnsupportedOperationException) {
                false
            }
        assumeTrue("symbolic links unsupported here", linked)
        assertEquals(listOf("a/b.jpg"), paths(root))
    }

    @Test(expected = IOException::class)
    fun missingRootThrows() {
        PhotoScanner.scan(File(temp.root, "absent"))
    }

    @Test
    fun unlistableFolderThrows() {
        val root = temp.newFolder("photos")
        photo(root, "a.jpg")
        val locked = File(root, "locked")
        photo(locked, "b.jpg")
        assumeTrue("can't remove read permission here", locked.setReadable(false) && locked.listFiles() == null)
        try {
            PhotoScanner.scan(root)
            throw AssertionError("expected IOException")
        } catch (expected: IOException) {
            assertTrue(expected.message!!.contains("locked"))
        } finally {
            locked.setReadable(true)
        }
    }
}
