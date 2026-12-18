package local.photoframe.effects

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import local.photoframe.FrameActivity
import local.photoframe.core.config.Effect
import local.photoframe.core.config.Intensity
import local.photoframe.core.effects.EffectsLoadResult
import local.photoframe.core.effects.EffectsLoader
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Task 9.2 verify line: no frame callbacks without an effect or while hidden. */
@RunWith(AndroidJUnit4::class)
class EffectViewTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val catalog =
        (
            EffectsLoader.load(
                context.assets.open("effects.json").reader().use {
                    it.readText()
                },
            ) as EffectsLoadResult.Loaded
        ).catalog
    private lateinit var scenario: ActivityScenario<FrameActivity>
    private lateinit var view: EffectView

    @Before
    fun attachView() {
        scenario = ActivityScenario.launch(FrameActivity::class.java)
        scenario.onActivity {
            view = EffectView(it)
            (it.window.decorView as ViewGroup).addView(view)
        }
    }

    @After
    fun close() {
        scenario.close()
    }

    /** Callbacks counted over [WINDOW_MS] after [action] runs on the main thread. */
    private fun callbacksAfter(action: () -> Unit): Int {
        instrumentation.runOnMainSync(action)
        instrumentation.runOnMainSync { view.frameCallbacks = 0 }
        SystemClock.sleep(WINDOW_MS)
        var counted = 0
        instrumentation.runOnMainSync { counted = view.frameCallbacks }
        return counted
    }

    private fun snow() = catalog.settings(Effect.SNOW, Intensity.HIGH)

    @Test
    fun noCallbacksWithoutAnEffect() {
        assertEquals(0, callbacksAfter {})
        assertEquals(0, callbacksAfter { view.setEffect(Effect.NONE, null) })
    }

    @Test
    fun activeEffectGetsFrames() {
        val callbacks = callbacksAfter { view.setEffect(Effect.SNOW, snow()) }
        assertTrue("no frames: $callbacks", callbacks > 0)
    }

    @Test
    fun noCallbacksWhenHiddenOrStopped() {
        instrumentation.runOnMainSync {
            view.setEffect(
                Effect.CONFETTI,
                catalog.settings(Effect.CONFETTI, Intensity.HIGH),
            )
        }
        assertEquals(0, callbacksAfter { view.visibility = View.INVISIBLE })
        assertTrue(callbacksAfter { view.visibility = View.VISIBLE } > 0)
        assertEquals(0, callbacksAfter { view.setEffect(null, null) })
    }

    private companion object {
        const val WINDOW_MS = 500L
    }
}
