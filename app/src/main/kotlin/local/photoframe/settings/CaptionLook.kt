package local.photoframe.settings

import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.widget.TextView
import local.photoframe.core.config.CaptionFont
import local.photoframe.core.config.CaptionStyle

/** Turns a [CaptionStyle] into the look of a caption view; used by the frame and the panel preview. */
object CaptionLook {
    /** Gives [view] the style; [scale] shrinks the text size for the panel's preview. */
    fun apply(
        view: TextView,
        style: CaptionStyle,
        scale: Float = 1f,
    ) {
        view.setBackgroundColor(backing(style.backgroundOpacity))
        view.typeface = typeface(style.font)
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.textSize * scale)
    }

    fun typeface(font: CaptionFont): Typeface = Typeface.create(family(font), Typeface.NORMAL)

    /** The name shown in the panel. */
    fun label(font: CaptionFont): String =
        when (font) {
            CaptionFont.SANS -> "Sans"
            CaptionFont.LIGHT -> "Light"
            CaptionFont.CONDENSED -> "Condensed"
            CaptionFont.SERIF -> "Serif"
            CaptionFont.MONO -> "Mono"
            CaptionFont.CASUAL -> "Casual"
            CaptionFont.CURSIVE -> "Handwriting"
        }

    private fun backing(percent: Int) = Color.argb(percent * OPAQUE / CaptionStyle.MAX_BACKGROUND_OPACITY, 0, 0, 0)

    // Families from Android's fonts.xml, present on Android 8.1.
    private fun family(font: CaptionFont): String =
        when (font) {
            CaptionFont.SANS -> "sans-serif"
            CaptionFont.LIGHT -> "sans-serif-light"
            CaptionFont.CONDENSED -> "sans-serif-condensed"
            CaptionFont.SERIF -> "serif"
            CaptionFont.MONO -> "monospace"
            CaptionFont.CASUAL -> "casual"
            CaptionFont.CURSIVE -> "cursive"
        }

    private const val OPAQUE = 255
}
