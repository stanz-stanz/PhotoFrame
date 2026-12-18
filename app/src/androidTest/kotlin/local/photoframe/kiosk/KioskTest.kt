package local.photoframe.kiosk

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import local.photoframe.FrameActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Task 10.1 verify line: the app works as an ordinary app when not device owner. */
@RunWith(AndroidJUnit4::class)
class KioskTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun notProvisioned() {
        assumeFalse("the test device is provisioned", Kiosk.isOwner(context))
    }

    @Test
    fun unprovisionedFrameIsNotPinnedAndNotHome() {
        ActivityScenario.launch(FrameActivity::class.java).use {
            SystemClock.sleep(SETTLE_MS)
            assertFalse(Kiosk.isLocked(context))
            val alias = ComponentName(context.packageName, "local.photoframe.HomeAlias")
            assertNotEquals(
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                context.packageManager.getComponentEnabledSetting(alias),
            )
        }
    }

    @Test
    fun unprovisionedFrameCannotTurnTheScreenOff() {
        assertFalse(Kiosk.screenOff(context))
    }

    private companion object {
        const val SETTLE_MS = 1_000L
    }
}
