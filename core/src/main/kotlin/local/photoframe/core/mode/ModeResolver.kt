package local.photoframe.core.mode

import local.photoframe.core.config.ModeDefinition
import local.photoframe.core.time.FrameClock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Why [ModeState.mode] is what it is. */
enum class ModeSource {
    /** A mode's date rule applies today. */
    DATE_RULE,

    /** The owner chose a mode, or no mode, on the maintenance screen. */
    OVERRIDE,

    /** No date rule applies today and no override is in effect. */
    NONE,

    /** The clock's year is earlier than the build year, so no mode is active. */
    INVALID_CLOCK,
}

/**
 * The result of one mode evaluation.
 *
 * @property mode the active mode, or null when none is active.
 * @property source why [mode] is active, or why none is.
 * @property clockValid false when the clock's year is before the build year.
 * @property evaluatedAt the clock reading used for this evaluation.
 * @property nextEvaluation the next local midnight, when the result must be evaluated again.
 */
data class ModeState(
    val mode: ModeDefinition?,
    val source: ModeSource,
    val clockValid: Boolean,
    val evaluatedAt: ZonedDateTime,
    val nextEvaluation: ZonedDateTime,
)

/**
 * A manual mode choice from the maintenance screen (modes spec, "Manual
 * override"). It is in effect from [setAt] until [expiresAt], the first
 * local midnight after it was set.
 *
 * @property modeName the chosen mode's name, or null for "no mode".
 */
data class ManualOverride(
    val modeName: String?,
    val setAt: Instant,
    val expiresAt: Instant,
) {
    /** True when [now] is in `[setAt, expiresAt)`. */
    fun isInEffect(now: Instant): Boolean = !now.isBefore(setAt) && now.isBefore(expiresAt)

    companion object {
        /** An override of [modeName] (null for "no mode") set at [now], ending at the next local midnight. */
        fun startingAt(
            modeName: String?,
            now: ZonedDateTime,
        ): ManualOverride = ManualOverride(modeName, now.toInstant(), nextMidnight(now).toInstant())
    }
}

/** The first local midnight after [now], in [now]'s time zone. Correct on DST transition days. */
fun nextMidnight(now: ZonedDateTime): ZonedDateTime = nextMidnight(now.toLocalDate(), now.zone)

private fun nextMidnight(
    date: LocalDate,
    zone: ZoneId,
): ZonedDateTime = date.plusDays(1).atStartOfDay(zone)

/**
 * Decides which mode is active (modes spec, design D10). Stateless: the
 * caller keeps the current [ManualOverride] and calls [resolve] at each
 * [ModeState.nextEvaluation] and whenever the clock, date or time zone changes.
 *
 * @param buildYear the year the app was built; earlier clock years are implausible.
 */
class ModeResolver(
    private val clock: FrameClock,
    private val buildYear: Int,
) {
    /** A manual override of [modeName] (null for "no mode") set now. */
    fun override(modeName: String?): ManualOverride = ManualOverride.startingAt(modeName, clock.now())

    /**
     * Resolves the active mode from [modes] (in file order) and an optional
     * [override]. Precedence: an invalid clock activates nothing; then an
     * override in effect whose mode is configured (or "no mode"); then date rules.
     */
    fun resolve(
        modes: List<ModeDefinition>,
        override: ManualOverride? = null,
    ): ModeState {
        val now = clock.now()
        val next = nextMidnight(now)
        if (now.year < buildYear) {
            return ModeState(
                null,
                ModeSource.INVALID_CLOCK,
                clockValid = false,
                evaluatedAt = now,
                nextEvaluation = next,
            )
        }
        if (override != null && override.isInEffect(now.toInstant())) {
            val name = override.modeName
            if (name == null) {
                return ModeState(null, ModeSource.OVERRIDE, clockValid = true, evaluatedAt = now, nextEvaluation = next)
            }
            val chosen = modes.firstOrNull { it.name == name }
            if (chosen != null) {
                return ModeState(
                    chosen,
                    ModeSource.OVERRIDE,
                    clockValid = true,
                    evaluatedAt = now,
                    nextEvaluation = next,
                )
            }
        }
        val byRule = activeByRule(modes, now.toLocalDate())
        val source = if (byRule != null) ModeSource.DATE_RULE else ModeSource.NONE
        return ModeState(byRule, source, clockValid = true, evaluatedAt = now, nextEvaluation = next)
    }

    companion object {
        /**
         * The mode whose date rule applies on [date]: highest priority, then
         * lowest [ModeDefinition.order], then first in [modes].
         */
        fun activeByRule(
            modes: List<ModeDefinition>,
            date: LocalDate,
        ): ModeDefinition? {
            var best: ModeDefinition? = null
            for (mode in modes) {
                if (!DateRules.matches(mode.rule, date)) continue
                val current = best
                if (current == null ||
                    mode.priority > current.priority ||
                    (mode.priority == current.priority && mode.order < current.order)
                ) {
                    best = mode
                }
            }
            return best
        }
    }
}
