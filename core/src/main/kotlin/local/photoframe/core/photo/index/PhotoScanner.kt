package local.photoframe.core.photo.index

import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * One accepted photo file found by [PhotoScanner].
 *
 * @property relativePath path below the photos root, using `/` separators.
 */
data class ScannedPhoto(
    val relativePath: String,
    val file: File,
    val sizeBytes: Long,
    val modifiedMillis: Long,
)

/**
 * Finds the photos below the photos root (photo-library spec: Photo location,
 * Accepted files).
 *
 * - Accepts files ending in `.jpg` or `.jpeg` in any letter case.
 * - Skips every file and folder whose name starts with a dot, such as the
 *   `._IMG_1.jpg` metadata files that some computers write.
 * - Skips symbolic links, so a linked folder can't make a loop.
 *
 * `java.io.File` reports most failures as false, 0 or null. The scanner turns
 * them into an [IOException] instead, so a card removed mid-scan can never
 * look like a smaller library.
 */
object PhotoScanner {
    /**
     * Returns the accepted photos below [root], sorted by relative path.
     *
     * @throws IOException when [root] or a folder below it can't be listed, or
     *   an entry disappears while scanning.
     */
    fun scan(root: File): List<ScannedPhoto> {
        val found = ArrayList<ScannedPhoto>()
        // Each item is a folder and its relative path ("" for the root).
        val pending = ArrayDeque<Pair<File, String>>()
        pending.addLast(root to "")
        while (pending.isNotEmpty()) {
            val (dir, prefix) = pending.removeLast()
            val children = dir.listFiles() ?: throw IOException("can't list folder: $dir")
            for (child in children) {
                val name = child.name
                if (name.startsWith(".") || Files.isSymbolicLink(child.toPath())) continue
                val relative = if (prefix.isEmpty()) name else "$prefix/$name"
                when {
                    child.isDirectory -> {
                        pending.addLast(child to relative)
                    }

                    child.isFile -> {
                        if (isAcceptedName(name)) {
                            found.add(ScannedPhoto(relative, child, child.length(), child.lastModified()))
                        }
                    }

                    // Neither file nor folder: gone since the listing, which
                    // means the card was removed. Special files are skipped.
                    !child.exists() -> {
                        throw IOException("entry disappeared while scanning: $child")
                    }
                }
            }
        }
        // A card pulled after the last listing would otherwise pass unnoticed.
        if (!root.isDirectory || root.list() == null) throw IOException("photos folder vanished: $root")
        found.sortWith(compareBy { it.relativePath })
        return found
    }

    /** True for names ending in `.jpg` or `.jpeg` in any letter case. */
    fun isAcceptedName(name: String): Boolean =
        name.endsWith(".jpg", ignoreCase = true) || name.endsWith(".jpeg", ignoreCase = true)
}
