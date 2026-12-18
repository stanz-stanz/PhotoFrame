package local.photoframe

import local.photoframe.core.time.FrameClock
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The device clock plus an [offset] that only the debug-only clock-shift
 * receiver changes (design D10). In release builds the offset stays zero.
 */
class ShiftableClock : FrameClock {
    @Volatile
    var offset: Duration = Duration.ZERO

    override fun now(): ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault()).plus(offset)
}
