package local.photoframe.kiosk

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import local.photoframe.FrameActivity
import local.photoframe.FrameApp
import local.photoframe.core.config.NightPeriod
import local.photoframe.core.log.LogEvents
import local.photoframe.core.log.LogField
import local.photoframe.core.log.Logger
import local.photoframe.core.night.NightSchedule
import local.photoframe.core.time.FrameClock
import java.time.Duration
import java.time.ZonedDateTime

/**
 * The night period (kiosk spec, design D8 primary approach, decision D-017).
 *
 * Night is checked at every photo change, like the mode. When night starts,
 * or 5 minutes after the frame comes on at night, the screen goes off with
 * `lockNow()` and one exact alarm is set for the end of the night, which
 * [NightWakeReceiver] turns into a screen-on.
 */
class Night(
    private val context: Context,
    private val clock: FrameClock,
    private val logger: Logger,
) {
    var period: NightPeriod? = null
    private var offAt: ZonedDateTime? = null
    private var wasNight = false

    /** The frame is on screen: at start, after the power button or the wake alarm. */
    fun screenOn() {
        val now = clock.now()
        wasNight = NightSchedule.state(period, now).isNight
        offAt = NightSchedule.wakeScreenOffAt(period, now)
    }

    /** Called at every photo change. */
    fun check() {
        val now = clock.now()
        val state = NightSchedule.state(period, now)
        val end = state.nextTransition
        if (!state.isNight || end == null) {
            wasNight = false
            offAt = null
            return
        }
        if (!wasNight) offAt = now // night has just started, or the frame started at night
        wasNight = true
        val at = offAt ?: return
        if (now.isBefore(at)) return
        offAt = null
        scheduleWake(Duration.between(now, end))
        val off = Kiosk.screenOff(context)
        logger.info(
            LogEvents.NIGHT_STARTED,
            LogField.string("until", end.toLocalTime().toString()),
            LogField.bool("screenOff", off),
        )
    }

    private fun scheduleWake(delay: Duration) {
        val wake =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, NightWakeReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        context
            .getSystemService(AlarmManager::class.java)
            .setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delay.toMillis(), wake)
    }
}

/** End of the night: a brief waking wake lock, then the frame (D8). */
class NightWakeReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION") // FULL_WAKE_LOCK is the way to turn the screen on (D8, proven in task 2.3).
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val power = context.getSystemService(PowerManager::class.java)
        power
            .newWakeLock(
                PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "photoframe:night-end",
            ).acquire(WAKE_LOCK_MS)
        (context.applicationContext as FrameApp).logger.info(LogEvents.NIGHT_ENDED)
        context.startActivity(Intent(context, FrameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private companion object {
        const val WAKE_LOCK_MS = 10_000L
    }
}
