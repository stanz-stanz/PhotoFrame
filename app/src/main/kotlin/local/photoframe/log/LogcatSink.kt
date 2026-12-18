package local.photoframe.log

import android.util.Log
import local.photoframe.core.log.LogLevel
import local.photoframe.core.log.LogSink

/** Writes each log line to logcat under the tag `PhotoFrame` (design D11). */
class LogcatSink : LogSink {
    override fun write(
        level: LogLevel,
        line: String,
    ) {
        val priority =
            when (level) {
                LogLevel.DEBUG -> Log.DEBUG
                LogLevel.INFO -> Log.INFO
                LogLevel.WARN -> Log.WARN
                LogLevel.ERROR -> Log.ERROR
            }
        Log.println(priority, TAG, line)
    }

    companion object {
        const val TAG = "PhotoFrame"
    }
}
