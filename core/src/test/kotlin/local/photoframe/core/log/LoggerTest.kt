package local.photoframe.core.log

import local.photoframe.core.json.JsonArray
import local.photoframe.core.json.JsonNull
import local.photoframe.core.json.JsonNumber
import local.photoframe.core.json.JsonObject
import local.photoframe.core.json.JsonParser
import local.photoframe.core.json.JsonString
import local.photoframe.core.time.FrameClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class LoggerTest {
    private val plusOne = ZonedDateTime.of(2026, 12, 16, 9, 30, 0, 123_000_000, ZoneOffset.ofHours(1))
    private val utc = ZonedDateTime.of(2026, 3, 1, 0, 0, 5, 7_000_000, ZoneOffset.UTC)

    private fun logger(
        sink: LogSink,
        minLevel: LogLevel = LogLevel.DEBUG,
        time: ZonedDateTime = plusOne,
    ): Logger = Logger(FrameClock { time }, listOf(sink), minLevel)

    /** Parses [line] with the project parser, which rejects invalid JSON and duplicate keys. */
    private fun parse(line: String): JsonObject {
        assertFalse("raw line break in: $line", line.contains('\n') || line.contains('\r'))
        return JsonParser.parse(line) as JsonObject
    }

    private fun fieldsOf(line: String): JsonObject = parse(line)["fields"] as JsonObject

    private fun assertRejected(block: () -> Unit) {
        try {
            block()
        } catch (expected: IllegalArgumentException) {
            return
        }
        fail("expected IllegalArgumentException")
    }

    @Test
    fun writesTheExactLineFormat() {
        val sink = MemoryLogSink()
        logger(sink).info(
            LogEvents.LIBRARY_INDEXED,
            LogField.long("photos", 120),
            LogField.long("reread", 3),
            LogField.long("durationMs", 4512),
        )
        assertEquals(
            listOf(
                "{\"ts\":\"2026-12-16T09:30:00.123+01:00\",\"level\":\"info\",\"event\":\"library.indexed\"," +
                    "\"fields\":{\"photos\":120,\"reread\":3,\"durationMs\":4512}}",
            ),
            sink.lines(),
        )
    }

    @Test
    fun writesUtcOffsetAsZAndPadsMilliseconds() {
        val sink = MemoryLogSink()
        logger(sink, time = utc).info(LogEvents.APP_START)
        assertEquals(
            "{\"ts\":\"2026-03-01T00:00:05.007Z\",\"level\":\"info\",\"event\":\"app.start\",\"fields\":{}}",
            sink.lines().single(),
        )
    }

    @Test
    fun writesEachLevelAsItsWireName() {
        val sink = MemoryLogSink()
        val log = logger(sink)
        log.debug(LogEvents.KIOSK_STATE)
        log.info(LogEvents.KIOSK_STATE)
        log.warn(LogEvents.KIOSK_STATE)
        log.error(LogEvents.KIOSK_STATE)
        assertEquals(
            listOf("debug", "info", "warn", "error"),
            sink.lines().map { (parse(it)["level"] as JsonString).value },
        )
    }

    @Test
    fun serialisesEveryFieldType() {
        val sink = MemoryLogSink()
        logger(sink).warn(
            LogEvents.CONFIG_REJECTED,
            LogField.string("file", "frame.json"),
            LogField.long("count", -2),
            LogField.bool("fallback", true),
            LogField.double("ratio", 0.25),
            LogField.strings("problems", listOf("modes[0].start: invalid date", "night: missing \"end\"")),
        )
        val fields = fieldsOf(sink.lines().single())
        assertEquals(JsonString("frame.json"), fields["file"])
        assertEquals(-2L, (fields["count"] as JsonNumber).toLongOrNull())
        assertEquals("true", fields["fallback"].toString())
        assertEquals(0.25, (fields["ratio"] as JsonNumber).toDouble(), 0.0)
        val problems = (fields["problems"] as JsonArray).items.map { (it as JsonString).value }
        assertEquals(listOf("modes[0].start: invalid date", "night: missing \"end\""), problems)
    }

    @Test
    fun writesNonFiniteDoublesAsNull() {
        val sink = MemoryLogSink()
        logger(sink).info(
            LogEvents.MODE_CHANGED,
            LogField.double("a", Double.NaN),
            LogField.double("b", Double.POSITIVE_INFINITY),
            LogField.double("c", Double.NEGATIVE_INFINITY),
        )
        val fields = fieldsOf(sink.lines().single())
        assertTrue(fields["a"] is JsonNull && fields["b"] is JsonNull && fields["c"] is JsonNull)
    }

    @Test
    fun escapesStringsAndKeepsOneLine() {
        val sink = MemoryLogSink()
        val nasty = "a\"b\\c\nd\re\tf\u0001g\u2028h\u2029i \u00E9 \uD83D\uDE00"
        logger(
            sink,
        ).info(LogEvents.MODE_CHANGED, LogField.string("reason", nasty), LogField.strings("list", listOf(nasty)))
        val line = sink.lines().single()
        assertFalse(line.contains('\u2028') || line.contains('\u2029') || line.contains('\u0001'))
        val fields = fieldsOf(line)
        assertEquals(nasty, (fields["reason"] as JsonString).value)
        assertEquals(nasty, ((fields["list"] as JsonArray).items.single() as JsonString).value)
    }

    @Test
    fun logsExceptionWithStackTraceAsString() {
        val sink = MemoryLogSink()
        val cause = IllegalStateException("inner \"cause\"")
        logger(
            sink,
        ).error(
            LogEvents.ERROR_UNEXPECTED,
            RuntimeException("outer\nproblem", cause),
            LogField.string("thread", "main"),
        )
        val entry = parse(sink.lines().single())
        assertEquals("error", (entry["level"] as JsonString).value)
        val fields = entry["fields"] as JsonObject
        assertEquals(JsonString("main"), fields["thread"])
        val stack = (fields[LogField.ERROR_KEY] as JsonString).value
        assertTrue(stack, stack.contains("java.lang.RuntimeException: outer\nproblem"))
        assertTrue(stack, stack.contains("java.lang.IllegalStateException: inner \"cause\""))
        assertTrue(stack, stack.contains("LoggerTest"))
    }

    @Test
    fun logsPhotoByRelativePathUnderFixedKey() {
        val sink = MemoryLogSink()
        logger(sink).warn(
            LogEvents.PHOTO_UNREADABLE,
            LogField.photo("2024/Summer/IMG_0001.jpg"),
            LogField.exception(java.io.IOException("bad marker")),
        )
        val fields = fieldsOf(sink.lines().single())
        assertEquals(listOf(LogField.PHOTO_KEY, LogField.ERROR_KEY), fields.members.keys.toList())
        assertEquals(JsonString("2024/Summer/IMG_0001.jpg"), fields[LogField.PHOTO_KEY])
    }

    @Test
    fun rejectsPhotoPathsThatAreNotRelative() {
        for (path in listOf(
            "",
            "/sdcard/PhotoFrame/photos/a.jpg",
            "a\\b.jpg",
            "../a.jpg",
            "a/./b.jpg",
            "a//b.jpg",
            "a/",
        )) {
            assertRejected { LogField.photo(path) }
        }
    }

    @Test
    fun rejectsKeywordAndCaptionFieldNamesInAnyForm() {
        val forbidden =
            listOf(
                "keyword",
                "keywords",
                "caption",
                "captions",
                "photoKeywords",
                "modeCaption",
                "kEyWoRdS",
                "caption_text",
            )
        for (name in forbidden) {
            assertTrue(name, LogField.isForbiddenName(name))
            assertRejected { LogField.string(name, "x") }
            assertRejected { LogField.strings(name, listOf("x")) }
            assertRejected { LogField.long(name, 1) }
            assertRejected { LogField.bool(name, true) }
            assertRejected { LogField.double(name, 1.5) }
        }
    }

    @Test
    fun formatterNeverEmitsAForbiddenKey() {
        // Every key in every line, at any depth, is checked; values are not,
        // because config problems may legitimately mention the "keywords" setting.
        val sink = MemoryLogSink()
        val log = logger(sink)
        log.warn(
            LogEvents.CONFIG_REJECTED,
            LogField.strings("problems", listOf("modes[0].filter.keywords: must be an array")),
        )
        log.warn(LogEvents.PHOTO_UNREADABLE, LogField.photo("a.jpg"), LogField.exception(RuntimeException("x")))
        log.info(LogEvents.MODE_CHANGED, LogField.string("mode", "birthday"), LogField.string("reason", "date"))
        for (line in sink.lines()) {
            for (key in allKeys(parse(line))) {
                assertFalse("forbidden key $key in $line", LogField.isForbiddenName(key))
            }
        }
    }

    private fun allKeys(obj: JsonObject): List<String> =
        obj.members.flatMap { (key, value) -> listOf(key) + if (value is JsonObject) allKeys(value) else emptyList() }

    @Test
    fun rejectsInvalidFieldNames() {
        for (name in listOf("", "Photos", "1count", "duration-ms", "a.b", "caf\u00E9")) {
            assertRejected { LogField.string(name, "x") }
        }
    }

    @Test
    fun rejectsRepeatedFieldNames() {
        val log = logger(MemoryLogSink())
        assertRejected { log.info(LogEvents.MODE_CHANGED, LogField.string("mode", "a"), LogField.long("mode", 1)) }
        assertRejected {
            log.info(
                LogEvents.PHOTO_UNREADABLE,
                LogField.photo("a.jpg"),
                LogField.photo("b.jpg"),
            )
        }
    }

    @Test
    fun reservesThePhotoKeyForRelativePaths() {
        assertRejected { LogField.string(LogField.PHOTO_KEY, "/storage/card/x.jpg") }
        assertRejected { LogField.strings(LogField.PHOTO_KEY, listOf("x.jpg")) }
        assertRejected { LogField.long(LogField.PHOTO_KEY, 1) }
    }

    @Test
    fun rejectsUnknownEvents() {
        assertRejected { logger(MemoryLogSink()).info("library.unknown") }
    }

    @Test
    fun eventConstantsMatchTheSpecList() {
        assertEquals(
            setOf(
                "library.indexed",
                "config.loaded",
                "config.rejected",
                "settings.saved",
                "mode.changed",
                "card.mounted",
                "card.removed",
                "night.started",
                "night.ended",
                "photo.unreadable",
                "kiosk.state",
                "app.start",
                "error.unexpected",
            ),
            LogEvents.ALL,
        )
    }

    @Test
    fun filtersBelowMinimumLevelWithoutReadingTheClock() {
        var clockReads = 0
        val sink = MemoryLogSink()
        val log =
            Logger(
                FrameClock {
                    clockReads++
                    plusOne
                },
                listOf(sink),
                LogLevel.WARN,
            )
        log.debug(LogEvents.KIOSK_STATE)
        log.info(LogEvents.KIOSK_STATE)
        assertEquals(0, clockReads)
        assertTrue(sink.lines().isEmpty())
        log.warn(LogEvents.KIOSK_STATE)
        log.error(LogEvents.KIOSK_STATE)
        assertEquals(2, sink.lines().size)
        assertFalse(log.isEnabled(LogLevel.INFO))
    }

    @Test
    fun levelFilterCanBeChangedAtRuntime() {
        val sink = MemoryLogSink()
        val log = logger(sink, minLevel = LogLevel.ERROR)
        log.info(LogEvents.NIGHT_STARTED)
        log.minLevel = LogLevel.DEBUG
        log.debug(LogEvents.NIGHT_ENDED)
        assertEquals(listOf("night.ended"), sink.lines().map { (parse(it)["event"] as JsonString).value })
    }

    @Test
    fun deliversToEverySinkEvenWhenOneThrows() {
        val levels = ArrayList<LogLevel>()
        val first = MemoryLogSink()
        val last = MemoryLogSink()
        val log =
            Logger(
                FrameClock { plusOne },
                listOf(
                    first,
                    LogSink {
                        level,
                        _,
                        ->
                        levels.add(level)
                        throw IllegalStateException("disk full")
                    },
                    last,
                ),
                LogLevel.DEBUG,
            )
        log.warn(LogEvents.CARD_REMOVED)
        assertEquals(1, first.lines().size)
        assertEquals(first.lines(), last.lines())
        assertEquals(listOf(LogLevel.WARN), levels)
    }

    @Test
    fun memorySinkClears() {
        val sink = MemoryLogSink()
        logger(sink).info(LogEvents.CARD_MOUNTED)
        sink.clear()
        assertTrue(sink.lines().isEmpty())
    }
}
