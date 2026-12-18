package local.photoframe.maintenance

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.MotionEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** What the maintenance screen shows (kiosk spec, "Maintenance screen content"). */
data class MaintenanceStatus(
    val version: String,
    val photos: String,
    val config: String,
    val problems: List<String>,
    val mode: String,
    val modeSource: String,
    val clockValid: Boolean,
    val deviceOwner: Boolean,
    val modeNames: List<String>,
)

/** What the maintenance screen's buttons do. */
interface MaintenanceActions {
    /** [name] null means "no mode"; in effect until the next local midnight. */
    fun overrideMode(name: String?)

    fun reload()

    /** Opens Android's Settings inside kiosk mode; Back brings the frame back. */
    fun openAndroidSettings()

    fun release()

    fun close()
}

/**
 * The maintenance screen, in English (design scope), laid over the frame. It
 * closes itself after [timeoutMs] without a touch.
 */
class MaintenanceView(
    context: Context,
) : ScrollView(context) {
    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val timeout = Runnable { actions?.close() }

    /** What the buttons do; set before [show]. */
    var actions: MaintenanceActions? = null

    /** Time without a touch before the frame comes back; tests shorten it. */
    var timeoutMs = TIMEOUT_MS

    init {
        setBackgroundColor(Color.BLACK)
        val padding = (PADDING_DP * resources.displayMetrics.density).toInt()
        column.setPadding(padding, padding, padding, padding)
        addView(column)
    }

    fun show(status: MaintenanceStatus) {
        column.removeAllViews()
        text("Photo frame maintenance", TITLE_SP)
        text("Version: ${status.version}")
        text("Indexed photos: ${status.photos}")
        text("Configuration: ${status.config}")
        status.problems.forEach { text("  - $it") }
        text("Mode: ${status.mode} (${status.modeSource})")
        text("Clock: ${if (status.clockValid) "valid" else "NOT valid: no mode is active until the clock is set"}")
        text("Device owner: ${if (status.deviceOwner) "yes" else "no - kiosk features are unavailable"}")
        text("Mode until midnight:", TITLE_SP)
        status.modeNames.forEach { name -> button(name) { actions?.overrideMode(name) } }
        button("No mode") { actions?.overrideMode(null) }
        text("Actions:", TITLE_SP)
        button("Reload configuration and photos") { actions?.reload() }
        if (status.deviceOwner) {
            button("Open Android settings (press Back to come back)") { actions?.openAndroidSettings() }
            button("Release from kiosk mode (for good)") { confirmRelease() }
        }
        button("Back to the frame") { actions?.close() }
        restartTimeout()
    }

    fun stopTimeout() = removeCallbacks(timeout)

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        restartTimeout()
        return super.dispatchTouchEvent(ev)
    }

    private fun restartTimeout() {
        removeCallbacks(timeout)
        postDelayed(timeout, timeoutMs)
    }

    /** Two confirmations (design D7). */
    private fun confirmRelease() {
        AlertDialog
            .Builder(context)
            .setMessage("Release the tablet from kiosk mode? The frame stops being the home screen.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Continue") { _, _ ->
                AlertDialog
                    .Builder(context)
                    .setMessage("Are you sure? The tablet becomes an ordinary tablet and the app can be uninstalled.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Release") { _, _ -> actions?.release() }
                    .show()
            }.show()
    }

    private fun text(
        value: String,
        sp: Float = BODY_SP,
    ) {
        column.addView(
            TextView(context).apply {
                text = value
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            },
        )
    }

    private fun button(
        label: String,
        onClick: () -> Unit,
    ) {
        column.addView(Button(context).apply { text = label }.also { it.setOnClickListener { onClick() } })
    }

    companion object {
        const val TIMEOUT_MS = 120_000L
        private const val PADDING_DP = 24f
        private const val TITLE_SP = 22f
        private const val BODY_SP = 18f
    }
}
