package local.photoframe.core.time

import java.time.ZoneId
import java.time.ZonedDateTime

/** Source of the current time. All time decisions go through it (design D10). */
fun interface FrameClock {
    fun now(): ZonedDateTime

    companion object {
        /** The device clock in the device's current time zone. */
        val SYSTEM: FrameClock = FrameClock { ZonedDateTime.now(ZoneId.systemDefault()) }
    }
}
