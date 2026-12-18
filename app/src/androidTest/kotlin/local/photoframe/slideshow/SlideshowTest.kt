package local.photoframe.slideshow

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.widget.ImageView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import local.photoframe.core.json.JsonObject
import local.photoframe.core.json.JsonParser
import local.photoframe.core.json.JsonString
import local.photoframe.core.log.LogLevel
import local.photoframe.core.log.Logger
import local.photoframe.core.log.MemoryLogSink
import local.photoframe.core.photo.PhotoEntry
import local.photoframe.core.time.FrameClock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Task 8.2 verify lines, on a 1280x800 screen. */
@RunWith(AndroidJUnit4::class)
class SlideshowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val decoder = PhotoDecoder(1280, 800)
    private lateinit var dir: File

    @Before
    fun createDir() {
        dir = File(context.cacheDir, "slideshow-test").apply { deleteRecursively() }
        dir.mkdirs()
    }

    @After
    fun removeDir() {
        dir.deleteRecursively()
    }

    private fun jpeg(
        name: String,
        bitmap: Bitmap,
    ): File {
        val file = File(dir, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        bitmap.recycle()
        return file
    }

    private fun solid(
        width: Int,
        height: Int,
        config: Bitmap.Config = Bitmap.Config.ARGB_8888,
    ): Bitmap = Bitmap.createBitmap(width, height, config).apply { eraseColor(Color.GRAY) }

    @Test
    fun fullSizeOriginalIsDecodedNearScreenSize() {
        val file = jpeg("big.jpg", solid(6000, 4000, Bitmap.Config.RGB_565))
        val bitmap = decoder.decode(file, 1)
        assertNotNull(bitmap)
        // Subsampled by 4: still fills 1280x800, far below the 24-megapixel original.
        assertEquals(1500, bitmap!!.width)
        assertEquals(1000, bitmap.height)
    }

    @Test
    fun truncatedJpegIsSkippedAndLogged() {
        val good = jpeg("good.jpg", solid(400, 300))
        File(dir, "bad.jpg").writeBytes(good.readBytes().copyOf(120))
        assertNull(decoder.decode(File(dir, "bad.jpg"), 1))
        val reason = decoder.lastError
        assertNotNull("no reason for the failed decode", reason)

        val sink = MemoryLogSink()
        val logger = Logger(FrameClock.SYSTEM, listOf(sink), LogLevel.DEBUG)
        lateinit var view: SlideshowView
        lateinit var slideshow: Slideshow
        instrumentation.runOnMainSync {
            view = SlideshowView(context)
            slideshow = Slideshow(view, decoder, logger, 60_000)
            slideshow.setPhotos(dir, listOf(entry("bad.jpg"), entry("good.jpg")))
        }
        val end = SystemClock.elapsedRealtime() + 5_000
        while (SystemClock.elapsedRealtime() < end && view.current == null) SystemClock.sleep(50)
        instrumentation.runOnMainSync { slideshow.stop() }
        assertNotNull("the good photo was not shown", view.current)
        val unreadable =
            sink.lines().map { JsonParser.parse(it) as JsonObject }.filter {
                (it["event"] as JsonString).value == "photo.unreadable"
            }
        // The next photo is prepared at once, so the bad one may be tried again in the next cycle.
        assertTrue("bad.jpg was not logged", unreadable.isNotEmpty())
        val logged = unreadable.map { ((it["fields"] as JsonObject)["photo"] as JsonString).value }.toSet()
        assertEquals(setOf("bad.jpg"), logged)
        // Diagnostics spec: the entry carries the error, not a fixed text.
        val reasons = unreadable.map { ((it["fields"] as JsonObject)["reason"] as JsonString).value }.toSet()
        assertEquals(setOf(reason), reasons)
    }

    @Test
    fun portraitPhotoIsCentredWithoutCropping() {
        val bitmap = decoder.decode(jpeg("portrait.jpg", solid(500, 800)), 1)!!
        assertEquals(500, bitmap.width)
        assertEquals(800, bitmap.height)
        lateinit var shown: RectF
        instrumentation.runOnMainSync {
            val view = SlideshowView(context)
            view.measure(
                View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, 1280, 800)
            view.show(bitmap, instant = true)
            view.layout(0, 0, 1280, 800)
            val image = view.getChildAt(view.childCount - 1) as ImageView
            shown = RectF(0f, 0f, 500f, 800f).also { image.imageMatrix.mapRect(it) }
        }
        assertEquals(390f, shown.left, 1f)
        assertEquals(890f, shown.right, 1f)
        assertEquals(0f, shown.top, 1f)
        assertEquals(800f, shown.bottom, 1f)
    }

    @Test
    fun orientationSixIsShownUpright() {
        // Stored sideways: the left half (red) belongs at the top once turned 90 degrees clockwise.
        val stored = solid(400, 200)
        Canvas(stored).apply {
            drawColor(Color.BLUE)
            clipRect(0, 0, 200, 200)
            drawColor(Color.RED)
        }
        val bitmap = decoder.decode(jpeg("sideways.jpg", stored), 6)!!
        assertEquals(200, bitmap.width)
        assertEquals(400, bitmap.height)
        assertTrue(
            "top is not red",
            Color.red(bitmap.getPixel(100, 50)) > 200 && Color.blue(bitmap.getPixel(100, 50)) < 60,
        )
        assertTrue(
            "bottom is not blue",
            Color.blue(bitmap.getPixel(100, 350)) > 200 && Color.red(bitmap.getPixel(100, 350)) < 60,
        )
    }

    private fun entry(path: String) = PhotoEntry(path, File(dir, path).length(), 0L, emptySet(), null)
}
