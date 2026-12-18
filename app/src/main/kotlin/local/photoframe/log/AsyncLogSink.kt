package local.photoframe.log

import local.photoframe.core.log.LogLevel
import local.photoframe.core.log.LogSink
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit

/**
 * Hands log lines to [target] on one background thread, so callers never wait
 * for storage (design D11). The queue holds at most [capacity] lines. When it
 * is full, a `debug` line is dropped first: the incoming one, or else the
 * oldest queued one. Only when no `debug` line is involved is the oldest line
 * dropped. [dropped] counts what was lost.
 */
class AsyncLogSink(
    private val target: LogSink,
    private val capacity: Int = 1024,
    private val afterBatch: () -> Unit = {},
) : LogSink {
    private class Entry(
        val level: LogLevel,
        val line: String,
    )

    private val lock = Object()
    private val queue = ArrayDeque<Entry>()
    private var writing = false

    @Volatile
    var dropped: Long = 0
        private set

    init {
        require(capacity >= 1) { "capacity must be at least 1" }
        Thread(::run, "frame-log").apply { isDaemon = true }.start()
    }

    override fun write(
        level: LogLevel,
        line: String,
    ) {
        synchronized(lock) {
            if (queue.size >= capacity) {
                if (level == LogLevel.DEBUG) {
                    dropped++
                    return
                }
                val oldestDebug = queue.firstOrNull { it.level == LogLevel.DEBUG }
                if (oldestDebug != null) queue.remove(oldestDebug) else queue.removeFirst()
                dropped++
            }
            queue.addLast(Entry(level, line))
            lock.notifyAll()
        }
    }

    /**
     * Waits until every queued line has been written and [afterBatch] has run,
     * or [timeoutMs] has passed. Returns true when everything was written.
     */
    fun flush(timeoutMs: Long): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        synchronized(lock) {
            while (queue.isNotEmpty() || writing) {
                val left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                if (left <= 0) return false
                lock.wait(left)
            }
        }
        return true
    }

    private fun run() {
        val batch = ArrayList<Entry>()
        while (true) {
            synchronized(lock) {
                while (queue.isEmpty()) lock.wait()
                while (queue.isNotEmpty()) batch.add(queue.removeFirst())
                writing = true
            }
            try {
                for (entry in batch) target.write(entry.level, entry.line)
                afterBatch()
            } catch (e: RuntimeException) {
                // A failing target must not kill the log thread.
            } finally {
                batch.clear()
                synchronized(lock) {
                    writing = false
                    lock.notifyAll()
                }
            }
        }
    }
}
