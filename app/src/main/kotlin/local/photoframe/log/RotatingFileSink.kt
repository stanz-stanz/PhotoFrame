package local.photoframe.log

import local.photoframe.core.log.LogLevel
import local.photoframe.core.log.LogSink
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Writes log lines to rotating files in [directory] (diagnostics spec,
 * "Bounded size"; design D11).
 *
 * The current file is `frame.log`; older ones are `frame.1.log` (newest) to
 * `frame.<maxFiles-1>.log` (oldest). Before a line would take the current
 * file past [maxBytesPerFile], the files shift by one and the oldest is
 * deleted. The total therefore never exceeds `maxFiles * maxBytesPerFile`,
 * and the newest entries are kept. A single line longer than a file is cut.
 *
 * Called from one thread only ([AsyncLogSink]). Write failures are counted
 * and otherwise ignored: logging must never stop the frame.
 */
class RotatingFileSink(
    private val directory: File,
    private val maxFiles: Int = 5,
    private val maxBytesPerFile: Long = 1_048_576L,
) : LogSink {
    private var out: OutputStream? = null
    private var currentSize = 0L

    /** Lines that could not be written. */
    @Volatile
    var failedWrites: Long = 0
        private set

    init {
        require(maxFiles >= 1) { "maxFiles must be at least 1" }
        require(maxBytesPerFile >= 64) { "maxBytesPerFile must be at least 64" }
    }

    override fun write(
        level: LogLevel,
        line: String,
    ) {
        try {
            val bytes = encode(line)
            val stream = out ?: open()
            if (currentSize > 0 && currentSize + bytes.size > maxBytesPerFile) {
                rotate().write(bytes)
            } else {
                stream.write(bytes)
            }
            currentSize += bytes.size
        } catch (e: IOException) {
            failedWrites++
            closeQuietly()
        }
    }

    fun flush() {
        try {
            out?.flush()
        } catch (e: IOException) {
            failedWrites++
        }
    }

    /** The log files, newest first. */
    fun files(): List<File> = (0 until maxFiles).map { fileAt(it) }.filter { it.isFile }

    private fun encode(line: String): ByteArray {
        val full = (line + "\n").toByteArray(Charsets.UTF_8)
        if (full.size <= maxBytesPerFile) return full
        // Cut on a UTF-8 character boundary and keep the line terminator.
        var cut = (maxBytesPerFile - 1).toInt()
        while (cut > 0 && (full[cut].toInt() and 0xC0) == 0x80) cut--
        return full.copyOf(cut + 1).also { it[cut] = '\n'.code.toByte() }
    }

    private fun open(): OutputStream {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("cannot create $directory")
        val file = fileAt(0)
        currentSize = file.length()
        return FileOutputStream(file, true).buffered(8 * 1024).also { out = it }
    }

    private fun rotate(): OutputStream {
        closeQuietly()
        fileAt(maxFiles - 1).delete()
        for (i in maxFiles - 2 downTo 0) {
            val from = fileAt(i)
            if (from.isFile && !from.renameTo(fileAt(i + 1))) throw IOException("cannot rotate ${from.name}")
        }
        return open()
    }

    private fun closeQuietly() {
        try {
            out?.close()
        } catch (e: IOException) {
            failedWrites++
        }
        out = null
    }

    private fun fileAt(index: Int): File = File(directory, if (index == 0) "frame.log" else "frame.$index.log")
}
