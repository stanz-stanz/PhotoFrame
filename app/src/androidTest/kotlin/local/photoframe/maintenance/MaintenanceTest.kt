package local.photoframe.maintenance

import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import local.photoframe.FrameActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Task 10.3 verify line: the corner gesture's threshold and the screen's timeout. */
@RunWith(AndroidJUnit4::class)
class MaintenanceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var scenario: ActivityScenario<FrameActivity>
    private lateinit var activity: FrameActivity
    private var downTime = 0L

    @Before
    fun launch() {
        scenario = ActivityScenario.launch(FrameActivity::class.java)
        scenario.onActivity { activity = it }
    }

    @After
    fun close() {
        scenario.close()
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
        instrumentation.runOnMainSync { open = activity.maintenanceOpen }
        return open
    }

    @Test
    fun holdingTheCornerFiveSecondsOpensTheScreen() {
        touch(MotionEvent.ACTION_DOWN, CORNER, CORNER)
        SystemClock.sleep(4_500)
        assertFalse("open before 5 s", isOpen())
        SystemClock.sleep(1_000)
        assertTrue("not open after 5 s", isOpen())
    }

    @Test
    fun liftingBeforeFiveSecondsDoesNothing() {
        touch(MotionEvent.ACTION_DOWN, CORNER, CORNER)
        SystemClock.sleep(4_000)
        touch(MotionEvent.ACTION_UP, CORNER, CORNER)
        SystemClock.sleep(2_000)
        assertFalse(isOpen())
    }

    @Test
    fun holdingElsewhereDoesNothing() {
        touch(MotionEvent.ACTION_DOWN, 600f, 400f)
        SystemClock.sleep(5_500)
        assertFalse(isOpen())
    }

    @Test
    fun screenClosesItselfWithoutATouch() {
        assertEquals(120_000L, MaintenanceView.TIMEOUT_MS)
        instrumentation.runOnMainSync { activity.openMaintenance(timeoutMs = 1_000) }
        assertTrue(isOpen())
        SystemClock.sleep(2_000)
        assertFalse(isOpen())
    }

    private companion object {
        // Inside the 96 dp corner at any density from 1 up.
        const val CORNER = 20f
    }
}
