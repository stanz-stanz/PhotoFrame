package local.photoframe.settings

import local.photoframe.core.config.ConfigLoadResult
import local.photoframe.core.config.FrameConfig
import local.photoframe.core.config.FrameConfigLoader
import local.photoframe.core.config.FrameConfigWriter
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Where the settings in use came from (design D15). */
enum class ConfigSource { TABLET, CARD, DEFAULTS }

/**
 * The settings saved from the settings panel: a version 1 `frame.json` in the
 * app's own storage (design D15). It wins over the card's `frame.json`.
 */
class SettingsStore(
    dir: File,
) {
    private val file = File(dir, FILE_NAME)
    private val temp = File(dir, "$FILE_NAME.tmp")

    /** The saved file's text, or null when nothing has been saved. A leftover temp file is ignored. */
    fun read(): String? =
        try {
            if (file.isFile) file.readText(Charsets.UTF_8) else null
        } catch (e: IOException) {
            null
        }

    /**
     * Validates [config] as the card's file would be, and saves it only if it
     * passes. The write goes to a temp file, is synced, then renamed, so a power
     * cut leaves either the old or the new settings. Returns the validation.
     */
    fun save(config: FrameConfig): ConfigLoadResult {
        val text = FrameConfigWriter.write(config)
        val result = FrameConfigLoader.load(text)
        if (result !is ConfigLoadResult.Loaded) return result
        file.parentFile?.mkdirs()
        FileOutputStream(temp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!temp.renameTo(file)) throw IOException("could not rename $temp to $file")
        return result
    }

    /** Removes the saved settings, so the card's `frame.json` applies again; used by tests. */
    fun clear() {
        file.delete()
        temp.delete()
    }

    companion object {
        const val FILE_NAME = "frame.json"
    }
}
