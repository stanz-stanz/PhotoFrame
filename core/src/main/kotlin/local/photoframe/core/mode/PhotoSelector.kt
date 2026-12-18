package local.photoframe.core.mode

import local.photoframe.core.config.ModeDefinition
import local.photoframe.core.config.PhotoFilter
import local.photoframe.core.photo.Keywords
import local.photoframe.core.photo.PhotoEntry

/** How a [PhotoSelection] was built. */
enum class SelectionReason(
    val usedFallback: Boolean,
) {
    /** The active mode's filter matched at least one photo. */
    FILTERED(false),

    /** No mode is active, so all photos are shown. */
    NO_MODE(true),

    /** The active mode has no filter, or an empty one, so all photos are shown. */
    NO_FILTER(true),

    /** The active mode's filter matched no photo, so all photos are shown. */
    NO_MATCH(true),
}

/**
 * The photos to show and why.
 *
 * @property photos the selection, in the input order.
 */
data class PhotoSelection(
    val photos: List<PhotoEntry>,
    val reason: SelectionReason,
) {
    /** True when all photos are shown because no filter applied or nothing matched. */
    val usedFallback: Boolean get() = reason.usedFallback
}

/** Builds the photo selection for the active mode (modes spec, "Photo filter" and "Fallback to all photos"). */
object PhotoSelector {
    /** Selects from [all] for [activeMode] (null when no mode is active). */
    fun select(
        all: List<PhotoEntry>,
        activeMode: ModeDefinition?,
    ): PhotoSelection {
        if (activeMode == null) return PhotoSelection(all, SelectionReason.NO_MODE)
        val filter = activeMode.filter
        if (filter == null || filter.isEmpty) return PhotoSelection(all, SelectionReason.NO_FILTER)
        val matcher = FilterMatcher(filter)
        val matched = all.filter(matcher::matches)
        return if (matched.isEmpty()) {
            PhotoSelection(all, SelectionReason.NO_MATCH)
        } else {
            PhotoSelection(matched, SelectionReason.FILTERED)
        }
    }

    private class FilterMatcher(
        private val filter: PhotoFilter,
    ) {
        private val keywords: Set<String> = Keywords.normalizeAll(filter.keywords)

        fun matches(photo: PhotoEntry): Boolean {
            if (keywords.isNotEmpty() &&
                photo.keywords.any { raw -> Keywords.normalize(raw)?.let { it in keywords } == true }
            ) {
                return true
            }
            val captured = photo.captureDateTime ?: return false
            val date = captured.toLocalDate()
            return filter.captureRanges.any { DateRules.matches(it, date) }
        }
    }
}
