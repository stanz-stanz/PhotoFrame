package local.photoframe.log

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import local.photoframe.core.log.LogLevel
import local.photoframe.core.log.LogSink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class LogSinksTest {
    private lateinit var dir: File

    @Before
    fun createDir() {
        dir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "log-test")
        dir.deleteRecursively()
    }

    @After
    fun removeDir() {
        dir.deleteRecursively()
    }

    @Test
    fun moreThanFiveMegabytesStaysWithinFiveAndKeepsTheNewest() {
        // Task 4.2 verify line and diagnostics spec, "Bounded size".
        val sink = RotatingFileSink(dir)
        val padding = "x".repeat(100)
        var written = 0L
        var i = 0
        while (written < 6L * 1_048_576L) {
            val line = "{\"n\":$i,\"pad\":\"$padding\"}"
            sink.write(LogLevel.INFO, line)
            written += line.length + 1
            i++
        }
        val last = "{\"n\":${i - 1},\"pad\":\"$padding\"}"
        sink.flush()
        val files = sink.files()
        assertEquals(5, files.size)
        assertTrue("total ${files.sumOf { it.length() }}", files.sumOf { it.length() } <= 5L * 1_048_576L)
        assertEquals(last, File(dir, "frame.log").readLines().last())
        assertFalse(File(dir, "frame.4.log").readText().contains("{\"n\":0,"))
        assertEquals(0L, sink.failedWrites)
    }

    @Test
    fun overlongLineIsCutToFitOneFile() {
        val sink = RotatingFileSink(dir, maxFiles = 2, maxBytesPerFile = 64)
        sink.write(LogLevel.INFO, "\u00e9".repeat(100))
        sink.flush()
        val bytes = File(dir, "frame.log").readBytes()
        assertTrue(bytes.size <= 64)
        assertEquals('\n'.code.toByte(), bytes.last())
        assertTrue(String(bytes, Charsets.UTF_8).trimEnd('\n').all { it == '\u00e9' })
    }

    @Test
    fun fullQueueDropsDebugFirst() {
        val release = CountDownLatch(1)
        val firstSeen = CountDownLatch(1)
        val seen = Collections.synchronizedList(ArrayList<String>())
        val blocked =
            LogSink { _, line ->
                seen.add(line)
                firstSeen.countDown()
                release.await(5, TimeUnit.SECONDS)
            }
        val async = AsyncLogSink(blocked, capacity = 3)
        async.write(LogLevel.INFO, "busy")
        assertTrue(firstSeen.await(5, TimeUnit.SECONDS))
        // The writer is now blocked on "busy"; fill the queue.
        async.write(LogLevel.DEBUG, "d1")
        async.write(LogLevel.INFO, "i1")
        async.write(LogLevel.INFO, "i2")
        async.write(LogLevel.INFO, "i3") // full: the queued d1 goes
        async.write(LogLevel.DEBUG, "d2") // full: the incoming debug goes
        async.write(LogLevel.WARN, "w1") // full, no debug left: the oldest (i1) goes
        release.countDown()
        assertTrue(async.flush(5_000))
        assertEquals(listOf("busy", "i2", "i3", "w1"), seen.toList())
        assertEquals(3L, async.dropped)
    }

    @Test
    fun flushWritesEverythingAndRunsAfterBatch() {
        val file = RotatingFileSink(dir)
        val async = AsyncLogSink(file, afterBatch = file::flush)
        repeat(500) { async.write(LogLevel.INFO, "line $it") }
        assertTrue(async.flush(5_000))
        val lines = File(dir, "frame.log").readLines()
        assertEquals(500, lines.size)
        assertEquals("line 499", lines.last())
    }
}
