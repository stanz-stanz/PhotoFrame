package local.photoframe.card

import android.os.Handler
import android.os.Looper
import local.photoframe.core.config.ConfigLoadResult
import local.photoframe.core.config.FrameConfigLoader
import local.photoframe.core.log.LogEvents
import local.photoframe.core.log.LogField
import local.photoframe.core.log.Logger
import local.photoframe.core.photo.PhotoEntry
import local.photoframe.core.photo.index.PhotoIndexStore
import local.photoframe.core.photo.index.PhotoIndexer
import local.photoframe.settings.ConfigSource
import local.photoframe.settings.SettingsStore
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** What the frame can show about its photo source. */
sealed class LibraryState {
    object NoCard : LibraryState()

    object Indexing : LibraryState()

    /** The card has no `PhotoFrame/photos` folder, or it holds no accepted files. */
    object NoPhotos : LibraryState()

    data class Ready(
        val card: Card,
        val photos: List<PhotoEntry>,
        val config: ConfigLoadResult,
        val configSource: ConfigSource,
    ) : LibraryState()
}

/**
 * Indexes the card on one background thread and reports the result on the
 * main thread (photo-library spec). A newer [refresh] makes an older scan's
 * result stale, so a removed or replaced card never shows old photos.
 */
class Library(
    indexDir: File,
    private val settings: SettingsStore,
    private val logger: Logger,
    private val onState: (LibraryState) -> Unit,
) {
    private val store = PhotoIndexStore(indexDir)
    private val indexer = PhotoIndexer()
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "frame-index").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var generation = 0

    /** Re-reads the card; [card] null means no card is mounted. Call on the main thread. */
    fun refresh(card: Card?) {
        val mine = ++generation
        if (card == null) {
            onState(LibraryState.NoCard)
            return
        }
        onState(LibraryState.Indexing)
        worker.execute {
            val state = index(card)
            main.post { if (mine == generation) onState(state) }
        }
    }

    private fun index(card: Card): LibraryState {
        val result =
            try {
                indexer.refresh(card.photos, store, card.uuid)
            } catch (e: IOException) {
                // The card went away mid-scan; the watcher reports the removal.
                logger.warn(LogEvents.CARD_REMOVED, LogField.string("during", "index"))
                return LibraryState.NoCard
            }
        for (warning in result.warnings) {
            logger.warn(
                LogEvents.PHOTO_UNREADABLE,
                LogField.photo(warning.relativePath),
                LogField.string("reason", warning.reason),
            )
        }
        logger.info(
            LogEvents.LIBRARY_INDEXED,
            LogField.long("photos", result.stats.totalCount.toLong()),
            LogField.long("reread", result.stats.rereadCount.toLong()),
            LogField.long("removed", result.stats.removedCount.toLong()),
            LogField.long("durationMs", result.stats.durationMillis),
            LogField.bool("folderMissing", result.rootMissing),
            LogField.bool("indexSaved", result.saveWarning == null && card.uuid != null),
            *listOfNotNull(result.saveWarning?.let { LogField.string("saveWarning", it) }).toTypedArray(),
        )
        return if (result.entries.isEmpty()) {
            LibraryState.NoPhotos
        } else {
            loadConfig(card).let { (config, source) -> LibraryState.Ready(card, result.entries, config, source) }
        }
    }

    /**
     * Reads the settings saved on the tablet, else `PhotoFrame/frame.json`
     * (frame-config spec, design D15); neither means defaults.
     */
    private fun loadConfig(card: Card): Pair<ConfigLoadResult, ConfigSource> {
        val saved = settings.read()
        val text = saved ?: readCardConfig(card)
        val source =
            when {
                saved != null -> ConfigSource.TABLET
                text != null -> ConfigSource.CARD
                else -> ConfigSource.DEFAULTS
            }
        val result = FrameConfigLoader.load(text)
        if (result.showsErrorNotice) {
            logger.warn(LogEvents.CONFIG_REJECTED, LogField.strings("problems", result.problems.map { it.toString() }))
        } else {
            logger.info(
                LogEvents.CONFIG_LOADED,
                LogField.string("source", source.name.lowercase()),
                LogField.long(
                    "modes",
                    result.config.modes.size
                        .toLong(),
                ),
            )
        }
        return result to source
    }

    private fun readCardConfig(card: Card): String? {
        val file = File(card.root, Card.CONFIG_PATH)
        return try {
            if (file.isFile) file.readText(Charsets.UTF_8) else null
        } catch (e: IOException) {
            null
        }
    }
}
