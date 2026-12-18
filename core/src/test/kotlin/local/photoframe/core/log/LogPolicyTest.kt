package local.photoframe.core.log

import local.photoframe.core.json.JsonObject
import local.photoframe.core.json.JsonParser
import local.photoframe.core.json.JsonString
import local.photoframe.core.time.FrameClock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Release behaviour of logging misuse (decision D-011): never throw, log a fixed entry instead. */
class LogPolicyTest {
    private val time = ZonedDateTime.of(2026, 12, 16, 9, 30, 0, 0, ZoneOffset.UTC)
    private val sink = MemoryLogSink()
    private val logger = Logger(FrameClock { time }, listOf(sink), LogLevel.DEBUG)

    @Before
    fun releaseMode() {
        LogPolicy.strict = false
    }

    @After
    fun restoreStrict() {
        LogPolicy.strict = true
    }

    private fun assertSingleMisuseEntry(expected: LogMisuse) {
        val lines = sink.lines()
        assertEquals(1, lines.size)
        val entry = JsonParser.parse(lines[0]) as JsonObject
        assertEquals("error", (entry["level"] as JsonString).value)
        assertEquals(LogEvents.ERROR_UNEXPECTED, (entry["event"] as JsonString).value)
        val fields = entry["fields"] as JsonObject
        assertEquals(setOf(LogField.MISUSE_KEY), fields.members.keys)
        assertEquals(expected.wire, (fields[LogField.MISUSE_KEY] as JsonString).value)
    }

    @Test
    fun unknownEventIsLoggedAsMisuse() {
        logger.info("no.such.event", LogField.long("count", 1))
        assertSingleMisuseEntry(LogMisuse.UNKNOWN_EVENT)
    }

    @Test
    fun invalidFieldNameIsLoggedAsMisuse() {
        logger.info(LogEvents.APP_START, LogField.string("Bad Name", "x"))
        assertSingleMisuseEntry(LogMisuse.INVALID_FIELD_NAME)
    }

    @Test
    fun forbiddenFieldNameIsLoggedWithoutItsValue() {
        logger.info(LogEvents.MODE_CHANGED, LogField.string("caption", "Happy birthday Sam"))
        assertSingleMisuseEntry(LogMisuse.FORBIDDEN_FIELD_NAME)
        assertTrue(sink.lines().none { it.contains("Sam") })
    }

    @Test
    fun reservedFieldNameIsLoggedAsMisuse() {
        logger.info(LogEvents.APP_START, LogField.string(LogField.PHOTO_KEY, "a.jpg"))
        assertSingleMisuseEntry(LogMisuse.RESERVED_FIELD_NAME)
    }

    @Test
    fun absolutePhotoPathIsLoggedWithoutThePath() {
        logger.warn(LogEvents.PHOTO_UNREADABLE, LogField.photo("/storage/ABCD-1234/PhotoFrame/photos/a.jpg"))
        assertSingleMisuseEntry(LogMisuse.INVALID_PHOTO_PATH)
        assertTrue(sink.lines().none { it.contains("storage") })
    }

    @Test
    fun repeatedFieldIsLoggedAsMisuse() {
        logger.info(LogEvents.APP_START, LogField.long("count", 1), LogField.long("count", 2))
        assertSingleMisuseEntry(LogMisuse.REPEATED_FIELD)
    }

    @Test
    fun misuseInsideTheErrorCallDoesNotThrow() {
        logger.error(LogEvents.ERROR_UNEXPECTED, IllegalStateException("boom"), LogField.string("", "x"))
        assertSingleMisuseEntry(LogMisuse.INVALID_FIELD_NAME)
    }

    @Test
    fun validEntriesAreUnchangedInReleaseMode() {
        logger.info(LogEvents.LIBRARY_INDEXED, LogField.long("photos", 3), LogField.photo("2019/a.jpg"))
        assertEquals(
            "{\"ts\":\"2026-12-16T09:30:00.000Z\",\"level\":\"info\",\"event\":\"library.indexed\"," +
                "\"fields\":{\"photos\":3,\"photo\":\"2019/a.jpg\"}}",
            sink.lines().single(),
        )
    }

    @Test
    fun strictModeStillThrows() {
        LogPolicy.strict = true
        try {
            LogField.string("caption", "x")
        } catch (expected: IllegalArgumentException) {
            return
        }
        fail("expected IllegalArgumentException")
    }
}
