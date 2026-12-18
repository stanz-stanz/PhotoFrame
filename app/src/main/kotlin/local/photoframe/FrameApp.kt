package local.photoframe

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Process
import android.os.SystemClock
import local.photoframe.core.log.LogEvents
import local.photoframe.core.log.LogField
import local.photoframe.core.log.LogLevel
import local.photoframe.core.log.LogPolicy
import local.photoframe.core.log.Logger
import local.photoframe.kiosk.Kiosk
import local.photoframe.log.AsyncLogSink
import local.photoframe.log.LogcatSink
import local.photoframe.log.RotatingFileSink
import java.io.File
import kotlin.system.exitProcess

/**
 * Process start: logging first, so everything after it can log (design D11).
 *
 * Release builds turn off strict logging before anything logs, so a wrong log
 * call can never crash the frame (decision D-011). The crash handler logs the
 * crash, flushes the file and ends the process (decision D-017).
 */
class FrameApp : Application() {
    lateinit var logger: Logger
        private set

    /** The clock for every time decision (design D10). */
    val clock = ShiftableClock()

    override fun onCreate() {
        super.onCreate()
        val debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        LogPolicy.strict = debuggable
        val logDir = getExternalFilesDir("logs") ?: File(filesDir, "logs")
        val file = RotatingFileSink(logDir)
        val writer = AsyncLogSink(file, afterBatch = file::flush)
        logger =
            Logger(clock, listOf(LogcatSink(), writer), if (debuggable) LogLevel.DEBUG else LogLevel.INFO)
        installCrashHandler(writer)
        logger.info(LogEvents.APP_START, LogField.string("version", versionName()), LogField.bool("debug", debuggable))
    }

    // Not delegating is the point: Android's handler shows a dialog that blocks the frame (D-017).
    @Suppress("DefaultUncaughtExceptionDelegation")
    private fun installCrashHandler(writer: AsyncLogSink) {
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                logger.error(LogEvents.ERROR_UNEXPECTED, error, LogField.string("thread", thread.name))
                writer.flush(CRASH_FLUSH_MS)
            } catch (ignored: Throwable) {
                // Never let logging hide the original crash.
            }
            // Ending the process ourselves avoids the "has stopped" dialog, which
            // would block the frame. A provisioned frame is restarted by an alarm,
            // because Android does not resume HOME after a locked task dies (D-017).
            if (Kiosk.isOwner(this)) restartSoon()
            Process.killProcess(Process.myPid())
            exitProcess(CRASH_EXIT_CODE)
        }
    }

    private fun restartSoon() {
        val frame =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, FrameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        getSystemService(AlarmManager::class.java)
            .set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + RESTART_DELAY_MS, frame)
    }

    @Suppress("DEPRECATION") // longVersionCode needs API 28; this device runs API 27.
    fun versionName(): String = packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"

    companion object {
        private const val CRASH_FLUSH_MS = 2_000L
        private const val CRASH_EXIT_CODE = 10
        private const val RESTART_DELAY_MS = 1_000L
    }
}
