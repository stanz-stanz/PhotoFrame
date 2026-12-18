package local.photoframe

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import local.photoframe.card.Card
import local.photoframe.card.CardLocator
import local.photoframe.card.CardWatcher
import local.photoframe.card.Library
import local.photoframe.card.LibraryState
import local.photoframe.core.config.ConfigLoadResult
import local.photoframe.core.config.ConfigProblem
import local.photoframe.core.config.FrameConfig
import local.photoframe.core.config.FrameConfigLoader
import local.photoframe.core.config.ModeDefinition
import local.photoframe.core.effects.EffectsCatalog
import local.photoframe.core.effects.EffectsLoadResult
import local.photoframe.core.effects.EffectsLoader
import local.photoframe.core.json.JsonPosition
import local.photoframe.core.log.LogEvents
import local.photoframe.core.log.LogField
import local.photoframe.core.log.Logger
import local.photoframe.core.mode.ManualOverride
import local.photoframe.core.mode.ModeResolver
import local.photoframe.core.mode.PhotoSelector
import local.photoframe.effects.EffectView
import local.photoframe.kiosk.Kiosk
import local.photoframe.kiosk.Night
import local.photoframe.maintenance.CornerHold
import local.photoframe.maintenance.MaintenanceActions
import local.photoframe.maintenance.MaintenanceStatus
import local.photoframe.maintenance.MaintenanceView
import local.photoframe.settings.CaptionLook
import local.photoframe.settings.ConfigSource
import local.photoframe.settings.EdgeSwipe
import local.photoframe.settings.SettingsActions
import local.photoframe.settings.SettingsPanel
import local.photoframe.settings.SettingsStore
import local.photoframe.slideshow.PhotoDecoder
import local.photoframe.slideshow.Slideshow
import local.photoframe.slideshow.SlideshowView
import java.io.File
import java.io.IOException

/**
 * The full-screen frame: the slideshow when the card has photos, otherwise a
 * message saying what is missing (photo-library and slideshow specs).
 */
class FrameActivity : Activity() {
    private lateinit var logger: Logger
    private lateinit var message: TextView

    // Internal so the instrumented tests can check its look.
    internal lateinit var caption: TextView
        private set
    private lateinit var effects: EffectView
    private var effectsCatalog: EffectsCatalog? = null
    private lateinit var photos: SlideshowView
    private lateinit var library: Library
    private lateinit var settings: SettingsStore
    private lateinit var watcher: CardWatcher
    private var slideshow: Slideshow? = null
    private var slideshowIntervalMs = 0L
    private var shown: LibraryState.Ready? = null
    private var activeMode: ModeDefinition? = null
    private var modeResolved = false
    private lateinit var modeResolver: ModeResolver
    private lateinit var night: Night
    private var permissionAsked = false
    private var modeOverride: ManualOverride? = null
    private lateinit var configNotice: TextView
    private lateinit var maintenance: MaintenanceView
    private lateinit var corner: CornerHold
    private lateinit var settingsPanel: SettingsPanel
    private lateinit var edgeSwipe: EdgeSwipe

