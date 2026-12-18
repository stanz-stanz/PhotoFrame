package local.photoframe.core.effects

import local.photoframe.core.config.Effect
import local.photoframe.core.config.Intensity
import local.photoframe.core.json.JsonPosition

/** An inclusive range of values; each particle draws its own value from it. */
data class ValueRange(
    val min: Float,
    val max: Float,
)

/**
 * Rendering settings for one effect at one intensity, from
 * `app/src/main/assets/effects.json` (design D9). Lengths are in dp, so the
 * renderer scales them by the screen density.
 */
data class EffectSettings(
    /** `maxParticles`: the most particles on screen at once (fixed array size). */
    val maxParticles: Int,
    /** `spawnPerSecond`: new particles per second at the top edge, while below [maxParticles]. */
    val spawnPerSecond: Float,
    /** `fallSpeedDpPerSecond`: downward speed. */
    val fallSpeedDpPerSecond: ValueRange,
    /** `sizeDp`: particle size. */
    val sizeDp: ValueRange,
    /** `driftDpPerSecond`: sideways speed, in either direction. Snow only, otherwise null. */
    val driftDpPerSecond: ValueRange?,
    /** `rotationDegreesPerSecond`: spin speed, in either direction. Confetti only, otherwise null. */
    val rotationDegreesPerSecond: ValueRange?,
    /** `colors`: ARGB colour ints (`#RRGGBB` is opaque), at least one. */
    val colors: List<Int>,
)

/** The full validated table: settings for every effect except [Effect.NONE], at every intensity. */
class EffectsCatalog(
    private val settings: Map<Effect, Map<Intensity, EffectSettings>>,
) {
    /** Settings for [effect] at [intensity], or null for [Effect.NONE]. */
    fun settings(
        effect: Effect,
        intensity: Intensity,
    ): EffectSettings? = settings[effect]?.get(intensity)
}

/** One problem in `effects.json`: a JSON path such as `$.effects.snow.high.maxParticles`. */
data class EffectsProblem(
    val path: String,
    val position: JsonPosition,
    val message: String,
) {
    override fun toString(): String = "$path ($position): $message"
}

/** Result of [EffectsLoader.load]. */
sealed class EffectsLoadResult {
    data class Loaded(
        val catalog: EffectsCatalog,
    ) : EffectsLoadResult()

    /** Every problem found, in the order the file was checked. */
    data class Rejected(
        val problems: List<EffectsProblem>,
    ) : EffectsLoadResult()
}
