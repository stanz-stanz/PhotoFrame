package local.photoframe.core.config

/**
 * What the frame runs with after reading `frame.json` (frame-config spec,
 * "Missing configuration" and "Behaviour with a rejected configuration").
 */
sealed class ConfigLoadResult {
    /** The settings to run with: the file's, or [FrameConfig.DEFAULTS]. */
    abstract val config: FrameConfig

    /** Problems to list on the maintenance screen; empty unless [Rejected]. */
    open val problems: List<ConfigProblem> get() = emptyList()

    /** True while the "configuration has errors" notice should be shown. */
    val showsErrorNotice: Boolean get() = this is Rejected

    /** The file is valid and its settings apply. */
    data class Loaded(
        override val config: FrameConfig,
    ) : ConfigLoadResult()

    /** There is no `frame.json`: defaults, no modes, and no error. */
    object Missing : ConfigLoadResult() {
        override val config: FrameConfig get() = FrameConfig.DEFAULTS

        override fun toString(): String = "Missing"
    }

    /** The file was rejected: defaults and no modes, with every problem found. */
    data class Rejected(
        override val problems: List<ConfigProblem>,
    ) : ConfigLoadResult() {
        override val config: FrameConfig get() = FrameConfig.DEFAULTS
    }
}

/**
 * Turns the contents of `frame.json` into a [ConfigLoadResult]. Reading the
 * file from the card is the app's job; it passes the text, or null when the
 * file does not exist. Call again on each mount or reload request.
 */
object FrameConfigLoader {
    fun load(text: String?): ConfigLoadResult {
        if (text == null) return ConfigLoadResult.Missing
        val validation = FrameConfigValidator.validate(text)
        val config = validation.config
        return if (config != null) ConfigLoadResult.Loaded(config) else ConfigLoadResult.Rejected(validation.problems)
    }
}
