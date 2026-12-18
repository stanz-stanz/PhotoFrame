package local.photoframe.card

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import local.photoframe.core.config.ConfigLoadResult
import local.photoframe.core.config.FrameConfig
import local.photoframe.core.json.JsonArray
import local.photoframe.core.json.JsonNumber
import local.photoframe.core.json.JsonObject
import local.photoframe.core.json.JsonParser
import local.photoframe.core.json.JsonString
import local.photoframe.core.log.LogLevel
import local.photoframe.core.log.Logger
import local.photoframe.core.log.MemoryLogSink
import local.photoframe.core.photo.meta.JpegBuilder.jpeg
import local.photoframe.core.photo.meta.JpegBuilder.xmpPacket
import local.photoframe.core.photo.meta.JpegBuilder.xmpPayload
import local.photoframe.core.time.FrameClock
import local.photoframe.settings.ConfigSource
import local.photoframe.settings.SettingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Task 6.4: index a generated folder on the card end to end, and log
 * `library.indexed`. Runs on the emulator's simulated card.
 */
@RunWith(AndroidJUnit4::class)
class LibraryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private var card: Card? = null
    private var created = false

    private fun shell(command: String): String {
        val fd = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    @Before
    fun putPhotosOnTheCard() {
        card = CardLocator.find(context)
        assumeTrue("no removable card mounted", card != null)
        // Device owner grants this on the tablet (design D5); on the emulator the shell does.
        shell("pm grant ${context.packageName} android.permission.READ_EXTERNAL_STORAGE")
        val root = card!!.root
        // Never touch a real photo card: run only on a card without a PhotoFrame folder.
        assumeTrue("card already has PhotoFrame", !File(root, "PhotoFrame").exists())
        created = true
        // The app may write only its own folder on the card; the shell copies from there.
        val staging =
            File(context.getExternalFilesDirs(null).first { it.absolutePath.startsWith(root.absolutePath) }, "staging")
        staging.deleteRecursively()
        File(staging, "2024").mkdirs()
        File(staging, "sam.jpg").writeBytes(jpeg(xmpPayload(xmpPacket(subjects = listOf("Sam Rivera")))))
        File(staging, "2024/alex.JPG").writeBytes(jpeg(xmpPayload(xmpPacket(subjects = listOf("Alex")))))
        File(staging, "notes.txt").writeText("not a photo")
        shell("mkdir -p ${root.absolutePath}/PhotoFrame/photos ${root.absolutePath}/$OUTSIDE")
        shell("cp -r ${staging.absolutePath}/. ${root.absolutePath}/PhotoFrame/photos/")
        shell("cp ${staging.absolutePath}/sam.jpg ${root.absolutePath}/$OUTSIDE/outside.jpg")
        staging.deleteRecursively()
    }

    @After
    fun removePhotos() {
        if (created) card?.let { shell("rm -rf ${it.root.absolutePath}/PhotoFrame ${it.root.absolutePath}/$OUTSIDE") }
    }

    @Test
    fun cardFolderIsIndexedAndLogged() {
        val sink = MemoryLogSink()
        val logger = Logger(FrameClock.SYSTEM, listOf(sink), LogLevel.DEBUG)
        val indexDir = File(context.cacheDir, "index-test").apply { deleteRecursively() }
        val last = AtomicReference<LibraryState?>(null)
        val library = Library(indexDir, noSettings(), logger) { last.set(it) }
        instrumentation.runOnMainSync { library.refresh(card) }

        val end = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < end && last.get() !is LibraryState.Ready) SystemClock.sleep(50)
        val ready = last.get() as? LibraryState.Ready
        assertNotNull("library not ready: ${last.get()}", ready)
        // Photo-library spec: the folder and subfolders count; DCIM and non-JPEG files don't.
        assertEquals(listOf("2024/alex.JPG", "sam.jpg"), ready!!.photos.map { it.relativePath })
        assertEquals(setOf("sam rivera"), ready.photos.single { it.relativePath == "sam.jpg" }.keywords)

        val indexed =
            sink.lines().map { JsonParser.parse(it) as JsonObject }.single {
                (it["event"] as JsonString).value == "library.indexed"
            }
        val fields = indexed["fields"] as JsonObject
        assertEquals("2", (fields["photos"] as JsonNumber).text)
        assertTrue(fields.members.keys.containsAll(listOf("photos", "reread", "removed", "durationMs")))
        indexDir.deleteRecursively()
    }

    /** Diagnostics spec, "Configuration rejected": the warn entry lists every problem. */
    @Test
    fun configRejectedListsEveryProblem() {
        val root = card!!.root
        val staging =
            File(
                context.getExternalFilesDirs(null).first { it.absolutePath.startsWith(root.absolutePath) },
                "frame.json",
            )
        staging.writeText(
            """{ "schemaVersion": 1, "intervalSeconds": 1, "night": { "start": "25:00", "end": "07:00" } }""",
        )
        shell("cp ${staging.absolutePath} ${root.absolutePath}/PhotoFrame/frame.json")
        staging.delete()

        val sink = MemoryLogSink()
        val logger = Logger(FrameClock.SYSTEM, listOf(sink), LogLevel.DEBUG)
        val indexDir = File(context.cacheDir, "index-test").apply { deleteRecursively() }
        val last = AtomicReference<LibraryState?>(null)
        val library = Library(indexDir, noSettings(), logger) { last.set(it) }
        instrumentation.runOnMainSync { library.refresh(card) }
        val end = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < end && last.get() !is LibraryState.Ready) SystemClock.sleep(50)

        val rejected =
            sink.lines().map { JsonParser.parse(it) as JsonObject }.single {
                (it["event"] as JsonString).value == "config.rejected"
            }
        assertEquals("warn", (rejected["level"] as JsonString).value)
        val problems =
            ((rejected["fields"] as JsonObject)["problems"] as JsonArray).items.map {
                (it as JsonString)
                    .value
            }
        assertEquals(problems.toString(), 2, problems.size)
        assertTrue(problems.toString(), problems.any { "intervalSeconds" in it } && problems.any { "night" in it })
        indexDir.deleteRecursively()
    }

    /** Frame-config spec, "Saved settings win over the card" (design D15). */
    @Test
    fun savedSettingsWinOverTheCardFile() {
        putCardConfig("""{ "schemaVersion": 1, "intervalSeconds": 45 }""")
        val settings = noSettings()
        settings.save(FrameConfig(intervalSeconds = 20))

        val ready = readyState(settings)
        assertEquals(20, ready.config.config.intervalSeconds)
        assertEquals(ConfigSource.TABLET, ready.configSource)

        settings.clear()
        val fromCard = readyState(settings)
        assertEquals(45, fromCard.config.config.intervalSeconds)
        assertEquals(ConfigSource.CARD, fromCard.configSource)
    }

    /** A power cut during a save leaves a temp file; the previous settings stay in use. */
    @Test
    fun leftoverTempFileIsIgnored() {
        val settings = noSettings()
        settings.save(FrameConfig(intervalSeconds = 20))
        File(settingsDir, "${SettingsStore.FILE_NAME}.tmp").writeText("""{ "schemaVersion": 1, "interv""")

        val ready = readyState(settings)
        assertEquals(20, ready.config.config.intervalSeconds)
        assertFalse(ready.config.showsErrorNotice)
    }

    /** An invalid configuration is refused and nothing is written. */
    @Test
    fun invalidSettingsAreNotSaved() {
        val settings = noSettings()
        val result = settings.save(FrameConfig(intervalSeconds = 2))
        assertTrue(result is ConfigLoadResult.Rejected)
        assertEquals(null, settings.read())
    }

    private val settingsDir get() = File(context.cacheDir, "settings-test")

    private fun noSettings() = SettingsStore(settingsDir.apply { deleteRecursively() })

    private fun putCardConfig(json: String) {
        val root = card!!.root
        val staging =
            File(
                context.getExternalFilesDirs(null).first { it.absolutePath.startsWith(root.absolutePath) },
                "frame.json",
            )
        staging.writeText(json)
        shell("cp ${staging.absolutePath} ${root.absolutePath}/PhotoFrame/frame.json")
        staging.delete()
    }

    private fun readyState(settings: SettingsStore): LibraryState.Ready {
        val logger = Logger(FrameClock.SYSTEM, listOf(MemoryLogSink()), LogLevel.DEBUG)
        val indexDir = File(context.cacheDir, "index-test").apply { deleteRecursively() }
        val last = AtomicReference<LibraryState?>(null)
        val library = Library(indexDir, settings, logger) { last.set(it) }
        instrumentation.runOnMainSync { library.refresh(card) }
        val end = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < end && last.get() !is LibraryState.Ready) SystemClock.sleep(50)
        indexDir.deleteRecursively()
        return last.get() as? LibraryState.Ready ?: throw AssertionError("library not ready: ${last.get()}")
    }

    private companion object {
        const val OUTSIDE = "PhotoFrameTestOutside"
    }
}
