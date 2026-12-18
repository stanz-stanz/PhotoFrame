package local.photoframe.settings

import android.graphics.drawable.ColorDrawable
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import local.photoframe.FrameActivity
import local.photoframe.card.CardLocator
import local.photoframe.card.LibraryState
import local.photoframe.core.config.DateRule
import local.photoframe.core.config.FrameConfigLoader
import local.photoframe.core.photo.meta.JpegBuilder.jpeg
import local.photoframe.core.photo.meta.JpegBuilder.xmpPacket
import local.photoframe.core.photo.meta.JpegBuilder.xmpPayload
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.MonthDay

/** Task 12.3: the edge swipe, saving at once, rejection and the idle timeout of the settings panel. */
@RunWith(AndroidJUnit4::class)
class SettingsPanelTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val store = SettingsStore(context.filesDir)
    private val density = context.resources.displayMetrics.density
    private lateinit var scenario: ActivityScenario<FrameActivity>
    private lateinit var activity: FrameActivity
    private var downTime = 0L
    private var cardRoot: File? = null

    @Before
    fun launch() {
        store.clear()
        putOnePhotoOnTheCard()
        scenario = ActivityScenario.launch(FrameActivity::class.java)
        scenario.onActivity { activity = it }
    }

    @After
    fun close() {
        scenario.close()
        store.clear()
        cardRoot?.let { shell("rm -rf ${it.absolutePath}/PhotoFrame") }
    }

    @Test
    fun swipeFromTheLeftEdgeOpensThePanel() {
        swipe(fromX = dp(10f), toX = dp(200f))
        assertTrue(isOpen())
    }

    @Test
    fun swipeFromTheMiddleDoesNothing() {
        swipe(fromX = dp(400f), toX = dp(700f))
        assertFalse(isOpen())
        var maintenance = true
        instrumentation.runOnMainSync { maintenance = activity.maintenanceOpen }
        assertFalse(maintenance)
    }

    @Test
    fun swipeToTheLeftClosesThePanel() {
        instrumentation.runOnMainSync { activity.openSettings() }
        assertTrue(isOpen())
        swipe(fromX = dp(300f), toX = dp(50f))
        assertFalse(isOpen())
    }

    @Test
    fun changeIsSavedAtOnceWithoutRescanAndSurvivesRestart() {
        assumeTrue("no removable card mounted", cardRoot != null)
        val ready = waitForReady()
        assertEquals(30, ready.config.config.intervalSeconds)
        instrumentation.runOnMainSync { activity.openSettings() }
        click { it is TextView && it.text == "+" } // seconds per photo: 30 -> 45, saved at once

        assertTrue("panel closed by a change", isOpen())
        val applied = currentState() as LibraryState.Ready
        assertEquals(45, applied.config.config.intervalSeconds)
        assertEquals(ConfigSource.TABLET, applied.configSource)
        assertTrue("rescanned instead of applying", applied.photos === ready.photos)

        scenario.recreate()
        scenario.onActivity { activity = it }
        assertEquals(45, FrameConfigLoader.load(store.read()).config.intervalSeconds)
        assertEquals(45, waitForReady().config.config.intervalSeconds)
    }

    @Test
    fun modeWithAKeywordIsSavedAndActiveToday() {
        assumeTrue("no removable card mounted", cardRoot != null)
        waitForReady()
        instrumentation.runOnMainSync { activity.openSettings() }
        click { it is TextView && it.text.toString().endsWith("Add mode") }
        click { it is CheckBox && it.text == "Sam" } // the photo's keyword, offered with its count
        click { it.contentDescription == "Back" } // leaving the mode page saves it

        val mode =
            (currentState() as LibraryState.Ready)
                .config.config.modes
                .single()
        assertEquals(setOf("sam"), mode.filter?.keywords)
        assertEquals(DateRule.SingleDate(MonthDay.now()), mode.rule)
        var active: String? = null
        instrumentation.runOnMainSync { active = activity.activeModeName }
        assertEquals(mode.name, active)
        assertTrue(
            "the list doesn't mark the mode active",
            find { it is TextView && it.text.toString().startsWith("Active now") } != null,
        )
        assertEquals(
            mode,
            FrameConfigLoader
                .load(store.read())
                .config.modes
                .single(),
        )
    }

    @Test
    fun invalidModeListsTheProblemAndSavesNothing() {
        instrumentation.runOnMainSync { activity.openSettings() }
        click { it is TextView && it.text.toString().endsWith("Add mode") }
        val name = find { it is EditText } as EditText
        instrumentation.runOnMainSync { name.setText("  ") }
        click { it.contentDescription == "Back" }

        assertTrue("panel closed after an invalid mode", isOpen())
        assertTrue("left the mode page", find { it is EditText } != null)
        assertTrue(
            "no problem listed",
            find { it is TextView && it.text.toString().contains("must not be blank", ignoreCase = true) } != null,
        )
        assertNull("invalid settings were saved", store.read())
    }

    @Test
    fun captionBackgroundAndSizeAreSavedAndApplied() {
        assumeTrue("no removable card mounted", cardRoot != null)
        waitForReady()
        assertEquals(153, (activity.caption.background as ColorDrawable).alpha) // default 60 %
        instrumentation.runOnMainSync { activity.openSettings() }
        click { it.contentDescription == "Less Background" } // 60 -> 50 %, saved at once
        click { it.contentDescription == "Less Background" } // 50 -> 40 %

        assertEquals(
            40,
            FrameConfigLoader
                .load(store.read())
                .config.captionStyle.backgroundOpacity,
        )
        assertEquals(102, (activity.caption.background as ColorDrawable).alpha)

        val before = activity.caption.textSize
        click { it.contentDescription == "More Text size" } // 34 -> 38 sp
        assertEquals(
            38,
            FrameConfigLoader
                .load(store.read())
                .config.captionStyle.textSize,
        )
        assertEquals(before * 38 / 34, activity.caption.textSize, 0.5f)
        assertTrue("panel closed by a change", isOpen())
    }

    @Test
    fun panelClosesItselfWithoutATouch() {
        assertEquals(120_000L, SettingsPanel.TIMEOUT_MS)
        instrumentation.runOnMainSync { activity.openSettings(timeoutMs = 1_000) }
        assertTrue(isOpen())
        click { it is TextView && it.text == "+" } // saved at once: 30 -> 45
        SystemClock.sleep(2_000)
        assertFalse(isOpen())
        assertEquals("the change was lost", 45, FrameConfigLoader.load(store.read()).config.intervalSeconds)
    }

    private fun dp(value: Float) = value * density

    private fun swipe(
        fromX: Float,
        toX: Float,
    ) {
        val y = dp(300f)
        touch(MotionEvent.ACTION_DOWN, fromX, y)
        for (step in 1..STEPS) touch(MotionEvent.ACTION_MOVE, fromX + (toX - fromX) * step / STEPS, y)
        touch(MotionEvent.ACTION_UP, toX, y)
    }

    private fun touch(
        action: Int,
        x: Float,
        y: Float,
    ) {
        if (action == MotionEvent.ACTION_DOWN) downTime = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        instrumentation.runOnMainSync { activity.dispatchTouchEvent(event) }
        event.recycle()
    }

    private fun isOpen(): Boolean {
        var open = false
        instrumentation.runOnMainSync { open = activity.settingsOpen }
        return open
    }

    private fun currentState(): LibraryState {
        var state: LibraryState = LibraryState.NoCard
        instrumentation.runOnMainSync { state = activity.state }
        return state
    }

    private fun waitForReady(): LibraryState.Ready {
        val end = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < end && currentState() !is LibraryState.Ready) SystemClock.sleep(50)
        return currentState() as? LibraryState.Ready ?: throw AssertionError("not ready: ${currentState()}")
    }

    private fun find(match: (View) -> Boolean): View? {
        var found: View? = null
        instrumentation.runOnMainSync { found = search(activity.window.decorView, match) }
        return found
    }

    private fun search(
        view: View,
        match: (View) -> Boolean,
    ): View? {
        if (view.isShown && match(view)) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) search(view.getChildAt(i), match)?.let { return it }
        }
        return null
    }

    private fun click(match: (View) -> Boolean) {
        val view = find(match) ?: throw AssertionError("view not found")
        instrumentation.runOnMainSync { view.performClick() }
        instrumentation.waitForIdleSync()
    }

    private fun shell(command: String) {
        val fd = instrumentation.uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
    }

    /** One photo with a keyword, on a card without a PhotoFrame folder only (never the owner's card). */
    private fun putOnePhotoOnTheCard() {
        val card = CardLocator.find(context) ?: return
        shell("pm grant ${context.packageName} android.permission.READ_EXTERNAL_STORAGE")
        if (File(card.root, "PhotoFrame").exists()) return
        cardRoot = card.root
        val staging =
            File(
                context.getExternalFilesDirs(null).first { it.absolutePath.startsWith(card.root.absolutePath) },
                "sam.jpg",
            )
        staging.writeBytes(jpeg(xmpPayload(xmpPacket(subjects = listOf("Sam")))))
        shell("mkdir -p ${card.root.absolutePath}/PhotoFrame/photos")
        shell("cp ${staging.absolutePath} ${card.root.absolutePath}/PhotoFrame/photos/sam.jpg")
        staging.delete()
    }

    private companion object {
        const val STEPS = 8
    }
}
