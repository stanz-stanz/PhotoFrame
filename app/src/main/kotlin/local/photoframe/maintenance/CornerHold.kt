package local.photoframe.maintenance

import android.os.Handler
import android.view.MotionEvent

/**
 * The hidden maintenance gesture (kiosk spec, design D7): one finger held in
 * the top-left [cornerPx] square for [holdMs]. Lifting, a second finger or
 * leaving the corner cancels it.
 */
class CornerHold(
    private val cornerPx: Float,
    private val holdMs: Long,
    private val handler: Handler,
    onHold: () -> Unit,
) {
    private val fire = Runnable(onHold)

    fun onTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (inCorner(event)) handler.postDelayed(fire, holdMs)
            MotionEvent.ACTION_MOVE -> if (!inCorner(event)) cancel()
            else -> cancel() // up, cancel, or a second finger
        }
    }

    fun cancel() = handler.removeCallbacks(fire)

    private fun inCorner(event: MotionEvent) = event.x < cornerPx && event.y < cornerPx

    companion object {
        const val CORNER_DP = 96f
        const val HOLD_MS = 5_000L
    }
}
