package local.photoframe.settings

import android.view.MotionEvent
import kotlin.math.abs

/**
 * The swipe that opens the settings panel (kiosk spec, "Settings panel"): one
 * finger that goes down within [edgePx] of the left edge and moves at least
 * [distancePx] to the right, more sideways than up or down.
 */
class EdgeSwipe(
    private val edgePx: Float,
    private val distancePx: Float,
    private val onSwipe: () -> Unit,
) {
    private var startX = NONE
    private var startY = 0f

    fun onTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = if (event.x < edgePx) event.x else NONE
                startY = event.y
            }

            MotionEvent.ACTION_MOVE -> {
                if (startX == NONE) return
                val dx = event.x - startX
                if (dx >= distancePx && dx > abs(event.y - startY)) {
                    startX = NONE
                    onSwipe()
                }
            }

            else -> {
                startX = NONE
            }
        }
    }

    companion object {
        const val EDGE_DP = 40f
        const val DISTANCE_DP = 120f
        private const val NONE = -1f
    }
}
