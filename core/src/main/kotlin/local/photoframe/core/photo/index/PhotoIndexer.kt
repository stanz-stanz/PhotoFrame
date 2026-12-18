package local.photoframe.core.photo.index

import local.photoframe.core.photo.PhotoEntry
import local.photoframe.core.photo.meta.PhotoMetadata
import local.photoframe.core.photo.meta.PhotoMetadataReader
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/** A metadata problem in one photo, to log with its relative path. */
data class IndexWarning(
    val relativePath: String,
    val reason: String,
)

/**
 * Counts for the `library.indexed` log event (diagnostics spec).
 *
 * @property totalCount photos in the new index.
 * @property rereadCount photos whose metadata was read: added or changed.
 * @property removedCount photos in the previous index that are gone.
 */
data class IndexStats(
    val totalCount: Int,
    val rereadCount: Int,
    val removedCount: Int,
    val durationMillis: Long,
)

/**
 * @property rootMissing true when the photos folder doesn't exist. The entries
 *   are then empty and [PhotoIndexer.refresh] keeps the stored index.
 * @property storeWarning why the stored index couldn't be used, if it existed.
 * @property saveWarning why the new index couldn't be saved. The entries are
 *   still complete and usable; only the next scan loses its head start.
 */
data class IndexResult(
    val entries: List<PhotoEntry>,
    val stats: IndexStats,
    val warnings: List<IndexWarning>,
    val rootMissing: Boolean = false,
    val storeWarning: String? = null,
    val saveWarning: String? = null,
)

/**
 * Builds the photo index incrementally (photo-library spec: Persistent
 * incremental index, Unreadable photo metadata).
 *
 * - A photo whose size and modification time match the previous index is kept
 *   without reading the file. Added or changed photos are read; deleted ones
 *   are dropped.
 * - A photo whose metadata has warnings is still indexed with what could be
 *   read, and each warning is returned with its relative path.
 * - An [IOException] while scanning or reading, such as a removed card, ends
 *   the run with that exception. Nothing is saved, so a good index is never
 *   replaced by a partial one.
 *
 * @param readMetadata reads one photo; may throw [IOException].
 * @param nanoTime monotonic time source for the duration.
 */
class PhotoIndexer(
    private val readMetadata: (File) -> PhotoMetadata = ::readFile,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    /**
     * Indexes the photos below [root], reusing unchanged entries from
     * [previous].
     *
     * @throws IOException when the card fails while scanning or reading.
     */
    fun index(
        root: File,
        previous: List<PhotoEntry>,
    ): IndexResult {
        val start = nanoTime()
        if (!root.exists()) {
            return IndexResult(emptyList(), IndexStats(0, 0, 0, elapsedMillis(start)), emptyList(), rootMissing = true)
        }
        val known = HashMap<String, PhotoEntry>(previous.size * 2)
        for (e in previous) known[e.relativePath] = e
        val scanned = PhotoScanner.scan(root)
        val entries = ArrayList<PhotoEntry>(scanned.size)
        val warnings = ArrayList<IndexWarning>()
        var reread = 0
        for (photo in scanned) {
            val old = known[photo.relativePath]
            if (old != null && old.sizeBytes == photo.sizeBytes && old.modifiedMillis == photo.modifiedMillis) {
                entries.add(old)
                continue
            }
            val meta = readMetadata(photo.file)
            reread++
            for (w in meta.warnings) warnings.add(IndexWarning(photo.relativePath, w))
            entries.add(
                PhotoEntry(
                    relativePath = photo.relativePath,
                    sizeBytes = photo.sizeBytes,
                    modifiedMillis = photo.modifiedMillis,
                    keywords = meta.keywords,
                    captureDateTime = meta.captureDateTime,
                    orientation = meta.orientation,
                ),
            )
        }
        val present = HashSet<String>(scanned.size * 2)
        for (photo in scanned) present.add(photo.relativePath)
        val removed = known.keys.count { it !in present }
        val stats = IndexStats(entries.size, reread, removed, elapsedMillis(start))
        return IndexResult(entries, stats, warnings)
    }

    /**
     * Loads the stored index for [volumeKey], indexes [root] against it and
     * saves the result. The duration covers all three steps. Nothing is saved
     * when [root] is missing or the card fails (decision D-014):
     * - a card without a usable identifier ([volumeKey] null or empty) is
     *   indexed in full every time, with no stored index;
     * - a failed save doesn't throw: the result carries [IndexResult.saveWarning]
     *   and its entries, so the slideshow still runs.
     *
     * @throws IOException when the card fails while scanning or reading.
     */
    fun refresh(
        root: File,
        store: PhotoIndexStore,
        volumeKey: String?,
    ): IndexResult {
        val start = nanoTime()
        if (volumeKey.isNullOrEmpty()) {
            val result = index(root, emptyList())
            return result.copy(stats = result.stats.copy(durationMillis = elapsedMillis(start)))
        }
        val loaded = store.load(volumeKey)
        val result = index(root, loaded.entries.orEmpty())
        var saveWarning: String? = null
        if (!result.rootMissing) {
            try {
                store.save(volumeKey, result.entries)
            } catch (e: IOException) {
                saveWarning = "index not saved: ${e.javaClass.simpleName}"
            }
        }
        return result.copy(
            stats = result.stats.copy(durationMillis = elapsedMillis(start)),
            storeWarning = loaded.warning,
            saveWarning = saveWarning,
        )
    }

    private fun elapsedMillis(start: Long): Long = (nanoTime() - start) / NANOS_PER_MILLI

    companion object {
        private const val NANOS_PER_MILLI = 1_000_000L
        private const val READ_BUFFER_BYTES = 64 * 1024

        /** Reads one JPEG from the card with [PhotoMetadataReader]. */
        fun readFile(file: File): PhotoMetadata =
            FileInputStream(file).use { PhotoMetadataReader.read(BufferedInputStream(it, READ_BUFFER_BYTES)) }
    }
}
