package local.photoframe

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Debug builds only (design D10): moves the app's clock without touching the
 * tablet's. `--es to 2026-12-24T23:59:50` sets the local time; no extra resets it.
 *
 *     adb shell am broadcast -a local.photoframe.debug.SHIFT_CLOCK -p local.photoframe.debug --es to <time>
 */
class ClockShiftReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val clock = (context.applicationContext as FrameApp).clock
        val to = intent.getStringExtra("to")
        val now = ZonedDateTime.now(ZoneId.systemDefault())
        clock.offset =
            if (to == null) Duration.ZERO else Duration.between(now, LocalDateTime.parse(to).atZone(now.zone))
    }
}
