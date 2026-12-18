package local.photoframe.slideshow

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import local.photoframe.core.log.LogEvents
import local.photoframe.core.log.LogField
import local.photoframe.core.log.Logger
import local.photoframe.core.photo.PhotoEntry
import local.photoframe.core.slideshow.ShufflePlaylist
import java.io.File
import java.util.Random
import java.util.concurrent.Executors

/**
 * Runs the slideshow (slideshow spec): every [intervalMs] the next photo from
 * a shuffled [ShufflePlaylist] fades in. The next photo is decoded ahead on
 * one background thread. A photo that can't be decoded is logged and skipped.
 * After a selection change the prepared photo is dropped, and the change waits
 * for the replacement decode (decision D-015). Call everything on the main thread.
 */
class Slideshow(
    private val view: SlideshowView,
    private val decoder: PhotoDecoder,
    private val logger: Logger,
    private val intervalMs: Long,
) {
    private class Prepared(
        val entry: PhotoEntry,
        val bitmap: Bitmap,
    )

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "frame-decode").apply { isDaemon = true } }
    private val playlist = ShufflePlaylist<PhotoEntry>(Random()) { it.relativePath }
    private var root: File? = null
    private var prepared: Prepared? = null
    private var preparing = false
    private var due = false
    private var running = false

    // Bumped on every selection change, so a decode started for an older selection is dropped.
    private var generation = 0

    /**
     * Called when a photo's interval ends, before the next photo is taken, so the
     * caller can change the selection then (slideshow spec, "Mode starts at midnight").
     */
    var onIntervalEnd: (() -> Unit)? = null

    private val tick =
        Runnable {
            onIntervalEnd?.invoke()
            advance()
        }

    /** Starts or replaces the photos, read from [photosRoot]. */
    fun setPhotos(
        photosRoot: File,
        selection: List<PhotoEntry>,
    ) {
        val first = !running
        root = photosRoot
        synchronized(playlist) { playlist.setSelection(selection) }
        generation++
        prepared = null
        preparing = false
        running = true
        if (first) due = true
        prepare()
    }

    fun stop() {
        running = false
        generation++
        prepared = null
        preparing = false
        main.removeCallbacks(tick)
    }

    private fun advance() {
        due = true
        val ready = prepared ?: return prepare()
        prepared = null
        due = false
        view.show(ready.bitmap, instant = view.current == null)
        main.postDelayed(tick, intervalMs)
        prepare()
    }

    private fun prepare() {
        if (!running || preparing || prepared != null) return
        val photosRoot = root ?: return
        preparing = true
        val mine = generation
        worker.execute {
            val result = decodeNext(photosRoot)
            main.post {
                if (mine != generation) {
                    result?.bitmap?.recycle()
                    if (running) prepare()
                    return@post
                }
                preparing = false
                prepared = result
                if (due && result != null) advance()
            }
        }
    }

    /** Decodes the next decodable photo, trying each photo of the selection at most once. */
    private fun decodeNext(photosRoot: File): Prepared? {
        // size counts a new selection only once next() has applied it, so read it after.
        var tries = 0
        while (true) {
            val entry = synchronized(playlist) { playlist.next() } ?: return null
            if (++tries > synchronized(playlist) { playlist.size }) return null
            val bitmap = decoder.decode(File(photosRoot, entry.relativePath), entry.orientation)
            if (bitmap != null) return Prepared(entry, bitmap)
            logger.warn(
                LogEvents.PHOTO_UNREADABLE,
                LogField.photo(entry.relativePath),
                LogField.string("reason", decoder.lastError ?: "decode failed"),
            )
        }
    }
}
