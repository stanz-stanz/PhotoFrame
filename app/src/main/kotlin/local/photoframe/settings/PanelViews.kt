package local.photoframe.settings

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.Switch
import android.widget.TextView
import java.time.Month
import java.time.MonthDay
import java.time.format.TextStyle
import java.util.Locale

/**
 * Builds the rows of the settings panel in one dark style (design D15): plain
 * framework views added to [column]. [onEdit] runs on every change, so the
 * panel can restart its idle timeout while the owner types.
 */
class PanelViews(
    private val context: Context,
    private val column: LinearLayout,
    private val onEdit: () -> Unit,
) {
    private val density = context.resources.displayMetrics.density

    fun dp(value: Float) = (value * density).toInt()

    fun section(title: String) {
        divider()
        column.addView(
            text(title, TITLE_SP, Color.WHITE).apply {
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(PAD_DP), dp(SECTION_TOP_DP), dp(PAD_DP), dp(SECTION_BOTTOM_DP))
            },
        )
    }

    /** A tappable row: [label] on the left, [value] and a chevron on the right. */
    fun row(
        label: String,
        value: String? = null,
        subtitle: String? = null,
        onClick: () -> Unit,
    ) {
        val labels =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(label, BODY_SP, PRIMARY))
                subtitle?.let { addView(text(it, SMALL_SP, SECONDARY)) }
            }
        column.addView(
            line().apply {
                addView(labels, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                value?.let { addView(text(it, BODY_SP, SECONDARY)) }
                addView(text(CHEVRON, TITLE_SP, SECONDARY).apply { setPadding(dp(GAP_DP), 0, 0, 0) })
                background = pressable()
                setOnClickListener { onClick() }
            },
        )
    }

    fun switchRow(
        label: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit,
    ) {
        column.addView(
            line().apply {
                addView(
                    text(label, BODY_SP, PRIMARY),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
                )
                addView(
                    Switch(context).apply {
                        isChecked = checked
                        setOnCheckedChangeListener { _, on ->
                            onEdit()
                            onChange(on)
                        }
                    },
                )
            },
        )
    }

    /** A value changed with minus and plus buttons, so no keyboard is needed. */
    fun stepper(
        label: String,
        value: String,
        onMinus: () -> Unit,
        onPlus: () -> Unit,
    ) {
        column.addView(
            line().apply {
                addView(
                    text(label, BODY_SP, PRIMARY),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
                )
                addView(chip(MINUS) { onMinus() }.apply { contentDescription = "Less $label" })
                addView(text(value, BODY_SP, Color.WHITE).apply { minWidth = dp(VALUE_WIDTH_DP) })
                addView(chip(PLUS) { onPlus() }.apply { contentDescription = "More $label" })
            },
        )
    }

    /** One choice out of [options], shown as a row of chips. */
    fun choice(
        label: String,
        options: List<String>,
        selected: Int,
        onSelect: (Int) -> Unit,
    ) {
        column.addView(
            line().apply {
                addView(
                    text(label, BODY_SP, PRIMARY),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
                )
                options.forEachIndexed { i, option -> addView(chip(option, i == selected) { onSelect(i) }) }
            },
        )
    }

    fun field(
        label: String,
        value: String,
        hint: String,
        onChange: (String) -> Unit,
    ): EditText {
        column.addView(text(label, SMALL_SP, SECONDARY).apply { setPadding(dp(PAD_DP), dp(GAP_DP), dp(PAD_DP), 0) })
        val edit =
            EditText(context).apply {
                setText(value)
                contentDescription = label
                this.hint = hint
                setHintTextColor(SECONDARY)
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, BODY_SP)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                setSingleLine()
                addTextChangedListener(
                    object : TextWatcher {
                        override fun beforeTextChanged(
                            s: CharSequence?,
                            start: Int,
                            count: Int,
                            after: Int,
                        ) = Unit

                        override fun onTextChanged(
                            s: CharSequence?,
                            start: Int,
                            before: Int,
                            count: Int,
                        ) = Unit

                        override fun afterTextChanged(s: Editable) {
                            onEdit()
                            onChange(s.toString())
                        }
                    },
                )
            }
        column.addView(
            edit,
            LinearLayout
                .LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    marginStart = dp(PAD_DP)
                    marginEnd = dp(PAD_DP)
                },
        )
        return edit
    }

    fun check(
        label: String,
        detail: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit,
    ) {
        column.addView(
            line().apply {
                addView(
                    CheckBox(context).apply {
                        text = label
                        isChecked = checked
                        setTextColor(PRIMARY)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, BODY_SP)
                        setOnCheckedChangeListener { _, on ->
                            onEdit()
                            onChange(on)
                        }
                    },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
                )
                addView(text(detail, SMALL_SP, SECONDARY))
            },
        )
    }

    fun note(
        value: String,
        color: Int = SECONDARY,
    ) {
        column.addView(
            text(value, SMALL_SP, color).apply { setPadding(dp(PAD_DP), dp(GAP_DP), dp(PAD_DP), dp(GAP_DP)) },
        )
    }

    fun button(
        label: String,
        color: Int,
        onClick: () -> Unit,
    ) {
        column.addView(
            text(label, BODY_SP, color).apply {
                gravity = Gravity.CENTER
                setPadding(dp(PAD_DP), dp(ROW_PAD_DP), dp(PAD_DP), dp(ROW_PAD_DP))
                background = pressable()
                setOnClickListener { onClick() }
            },
        )
    }

    fun divider() {
        column.addView(
            View(context).apply { setBackgroundColor(DIVIDER) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1f)).apply { topMargin = dp(GAP_DP) },
        )
    }

    fun text(
        value: String,
        sp: Float,
        color: Int,
    ) = TextView(context).apply {
        text = value
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    }

    fun chip(
        label: String,
        selected: Boolean = false,
        onClick: () -> Unit,
    ) = text(label, BODY_SP, if (selected) Color.WHITE else PRIMARY).apply {
        gravity = Gravity.CENTER
        minWidth = dp(CHIP_MIN_DP)
        setPadding(dp(GAP_DP), dp(GAP_DP), dp(GAP_DP), dp(GAP_DP))
        background = rounded(if (selected) ACCENT else CHIP)
        layoutParams =
            LinearLayout
                .LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    marginStart = dp(GAP_DP / 2)
                }
        setOnClickListener {
            onEdit()
            onClick()
        }
    }

    private fun line() =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ROW_DP)
            setPadding(dp(PAD_DP), dp(ROW_PAD_DP), dp(PAD_DP), dp(ROW_PAD_DP))
        }

    private fun pressable() =
        android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), rounded(SELECTED))
            addState(intArrayOf(), rounded(Color.TRANSPARENT))
        }

    fun rounded(color: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(CORNER_DP).toFloat()
        }

    /** Picks a month and day, for date rules that recur every year. */
    fun pickMonthDay(
        title: String,
        initial: MonthDay,
        onPick: (MonthDay) -> Unit,
    ) {
        val month =
            NumberPicker(context).apply {
                minValue = 1
                maxValue = MONTHS
                displayedValues = Array(MONTHS) { Month.of(it + 1).getDisplayName(TextStyle.FULL, Locale.ENGLISH) }
                value = initial.monthValue
                wrapSelectorWheel = true
            }
        val day =
            NumberPicker(context).apply {
                minValue = 1
                maxValue = Month.of(initial.monthValue).maxLength()
                value = initial.dayOfMonth
            }
        month.setOnValueChangedListener { _, _, m ->
            onEdit()
            day.maxValue = Month.of(m).maxLength()
        }
        val pickers =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                addView(day)
                addView(month)
            }
        AlertDialog
            .Builder(context, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle(title)
            .setView(pickers)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("OK") { _, _ -> onPick(MonthDay.of(month.value, day.value)) }
            .show()
    }

    companion object {
        const val PANEL_BACKGROUND = 0xFF1E1E1E.toInt()
        const val PRIMARY = 0xFFE6E6E6.toInt()
        const val SECONDARY = 0xFF9A9A9A.toInt()
        const val SELECTED = 0xFF383838.toInt()
        const val CHIP = 0xFF2C2C2C.toInt()
        const val DIVIDER = 0xFF333333.toInt()
        const val ACCENT = 0xFF4C8DFF.toInt()
        const val DANGER = 0xFFFF6B6B.toInt()
        const val TITLE_SP = 20f
        const val BODY_SP = 17f
        const val SMALL_SP = 14f
        const val PAD_DP = 20f
        const val GAP_DP = 8f
        const val ROW_DP = 52f
        const val ROW_PAD_DP = 6f
        const val CORNER_DP = 10f
        private const val SECTION_TOP_DP = 14f
        private const val SECTION_BOTTOM_DP = 4f
        private const val VALUE_WIDTH_DP = 72f
        private const val CHIP_MIN_DP = 44f
        private const val MONTHS = 12
        private const val CHEVRON = "\u203a"
        private const val MINUS = "\u2212"
        private const val PLUS = "+"

        /** "3 March" style, for date rules. */
        fun dayName(day: MonthDay) = "${day.dayOfMonth} ${day.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}"
    }
}
