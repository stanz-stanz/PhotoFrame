package local.photoframe.slideshow

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * Two stacked image views: the next photo fades in over the current one in
 * [FADE_MS] (slideshow spec, "Full-screen display" and "Crossfade
 * transition"). Photos are fitted to the screen on black, never cropped.
 */
class SlideshowView(
    context: Context,
) : FrameLayout(context) {
    private var front = newImage()
    private var back = newImage()

    init {
        setBackgroundColor(Color.BLACK)
        addView(back)
        addView(front)
    }

    /** The photo on screen, or null. */
    val current: Bitmap? get() = front.tag as Bitmap?

    /** Shows [bitmap], crossfading from the current photo; [instant] skips the fade. */
    fun show(
        bitmap: Bitmap,
        instant: Boolean = false,
    ) {
        val old = front
        val incoming = back
        incoming.animate().cancel()
        incoming.setImageBitmap(bitmap)
        incoming.tag = bitmap
        incoming.alpha = if (instant) 1f else 0f
        incoming.bringToFront()
        front = incoming
        back = old
        if (instant) {
            clear(old)
        } else {
            incoming
                .animate()
                .alpha(1f)
                .setDuration(FADE_MS)
                .withEndAction { clear(old) }
                .start()
        }
    }

    private fun clear(view: ImageView) {
        view.setImageDrawable(null)
        view.tag = null
    }

    private fun newImage() =
        ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

    companion object {
        const val FADE_MS = 1_000L
    }
}
