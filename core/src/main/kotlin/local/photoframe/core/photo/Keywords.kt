package local.photoframe.core.photo

import java.text.Normalizer
import java.util.Locale

/** Keyword comparison rules shared by metadata reading and mode filters (photo-library spec). */
object Keywords {
    /** NFC-normalises, trims and case-folds [raw]; returns null when nothing is left. */
    fun normalize(raw: String): String? {
        val trimmed = Normalizer.normalize(raw, Normalizer.Form.NFC).trim()
        return if (trimmed.isEmpty()) null else trimmed.lowercase(Locale.ROOT)
    }

    /** Normalises every keyword in [raw], dropping empty ones. */
    fun normalizeAll(raw: Iterable<String>): Set<String> = raw.mapNotNullTo(LinkedHashSet()) { normalize(it) }
}
