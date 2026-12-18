package local.photoframe.slideshow

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import java.io.File

/**
 * Decodes one photo for a screen of [screenWidth] x [screenHeight]
 * (slideshow spec, "Memory-safe decoding" and "Photo orientation").
 *
 * The photo is subsampled by the largest power of two that still fills the
 * screen, then turned upright according to its EXIF [orientation] (1-8). A
 * file that can't be decoded gives null, and [lastError] says why (diagnostics
 * spec, "Unreadable photo is logged").
 */
class PhotoDecoder(
    private val screenWidth: Int,
    private val screenHeight: Int,
) {
    /** Why the last [decode] call gave null. Decoding runs on one worker thread. */
    var lastError: String? = null
        private set

    fun decode(
        file: File,
        orientation: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        lastError = null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            lastError = if (file.canRead()) "not a decodable image (no size in the header)" else "file not readable"
            return null
        }
        // Orientations 5-8 swap width and height once upright.
        val swapped = orientation in 5..8
        val uprightWidth = if (swapped) bounds.outHeight else bounds.outWidth
        val uprightHeight = if (swapped) bounds.outWidth else bounds.outHeight
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(uprightWidth, uprightHeight) }
        val bitmap =
            try {
                BitmapFactory.decodeFile(file.path, options)
            } catch (e: OutOfMemoryError) {
                lastError = "out of memory at sample size ${options.inSampleSize}"
                null
            } ?: run {
                if (lastError == null) lastError = "image data could not be decoded"
                return null
            }
        return upright(bitmap, orientation)
    }

    /** The largest power of two that keeps the photo at least as large as needed to fit the screen. */
    private fun sampleSize(
        width: Int,
        height: Int,
    ): Int {
        // The fitted size is limited by the tighter of the two ratios.
        val needed = minOf(screenWidth.toFloat() / width, screenHeight.toFloat() / height)
        var sample = 1
        while (needed * sample * 2 <= 1f) sample *= 2
        return sample
    }

    private fun upright(
        bitmap: Bitmap,
        orientation: Int,
    ): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            2 -> matrix.setScale(-1f, 1f)
            3 -> matrix.setRotate(180f)
            4 -> matrix.setScale(1f, -1f)
            5 -> matrix.apply { setRotate(90f) }.postScale(-1f, 1f)
            6 -> matrix.setRotate(90f)
            7 -> matrix.apply { setRotate(-90f) }.postScale(-1f, 1f)
            8 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        val turned = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (turned !== bitmap) bitmap.recycle()
        return turned
    }
}