    /** The latest state, readable by instrumented tests. */
    @Volatile
    var state: LibraryState = LibraryState.NoCard
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        check(!BuildConfig.CRASH_ON_START) { "deliberate crash at start (task 10.5)" }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // The night wake alarm brings the frame back over the (disabled) keyguard (D8).
        setTurnScreenOn(true)
        setShowWhenLocked(true)
        val app = application as FrameApp
        logger = app.logger
        Kiosk.provision(this, logger)
        night = Night(this, app.clock, logger)
        modeResolver = ModeResolver(app.clock, BuildConfig.BUILD_YEAR)
        photos = SlideshowView(this)
        effects = EffectView(this)
        effectsCatalog = loadEffects()
        message =
            TextView(this).apply {
                setBackgroundColor(Color.BLACK)
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, MESSAGE_SP)
                gravity = Gravity.CENTER
            }
        caption =
            TextView(this).apply {
                val padding = dp(CAPTION_PADDING_DP)
                setPadding(padding * 2, padding, padding * 2, padding)
                setTextColor(Color.WHITE)
                setShadowLayer(dp(SHADOW_DP).toFloat(), 0f, 0f, Color.BLACK)
                gravity = Gravity.CENTER
                visibility = View.GONE
            }
        configNotice =
            TextView(this).apply {
                val padding = dp(NOTICE_PADDING_DP)
                setPadding(padding, padding / 2, padding, padding / 2)
                setBackgroundColor(CAPTION_BACKING)
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, NOTICE_SP)
                setText(R.string.config_errors)
                visibility = View.GONE
            }
        maintenance =
            MaintenanceView(this).apply {
                actions = MaintenanceButtons()
                visibility = View.GONE
            }
        corner =
            CornerHold(
                dp(CornerHold.CORNER_DP).toFloat(),
                CornerHold.HOLD_MS,
                Handler(mainLooper),
            ) { openMaintenance() }
        settingsPanel = SettingsPanel(this).apply { actions = SettingsButtons() }
        edgeSwipe = EdgeSwipe(dp(EdgeSwipe.EDGE_DP).toFloat(), dp(EdgeSwipe.DISTANCE_DP).toFloat()) { openSettings() }
        setContentView(
            FrameLayout(this).apply {
                setBackgroundColor(Color.BLACK)
                addView(photos)
                addView(effects)
                addView(caption, captionLayout())
                addView(message)
                addView(configNotice, noticeLayout())
                addView(settingsPanel)
                addView(maintenance)
            },
        )
        settings = SettingsStore(filesDir)
        library = Library(File(filesDir, "index"), settings, logger, ::show)
        watcher =
            CardWatcher(this) { removed ->
                logger.info(if (removed) LogEvents.CARD_REMOVED else LogEvents.CARD_MOUNTED)
                refresh()
            }
        onNewIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        watcher.start()
        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            refresh()
        } else if (!permissionAsked) {
            // Device owner grants this silently (design D7); otherwise ask once.
            permissionAsked = true
            show(LibraryState.NoCard)
            requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), PERMISSION_REQUEST)
        } else {
            showPermissionRefused()
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        Kiosk.lock(this)
        night.screenOn()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Debug builds only: lets scripts and tests undo provisioning (D7 order).
        if (BuildConfig.DEBUG && intent?.getBooleanExtra(EXTRA_RELEASE, false) == true) Kiosk.release(this, logger)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onStop() {
        watcher.stop()
        slideshow?.stop()
        slideshow = null
        super.onStop()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        if (requestCode != PERMISSION_REQUEST) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) refresh() else showPermissionRefused()
    }

    private fun showPermissionRefused() {
        show(LibraryState.NoCard)
        message.text = getString(R.string.permission_refused)
    }

    private fun refresh() {
        library.refresh(CardLocator.find(this))
    }

    private fun show(newState: LibraryState) {
        state = newState
        if (maintenanceOpen) maintenance.show(maintenanceStatus()) // e.g. after Reload
        val configErrors = newState is LibraryState.Ready && newState.config.showsErrorNotice
        configNotice.visibility = if (configErrors) View.VISIBLE else View.GONE
        if (newState is LibraryState.Ready) {
            message.visibility = View.GONE
            play(newState)
            return
        }
        slideshow?.stop()
        slideshow = null
        effects.setEffect(null, null) // play() sets it again when photos come back
        showCaption(null)
        message.visibility = View.VISIBLE
        message.text =
            when (newState) {
                LibraryState.NoCard -> getString(R.string.no_card)
                LibraryState.Indexing -> getString(R.string.indexing)
                LibraryState.NoPhotos -> getString(R.string.no_photos, Card.PHOTOS_PATH)
                is LibraryState.Ready -> ""
            }
    }

    private fun play(ready: LibraryState.Ready) {
        val intervalMs = ready.config.config.intervalSeconds * 1_000L
        if (slideshow == null || intervalMs != slideshowIntervalMs) {
            slideshow?.stop()
            val metrics = resources.displayMetrics
            val longSide = maxOf(metrics.widthPixels, metrics.heightPixels)
            val shortSide = minOf(metrics.widthPixels, metrics.heightPixels)
            slideshow =
                Slideshow(photos, PhotoDecoder(longSide, shortSide), logger, intervalMs).apply {
                    onIntervalEnd = {
                        applyMode(force = false)
                        night.check()
                    }
                }
            slideshowIntervalMs = intervalMs
        }
        shown = ready
        night.period = ready.config.config.night
        CaptionLook.apply(caption, ready.config.config.captionStyle)
        applyMode(force = true)
    }

    /**
     * Resolves the active mode and, when it changed or [force] is set, gives the
     * slideshow its selection. Checked at every photo change, so midnight, clock
     * and time-zone changes all take effect at the next photo (decision D-016).
     */
    private fun applyMode(force: Boolean) {
        val ready = shown ?: return
        val modeState = modeResolver.resolve(ready.config.config.modes, modeOverride)
        val mode = modeState.mode
        val changed = !modeResolved || mode != activeMode
        if (!force && !changed) return
        val selection = PhotoSelector.select(ready.photos, mode)
        if (changed) {
            logger.info(
                LogEvents.MODE_CHANGED,
                LogField.string("mode", mode?.name ?: "none"),
                LogField.string("source", modeState.source.name.lowercase()),
                LogField.long("photos", selection.photos.size.toLong()),
                LogField.bool("fallback", selection.usedFallback),
            )
        }
        modeResolved = true
        showCaption(mode?.caption)
        effects.setEffect(mode?.effect, mode?.let { effectsCatalog?.settings(it.effect, it.intensity) })
        activeMode = mode
        slideshow?.setPhotos(ready.card.photos, selection.photos)
    }

    /** Only the corner hold and the edge swipe reach the frame; other touches do nothing (kiosk spec). */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (maintenanceOpen || settingsOpen) return super.dispatchTouchEvent(ev)
        corner.onTouch(ev)
        edgeSwipe.onTouch(ev)
        return true
    }

    /** The active mode's name, or null; read by instrumented tests. */
    val activeModeName: String? get() = activeMode?.name

    /** True while the settings panel is shown; read by instrumented tests. */
    val settingsOpen: Boolean get() = settingsPanel.isOpen

    /** Opens the settings panel with the settings in use; tests pass a shorter [timeoutMs]. */
    fun openSettings(timeoutMs: Long = SettingsPanel.TIMEOUT_MS) {
        corner.cancel()
        val ready = state as? LibraryState.Ready
        val config = ready?.config?.config ?: FrameConfigLoader.load(settings.read()).config
        val keywords =
            ready
                ?.photos
                .orEmpty()
                .flatMap { it.keywords }
                .groupingBy { it }
                .eachCount()
        settingsPanel.timeoutMs = timeoutMs
        settingsPanel.open(config, keywords)
    }

    /** True while the maintenance screen is shown; read by instrumented tests. */
    val maintenanceOpen: Boolean get() = maintenance.visibility == View.VISIBLE

    /** Opens the maintenance screen; tests pass a shorter [timeoutMs]. */
    fun openMaintenance(timeoutMs: Long = MaintenanceView.TIMEOUT_MS) {
        corner.cancel()
        maintenance.timeoutMs = timeoutMs
        maintenance.show(maintenanceStatus())
        maintenance.visibility = View.VISIBLE
    }

    private fun closeMaintenance() {
        maintenance.stopTimeout()
        maintenance.visibility = View.GONE
        hideSystemBars()
    }

    private fun maintenanceStatus(): MaintenanceStatus {
        val current = state
        val config = (current as? LibraryState.Ready)?.config
        val modes = config?.config?.modes.orEmpty()
        val modeState = modeResolver.resolve(modes, modeOverride)
        return MaintenanceStatus(
            version = (application as FrameApp).versionName(),
            photos =
                when (current) {
                    is LibraryState.Ready -> current.photos.size.toString()
                    LibraryState.NoCard -> "no card"
                    LibraryState.Indexing -> "indexing"
                    LibraryState.NoPhotos -> "0"
                },
            config =
                when (config) {
                    null -> "not read (no photos yet)"
                    is ConfigLoadResult.Loaded -> "loaded from ${sourceName(current)}"
                    ConfigLoadResult.Missing -> "no settings saved and no frame.json, using defaults"
                    is ConfigLoadResult.Rejected -> "${sourceName(current)} has errors, using defaults and no modes"
                },
            problems = config?.problems.orEmpty().map { it.toString() },
            mode = modeState.mode?.name ?: "none",
            modeSource =
                modeState.source.name
                    .lowercase()
                    .replace('_', ' '),
            clockValid = modeState.clockValid,
            deviceOwner = Kiosk.isOwner(this),
            modeNames = modes.map { it.name },
        )
    }

    private fun sourceName(state: LibraryState) =
        when ((state as? LibraryState.Ready)?.configSource) {
            ConfigSource.TABLET -> "settings saved on the tablet"
            else -> "frame.json on the card"
        }

    private inner class SettingsButtons : SettingsActions {
        override fun save(config: FrameConfig): ConfigLoadResult {
            val result =
                try {
                    settings.save(config)
                } catch (e: IOException) {
                    logger.error(LogEvents.ERROR_UNEXPECTED, e, LogField.string("during", "settings save"))
                    return ConfigLoadResult.Rejected(
                        listOf(ConfigProblem("\$", JsonPosition.NONE, "could not be saved: ${e.message}")),
                    )
                }
            if (result !is ConfigLoadResult.Loaded) {
                logger.warn(
                    LogEvents.CONFIG_REJECTED,
                    LogField.string("source", "panel"),
                    LogField.strings("problems", result.problems.map { it.toString() }),
                )
                return result
            }
            logger.info(
                LogEvents.SETTINGS_SAVED,
                LogField.long("intervalSeconds", config.intervalSeconds.toLong()),
                LogField.bool("night", config.night != null),
                LogField.long("modes", config.modes.size.toLong()),
            )
            // Apply without rescanning the card, so the slideshow keeps going (design D15).
            val ready = state as? LibraryState.Ready
            if (ready != null) show(ready.copy(config = result, configSource = ConfigSource.TABLET)) else refresh()
            return result
        }

        override fun activeModeName(): String? = this@FrameActivity.activeModeName

        override fun closed() = hideSystemBars()
    }

    private inner class MaintenanceButtons : MaintenanceActions {
        override fun overrideMode(name: String?) {
            modeOverride = ManualOverride.startingAt(name, (application as FrameApp).clock.now())
            applyMode(force = true)
            maintenance.show(maintenanceStatus())
        }

        override fun reload() {
            refresh()
            maintenance.show(maintenanceStatus())
        }

        override fun openAndroidSettings() {
            closeMaintenance()
            Kiosk.openSettings(this@FrameActivity, logger)
        }

        override fun release() {
            Kiosk.release(this@FrameActivity, logger)
            closeMaintenance()
        }

        override fun close() = closeMaintenance()
    }

    /** The shipped effects.json; unit tests prove it loads, so a rejection only disables effects. */
    private fun loadEffects(): EffectsCatalog? =
        when (val result = EffectsLoader.load(assets.open("effects.json").reader().use { it.readText() })) {
            is EffectsLoadResult.Loaded -> {
                result.catalog
            }

            is EffectsLoadResult.Rejected -> {
                logger.error(LogEvents.ERROR_UNEXPECTED, LogField.string("effects", result.problems.joinToString()))
                null
            }
        }

    /** White text with a shadow on a black band whose opacity and font come from `captionStyle`. */
    private fun showCaption(text: String?) {
        caption.text = text.orEmpty()
        caption.visibility = if (text == null) View.GONE else View.VISIBLE
    }

    private fun captionLayout() =
        FrameLayout
            .LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            ).apply { bottomMargin = dp(CAPTION_MARGIN_DP) }

    private fun noticeLayout() =
        FrameLayout
            .LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END,
            )

    private fun dp(value: Float) = (value * resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION") // WindowInsetsController needs API 30; this device runs API 27.
    private fun hideSystemBars() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    companion object {
        /** Debug builds: `am start --ez release true` undoes provisioning. */
        const val EXTRA_RELEASE = "release"
        private const val PERMISSION_REQUEST = 1
        private const val MESSAGE_SP = 28f
        private const val CAPTION_BACKING = 0x99000000.toInt()
        private const val CAPTION_MARGIN_DP = 32f
        private const val CAPTION_PADDING_DP = 16f
        private const val SHADOW_DP = 4f
        private const val NOTICE_SP = 14f
        private const val NOTICE_PADDING_DP = 8f
    }
}
