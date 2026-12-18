package local.photoframe.maintenance

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What the maintenance screen says for a given status (modes spec, kiosk spec). */
@RunWith(AndroidJUnit4::class)
class MaintenanceViewTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun texts(view: View): List<String> =
        when (view) {
            is TextView -> listOf(view.text.toString())
            is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
            else -> emptyList()
        }

    private fun shown(status: MaintenanceStatus): List<String> {
        var result = emptyList<String>()
        instrumentation.runOnMainSync {
            val view = MaintenanceView(instrumentation.targetContext)
            view.show(status)
            result = texts(view)
        }
        return result
    }

    private val status =
        MaintenanceStatus(
            version = "0.1.0",
            photos = "2",
            config = "no frame.json, using defaults",
            problems = emptyList(),
            mode = "none",
            modeSource = "none",
            clockValid = true,
            deviceOwner = true,
            modeNames = emptyList(),
        )

    /** Modes spec, "Clock reset after the battery ran flat": the screen reports the invalid clock. */
    @Test
    fun invalidClockIsReported() {
        val lines = shown(status.copy(clockValid = false, mode = "none"))
        assertTrue(lines.toString(), lines.any { it.startsWith("Clock: NOT valid") })
        assertTrue(lines.toString(), "Mode: none (none)" in lines)
    }

    /** Kiosk spec, "Installed but not provisioned": kiosk features are reported unavailable. */
    @Test
    fun notProvisionedIsReported() {
        val lines = shown(status.copy(deviceOwner = false))
        assertTrue(lines.toString(), "Device owner: no - kiosk features are unavailable" in lines)
    }
}
