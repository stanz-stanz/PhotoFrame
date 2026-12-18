package local.photoframe.settings

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import local.photoframe.core.config.CaptionFont
import local.photoframe.core.config.CaptionStyle
import local.photoframe.core.config.ConfigLoadResult
import local.photoframe.core.config.DateRule
import local.photoframe.core.config.Effect
import local.photoframe.core.config.FrameConfig
import local.photoframe.core.config.Intensity
import local.photoframe.core.config.ModeDefinition
import local.photoframe.core.config.NightPeriod
import local.photoframe.core.config.PhotoFilter
import java.time.LocalTime
import java.time.MonthDay
import kotlin.math.abs

/** What the settings panel asks of the frame. */
interface SettingsActions {
    /** Validates and saves [config], and applies it when valid. */
    fun save(config: FrameConfig): ConfigLoadResult

    /** The name of the mode in effect now, or null. */
    fun activeModeName(): String?

    /** The panel has closed; the frame hides the system bars again. */
    fun closed()
}

/**
 * The settings panel (kiosk spec, "Settings panel"; design D15): a dark sheet
 * that slides in from the left over the frame. Every change is checked and
 * saved at once (a mode when its page is left), so closing never drops one.
 */
class SettingsPanel(
    context: Context,
) : FrameLayout(context) {
    private val scrim = View(context).apply { setBackgroundColor(SCRIM) }
    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context).apply { addView(column) }
    private val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    private val sheet = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val views = PanelViews(context, column) { restartTimeout() }
    private val timeout = Runnable { close() }
    private var swipeStartX = NO_SWIPE
    private var swipeStartY = 0f

    private var interval = FrameConfig.DEFAULT_INTERVAL_SECONDS
    private var night: NightPeriod? = null
    private var lastNight = NightPeriod(LocalTime.of(DEFAULT_NIGHT_START, 0), LocalTime.of(DEFAULT_NIGHT_END, 0))
    private val modes = ArrayList<ModeDefinition>()
    private var captionStyle = CaptionStyle()
    private var keywordCounts: Map<String, Int> = emptyMap()
    private var editing: ModeDraft? = null
    private var problems: List<String> = emptyList()

    /** What saving and closing do; set before [open]. */
    var actions: SettingsActions? = null

    /** Time without a touch before the panel closes; tests shorten it. */
    var timeoutMs = TIMEOUT_MS

    /** True from [open] until [close]; read by the frame and by tests. */
    var isOpen = false
        private set

    init {
        visibility = View.GONE
        addView(scrim)
        scrim.setOnClickListener { close() }
        val pad = views.dp(PanelViews.GAP_DP)
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(views.dp(PanelViews.PAD_DP), pad * 2, pad, pad)
        sheet.background =
            GradientDrawable().apply {
                setColor(PanelViews.PANEL_BACKGROUND)
                val r = views.dp(SHEET_CORNER_DP).toFloat()
                cornerRadii = floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
            }
        sheet.addView(header)
        sheet.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        sheet.setPadding(0, 0, 0, pad)
        sheet.isClickable = true // taps on the sheet never reach the scrim
        addView(sheet, LayoutParams(sheetWidth(), LayoutParams.MATCH_PARENT, Gravity.START))
    }

    /** Opens the panel with the settings in use and the photos' keywords with their counts. */
    fun open(
        config: FrameConfig,
        keywords: Map<String, Int>,
    ) {
        interval = config.intervalSeconds
        night = config.night
        config.night?.let { lastNight = it }
        captionStyle = config.captionStyle
        modes.clear()
        modes.addAll(config.modes.sortedBy { it.order })
        keywordCounts = keywords
        editing = null
        problems = emptyList()
        swipeStartX = NO_SWIPE // the opening swipe started outside the panel
        showList()
        isOpen = true
        visibility = View.VISIBLE
        sheet.translationX = -sheetWidth().toFloat()
        sheet
            .animate()
            .translationX(0f)
            .setDuration(SLIDE_MS)
            .setListener(null)
            .start()
        restartTimeout()
    }

    fun close() {
        if (!isOpen) return
        editing?.let { keepMode(stayOnFailure = false) }
        isOpen = false
        removeCallbacks(timeout)
        hideKeyboard()
        sheet
            .animate()
            .translationX(-sheetWidth().toFloat())
            .setDuration(SLIDE_MS)
            .setListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (!isOpen) visibility = View.GONE
                    }
                },
            ).start()
        actions?.closed()
    }

    /** Every touch restarts the idle timeout; a swipe to the left closes the panel. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        restartTimeout()
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swipeStartX = ev.x
                swipeStartY = ev.y
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = swipeStartX - ev.x
                if (swipeStartX != NO_SWIPE && dx >= views.dp(EdgeSwipe.DISTANCE_DP) && dx > abs(ev.y - swipeStartY)) {
                    swipeStartX = NO_SWIPE
                    close()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun restartTimeout() {
        removeCallbacks(timeout)
        if (isOpen) postDelayed(timeout, timeoutMs)
    }

    private fun setHeader(
        title: String,
        back: (() -> Unit)?,
    ) {
        header.removeAllViews()
        back?.let { header.addView(views.chip(BACK) { it() }.apply { contentDescription = "Back" }) }
        header.addView(
            views.text(title, HEADER_SP, Color.WHITE).apply {
                typeface = Typeface.DEFAULT_BOLD
                setPadding(views.dp(PanelViews.GAP_DP), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        header.addView(views.chip("Close", selected = true) { close() }.apply { contentDescription = "Close" })
    }

    // ---- The main page -------------------------------------------------------------------

    private fun showList() {
        editing = null
        hideKeyboard()
        setHeader("Settings", back = null)
        column.removeAllViews()
        showProblems()
        views.section("Slideshow")
        views.stepper("Seconds per photo", "$interval s", { stepInterval(-1) }, { stepInterval(1) })
        views.section("Night")
        views.switchRow("Screen off at night", night != null) { on ->
            night = if (on) lastNight else null
            commit()
            showList()
        }
        night?.let { period ->
            views.row("Screen off from", value = timeText(period.start)) {
                pickTime(period.start) { setNight(period.copy(start = it)) }
            }
            views.row("Screen on at", value = timeText(period.end)) {
                pickTime(period.end) { setNight(period.copy(end = it)) }
            }
        }
        showCaptionStyle()
        views.section("Modes")
        if (modes.isEmpty()) views.note("No modes: every photo is shown all year.")
        val active = actions?.activeModeName()
        modes.forEachIndexed { index, mode ->
            val subtitle = if (mode.name == active) "Active now \u00b7 ${summary(mode)}" else summary(mode)
            views.row(mode.name, subtitle = subtitle) { showMode(ModeDraft.from(mode), index) }
        }
        if (modes.size > 1) {
            views.note(
                "Only one mode is in effect at a time. When several fall on the same day, the one with " +
                    "the higher priority wins, then the one higher in this list.",
            )
        }
        views.button("+  Add mode", PanelViews.ACCENT) { showMode(ModeDraft.new(uniqueName()), null) }
        scroll.scrollTo(0, 0)
    }

    private fun showCaptionStyle() {
        views.section("Caption")
        val preview =
            TextView(context).apply {
                text = PREVIEW_TEXT
                setTextColor(Color.WHITE)
                val pad = views.dp(PanelViews.GAP_DP)
                setPadding(pad * 2, pad, pad * 2, pad)
                setShadowLayer(pad / 2f, 0f, 0f, Color.BLACK)
                CaptionLook.apply(this, captionStyle, PREVIEW_SCALE)
            }
        val photo =
            FrameLayout(context).apply {
                background =
                    GradientDrawable(GradientDrawable.Orientation.TL_BR, PREVIEW_PHOTO).apply {
                        cornerRadius = views.dp(PanelViews.CORNER_DP).toFloat()
                    }
                val pad = views.dp(PanelViews.PAD_DP)
                setPadding(0, pad, 0, pad)
                addView(preview, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            }
        column.addView(
            photo,
            LinearLayout
                .LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    val side = views.dp(PanelViews.PAD_DP)
                    setMargins(side, views.dp(PanelViews.GAP_DP), side, views.dp(PanelViews.GAP_DP))
                },
        )
        views.stepper(
            "Background",
            "${captionStyle.backgroundOpacity} %",
            { stepOpacity(-1) },
            { stepOpacity(1) },
        )
        views.stepper("Text size", "${captionStyle.textSize}", { stepTextSize(-1) }, { stepTextSize(1) })
        views.row("Font", value = CaptionLook.label(captionStyle.font)) { pickFont() }
    }

    private fun stepOpacity(direction: Int) {
        val next = captionStyle.backgroundOpacity + direction * OPACITY_STEP
        captionStyle = captionStyle.copy(backgroundOpacity = next.coerceIn(0, CaptionStyle.MAX_BACKGROUND_OPACITY))
        commit()
        showList()
    }

    private fun stepTextSize(direction: Int) {
        val next = captionStyle.textSize + direction * TEXT_SIZE_STEP
        captionStyle =
            captionStyle.copy(textSize = next.coerceIn(CaptionStyle.MIN_TEXT_SIZE, CaptionStyle.MAX_TEXT_SIZE))
        commit()
        showList()
    }

    /** A list of the fonts, each name written in its own font. */
    private fun pickFont() {
        val fonts = CaptionFont.entries
        val adapter =
            object : ArrayAdapter<String>(
                context,
                android.R.layout.select_dialog_singlechoice,
                fonts.map(CaptionLook::label),
            ) {
                override fun getView(
                    position: Int,
                    convertView: View?,
                    parent: android.view.ViewGroup,
                ): View =
                    super.getView(position, convertView, parent).also {
                        (it as TextView).typeface = CaptionLook.typeface(fonts[position])
                    }
            }
        AlertDialog
            .Builder(context, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Font")
            .setSingleChoiceItems(adapter, fonts.indexOf(captionStyle.font)) { dialog, which ->
                dialog.dismiss()
                captionStyle = captionStyle.copy(font = fonts[which])
                commit()
                showList()
            }.setNegativeButton("Cancel", null)
            .show()
    }

    private fun showProblems() {
        if (problems.isEmpty()) return
        views.note("Not saved. Fix this first:", PanelViews.DANGER)
        problems.forEach { views.note("\u2022 $it", PanelViews.DANGER) }
    }

    private fun stepInterval(direction: Int) {
        val steps = (INTERVAL_STEPS + interval).distinct().sorted()
        val at = steps.indexOf(interval)
        interval = steps[(at + direction).coerceIn(0, steps.lastIndex)]
        commit()
        showList()
    }

    private fun setNight(period: NightPeriod) {
        night = period
        lastNight = period
        commit()
        showList()
    }

    private fun pickTime(
        initial: LocalTime,
        onPick: (LocalTime) -> Unit,
    ) {
        TimePickerDialog(
            context,
            AlertDialog.THEME_DEVICE_DEFAULT_DARK,
            { _, hour, minute -> onPick(LocalTime.of(hour, minute)) },
            initial.hour,
            initial.minute,
            true,
        ).show()
    }

    private fun summary(mode: ModeDefinition): String {
        val date =
            when (val rule = mode.rule) {
                is DateRule.SingleDate -> PanelViews.dayName(rule.date)
                is DateRule.DateRange -> "${PanelViews.dayName(rule.from)} to ${PanelViews.dayName(rule.to)}"
            }
        val people =
            mode.filter
                ?.keywords
                .orEmpty()
                .joinToString(", ", transform = ::keywordLabel)
        return listOf(date, mode.effect.jsonName, people).filter { it.isNotEmpty() }.joinToString(" \u00b7 ")
    }

    private fun uniqueName(): String {
        val names = modes.map { it.name }.toSet()
        return generateSequence(1) { it + 1 }.map { if (it == 1) "New mode" else "New mode $it" }.first { it !in names }
    }

    // ---- The mode page -------------------------------------------------------------------

    private fun showMode(
        draft: ModeDraft,
        index: Int?,
    ) {
        editing = draft
        draft.index = index
        setHeader(if (index == null) "New mode" else "Edit mode", back = { keepMode(stayOnFailure = true) })
        column.removeAllViews()
        showProblems()
        views.field("Name", draft.name, "Sam's birthday") { draft.name = it }
        views.section("When")
        views.switchRow("Several days", draft.to != null) { on ->
            draft.to = if (on) draft.from else null
            showMode(draft, index)
        }
        views.row(if (draft.to == null) "Day" else "From", value = PanelViews.dayName(draft.from)) {
            views.pickMonthDay("Day", draft.from) {
                draft.from = it
                showMode(draft, index)
            }
        }
        draft.to?.let { to ->
            views.row("To", value = PanelViews.dayName(to)) {
                views.pickMonthDay("To", to) {
                    draft.to = it
                    showMode(draft, index)
                }
            }
        }
        views.section("Look")
        val effects = Effect.entries
        views.choice("Effect", effects.map { label(it.jsonName) }, effects.indexOf(draft.effect)) {
            draft.effect = effects[it]
            showMode(draft, index)
        }
        if (draft.effect != Effect.NONE) {
            val levels = Intensity.entries
            views.choice("Amount", levels.map { label(it.jsonName) }, levels.indexOf(draft.intensity)) {
                draft.intensity = levels[it]
                showMode(draft, index)
            }
        }
        views.field("Caption", draft.caption, "Happy birthday, Sam") { draft.caption = it }
        views.stepper("Priority", draft.priority.toString(), {
            stepPriority(draft, index, -1)
        }, { stepPriority(draft, index, 1) })
        views.note("When two modes fall on the same day, the higher priority wins.")
        views.section("People")
        views.note("Show only photos with these keywords. None ticked: every photo.")
        val known = (keywordCounts.keys + draft.keywords).sorted()
        if (known.isEmpty()) views.note("No keywords found in the photos.")
        known.forEach { keyword ->
            val count = keywordCounts[keyword]?.toString() ?: "not in photos"
            views.check(keywordLabel(keyword), count, keyword in draft.keywords) { on ->
                if (on) draft.keywords.add(keyword) else draft.keywords.remove(keyword)
            }
        }
        views.section("Photos taken")
        views.switchRow("Only photos taken between", draft.takenFrom != null) { on ->
            draft.takenFrom = if (on) draft.from else null
            draft.takenTo = if (on) draft.to ?: draft.from else null
            showMode(draft, index)
        }
        draft.takenFrom?.let { from ->
            views.row("From", value = PanelViews.dayName(from)) {
                views.pickMonthDay("From", from) {
                    draft.takenFrom = it
                    showMode(draft, index)
                }
            }
            views.row("To", value = PanelViews.dayName(draft.takenTo ?: from)) {
                views.pickMonthDay("To", draft.takenTo ?: from) {
                    draft.takenTo = it
                    showMode(draft, index)
                }
            }
        }
        views.divider()
        views.button("Done", PanelViews.ACCENT) { keepMode(stayOnFailure = true) }
        if (index != null) views.button("Delete mode", PanelViews.DANGER) { confirmDelete(draft.name, index) }
        scroll.scrollTo(0, 0)
    }

    private fun stepPriority(
        draft: ModeDraft,
        index: Int?,
        direction: Int,
    ) {
        draft.priority = (draft.priority + direction).coerceIn(-MAX_PRIORITY, MAX_PRIORITY)
        showMode(draft, index)
    }

    /**
     * Puts the mode being edited into the list and saves. If the settings are
     * then invalid (a blank or repeated name), the list is put back as it was;
     * with [stayOnFailure] the mode page stays open with the problem listed.
     */
    private fun keepMode(stayOnFailure: Boolean) {
        val draft = editing ?: return
        val index = draft.index
        val before = ArrayList(modes)
        if (index == null) modes.add(draft.toMode()) else modes[index] = draft.toMode()
        if (commit()) {
            showList()
            return
        }
        modes.clear()
        modes.addAll(before)
        if (stayOnFailure) showMode(draft, index) else editing = null
    }

    private fun confirmDelete(
        name: String,
        index: Int,
    ) {
        AlertDialog
            .Builder(context, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setMessage("Delete the mode \"$name\"?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                modes.removeAt(index)
                commit()
                showList()
            }.show()
    }

    // ---- Saving --------------------------------------------------------------------------

    /** Saves and applies the settings as they stand; false, with [problems] set, when invalid. */
    private fun commit(): Boolean {
        val config =
            FrameConfig(
                intervalSeconds = interval,
                night = night,
                modes = modes.mapIndexed { i, mode -> mode.copy(order = i) },
                captionStyle = captionStyle,
            )
        val result = actions?.save(config) ?: return false
        problems =
            result.problems.map { it.message.replaceFirstChar(Char::uppercaseChar) + " (" + where(it.path) + ")" }
        return result is ConfigLoadResult.Loaded
    }

    /** "$.modes[1].name" becomes "mode 2, name". */
    private fun where(path: String): String {
        val mode = Regex("""\$\.modes\[(\d+)]\.?(.*)""").matchEntire(path) ?: return path.removePrefix("$.")
        val number = mode.groupValues[1].toInt()
        val name =
            modes
                .getOrNull(number)
                ?.name
                ?.takeIf { it.isNotBlank() }
                ?.let { "\"$it\"" } ?: "mode ${number + 1}"
        return listOf(name, mode.groupValues[2]).filter { it.isNotEmpty() }.joinToString(", ")
    }

    private fun hideKeyboard() {
        val input = context.getSystemService(InputMethodManager::class.java)
        input?.hideSoftInputFromWindow(windowToken, 0)
        findFocus()?.clearFocus()
    }

    private fun sheetWidth(): Int {
        val metrics = resources.displayMetrics
        return minOf(views.dp(SHEET_WIDTH_DP), (metrics.widthPixels * SHEET_MAX_FRACTION).toInt())
    }

    /** A mode being edited; becomes a [ModeDefinition] again with [toMode]. */
    private class ModeDraft(
        var name: String,
        var from: MonthDay,
        var to: MonthDay?,
        var effect: Effect,
        var intensity: Intensity,
        var caption: String,
        var priority: Int,
        val keywords: MutableSet<String>,
        var takenFrom: MonthDay?,
        var takenTo: MonthDay?,
        /** Capture ranges after the first, kept as they are; the panel edits only the first. */
        val otherRanges: List<DateRule.DateRange>,
    ) {
        var index: Int? = null

        fun toMode(): ModeDefinition {
            val rule = to?.let { DateRule.DateRange(from, it) } ?: DateRule.SingleDate(from)
            val ranges = listOfNotNull(takenFrom?.let { DateRule.DateRange(it, takenTo ?: it) }) + otherRanges
            val filter = PhotoFilter(keywords.toSet(), ranges).takeUnless { it.isEmpty }
            return ModeDefinition(
                name = name.trim(),
                rule = rule,
                effect = effect,
                intensity = intensity,
                caption = caption.trim().ifEmpty { null },
                priority = priority,
                filter = filter,
            )
        }

        companion object {
            fun from(mode: ModeDefinition): ModeDraft {
                val (from, to) =
                    when (val rule = mode.rule) {
                        is DateRule.SingleDate -> rule.date to null
                        is DateRule.DateRange -> rule.from to rule.to
                    }
                val ranges = mode.filter?.captureRanges.orEmpty()
                return ModeDraft(
                    mode.name,
                    from,
                    to,
                    mode.effect,
                    mode.intensity,
                    mode.caption.orEmpty(),
                    mode.priority,
                    mode.filter
                        ?.keywords
                        .orEmpty()
                        .toMutableSet(),
                    ranges.firstOrNull()?.from,
                    ranges.firstOrNull()?.to,
                    ranges.drop(1),
                )
            }

            fun new(name: String) =
                ModeDraft(
                    name,
                    MonthDay.now(),
                    null,
                    Effect.CONFETTI,
                    Intensity.MEDIUM,
                    "",
                    0,
                    LinkedHashSet(),
                    null,
                    null,
                    emptyList(),
                )
        }
    }

    companion object {
        const val TIMEOUT_MS = 120_000L
        private const val SCRIM = 0x66000000
        private const val SLIDE_MS = 200L
        private const val SHEET_WIDTH_DP = 440f
        private const val SHEET_MAX_FRACTION = 0.6f
        private const val SHEET_CORNER_DP = 18f
        private const val HEADER_SP = 22f
        private const val DEFAULT_NIGHT_START = 23
        private const val DEFAULT_NIGHT_END = 7
        private const val MAX_PRIORITY = 99
        private const val NO_SWIPE = -1f
        private const val BACK = "\u2039"
        private const val OPACITY_STEP = 10
        private const val PREVIEW_TEXT = "Happy birthday"
        private const val TEXT_SIZE_STEP = 4

        // The preview is smaller than the frame; 34 sp on the frame is 22 sp here.
        private const val PREVIEW_SCALE = 0.65f

        // A warm-to-cool stand-in for a photo behind the preview caption.
        private val PREVIEW_PHOTO = intArrayOf(0xFFE8A060.toInt(), 0xFF6A9FD8.toInt(), 0xFFF2F2F2.toInt())
        private val INTERVAL_STEPS = listOf(5, 10, 15, 20, 30, 45, 60, 90, 120, 300, 600, 1800, 3600)

        fun timeText(time: LocalTime) = "%02d:%02d".format(time.hour, time.minute)

        /** "sam rivera" becomes "Sam Rivera": keywords are stored case-folded. */
        fun keywordLabel(keyword: String) =
            keyword.split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }

        private fun label(name: String) = name.replaceFirstChar(Char::uppercaseChar)
    }
}
