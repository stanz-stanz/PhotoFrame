package local.photoframe.core.photo.index

import local.photoframe.core.json.Json
import local.photoframe.core.json.JsonArray
import local.photoframe.core.json.JsonNull
import local.photoframe.core.json.JsonNumber
import local.photoframe.core.json.JsonObject
import local.photoframe.core.json.JsonParseException
import local.photoframe.core.json.JsonParser
import local.photoframe.core.json.JsonString
import local.photoframe.core.json.JsonValue
import local.photoframe.core.json.JsonWriter
import local.photoframe.core.photo.Orientation
import local.photoframe.core.photo.PhotoEntry
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * The result of [PhotoIndexStore.load].
 *
 * @property entries the stored entries, or null when there is no usable index.
 * @property warning why a file that exists could not be used; null otherwise.
 */
data class IndexLoad(
    val entries: List<PhotoEntry>?,
    val warning: String?,
)

/**
 * Keeps one index file per card (design D5, D6) in [directory], which may be
 * shared with other files: only names matching this store's pattern are
 * touched.
 *
 * - Files are JSON with a `formatVersion`, written atomically through a
 *   temporary file renamed over the old one.
 * - At most [MAX_VOLUMES] index files are kept. The least recently used are
 *   deleted, where loading or saving counts as use. Use time comes from
 *   [nowMillis] and is stored as the file's modification time.
 *
 * Not thread-safe: use one store from one thread.
 */
class PhotoIndexStore(
    private val directory: File,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val FORMAT_VERSION = 1L
        const val MAX_VOLUMES = 3
        const val FILE_PREFIX = "photo-index-"
        const val FILE_SUFFIX = ".json"
        const val TEMP_SUFFIX = ".json.tmp"

        // Keeps index file names well below the 255-byte limit.
        private const val MAX_ESCAPED_KEY_LENGTH = 128
        private val CAPTURE_FORMAT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE_TIME

        /**
         * Returns the index file name for [volumeKey]. Letters, digits and `-`
         * are kept; every other character becomes `_` and four hex digits, so
         * two different keys never share a file. When that would be longer
         * than 128 characters, the name holds `_h` and the key's SHA-256
         * instead (decision D-014); `_h` never appears in an escaped key, and
         * the file's `volume` field still guards against a hash collision.
         *
         * @throws IllegalArgumentException when the key is empty.
         */
        fun fileNameFor(volumeKey: String): String {
            require(volumeKey.isNotEmpty()) { "volume key is empty" }
            val escaped = StringBuilder()
            for (c in volumeKey) {
                if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-') {
                    escaped.append(c)
                } else {
                    escaped.append('_').append(String.format(Locale.ROOT, "%04x", c.code))
                }
            }
            val body = if (escaped.length <= MAX_ESCAPED_KEY_LENGTH) escaped.toString() else "_h" + sha256Hex(volumeKey)
            return FILE_PREFIX + body + FILE_SUFFIX
        }

        private fun sha256Hex(text: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) sb.append(String.format(Locale.ROOT, "%02x", b.toInt() and 0xFF))
            return sb.toString()
        }
    }

    /** The index file for [volumeKey]. */
    fun fileFor(volumeKey: String): File = File(directory, fileNameFor(volumeKey))

    /**
     * Loads the index for [volumeKey]. Never throws for a missing, unreadable
     * or corrupt file: it returns null entries, with a warning unless the file
     * is simply missing, so the next scan rebuilds the index.
     *
     * The loaded entries are only the previous index for [PhotoIndexer] to
     * compare against. They are never the live library: only a scan that
     * completes confirms which photos are on the card.
     */
    fun load(volumeKey: String): IndexLoad {
        val file = fileFor(volumeKey)
        if (!file.isFile) return IndexLoad(null, null)
        val entries =
            try {
                decode(String(file.readBytes(), Charsets.UTF_8), volumeKey)
            } catch (e: IOException) {
                return IndexLoad(null, "index file unreadable, rebuilding: ${file.name}: ${e.message}")
            } catch (e: JsonParseException) {
                return IndexLoad(null, "index file corrupt, rebuilding: ${file.name}: ${e.message}")
            } catch (e: IndexFormatException) {
                return IndexLoad(null, "index file unusable, rebuilding: ${file.name}: ${e.message}")
            }
        file.setLastModified(nowMillis())
        return IndexLoad(entries, null)
    }

    /**
     * Saves [entries] as the index for [volumeKey], replacing the old file
     * atomically, then deletes the least recently used index files beyond
     * [MAX_VOLUMES].
     *
     * @throws IOException when the file can't be written; the old file is kept.
     */
    fun save(
        volumeKey: String,
        entries: List<PhotoEntry>,
    ) {
        directory.mkdirs()
        val target = fileFor(volumeKey)
        val temp = File(directory, target.name.removeSuffix(FILE_SUFFIX) + TEMP_SUFFIX)
        val bytes = encode(volumeKey, entries).toByteArray(Charsets.UTF_8)
        try {
            FileOutputStream(temp).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (e: IOException) {
            temp.delete()
            throw e
        }
        target.setLastModified(nowMillis())
        evict(keep = target)
    }

    /** The index files in the directory, most recently used first. */
    fun indexFiles(): List<File> {
        val files =
            directory.listFiles { f ->
                f.isFile && f.name.startsWith(FILE_PREFIX) && f.name.endsWith(FILE_SUFFIX)
            } ?: return emptyList()
        return files.sortedWith(compareByDescending<File> { it.lastModified() }.thenBy { it.name })
    }

    private fun evict(keep: File) {
        val others = indexFiles().filter { it.name != keep.name }
        for (old in others.drop(MAX_VOLUMES - 1)) {
            old.delete()
            File(directory, old.name.removeSuffix(FILE_SUFFIX) + TEMP_SUFFIX).delete()
        }
    }

    private fun encode(
        volumeKey: String,
        entries: List<PhotoEntry>,
    ): String {
        val items =
            entries.map { e ->
                Json.obj(
                    "path" to Json.str(e.relativePath),
                    "size" to Json.num(e.sizeBytes),
                    "mtime" to Json.num(e.modifiedMillis),
                    "keywords" to Json.arr(e.keywords.map { Json.str(it) }),
                    "capture" to (e.captureDateTime?.let { Json.str(CAPTURE_FORMAT.format(it)) } ?: Json.nul()),
                    "orientation" to Json.num(e.orientation.toLong()),
                )
            }
        val root =
            Json.obj(
                "formatVersion" to Json.num(FORMAT_VERSION),
                "volume" to Json.str(volumeKey),
                "entries" to Json.arr(items),
            )
        return JsonWriter.write(root)
    }

    private class IndexFormatException(
        message: String,
    ) : Exception(message)

    private fun decode(
        text: String,
        volumeKey: String,
    ): List<PhotoEntry> {
        val root = JsonParser.parse(text) as? JsonObject ?: throw IndexFormatException("not an object")
        val version = (root["formatVersion"] as? JsonNumber)?.toLongOrNull()
        if (version != FORMAT_VERSION) throw IndexFormatException("unknown formatVersion ${root["formatVersion"]}")
        val volume = (root["volume"] as? JsonString)?.value
        if (volume != volumeKey) throw IndexFormatException("index is for volume $volume")
        val items = (root["entries"] as? JsonArray)?.items ?: throw IndexFormatException("entries missing")
        val seen = HashSet<String>(items.size * 2)
        return items.mapIndexed { i, item ->
            val entry = decodeEntry(item) ?: throw IndexFormatException("entry $i is invalid")
            if (!seen.add(entry.relativePath)) throw IndexFormatException("entry $i repeats a path")
            entry
        }
    }

    private fun decodeEntry(item: JsonValue): PhotoEntry? {
        val o = item as? JsonObject ?: return null
        val path = (o["path"] as? JsonString)?.value?.takeIf { it.isNotEmpty() } ?: return null
        val size = (o["size"] as? JsonNumber)?.toLongOrNull()?.takeIf { it >= 0 } ?: return null
        val mtime = (o["mtime"] as? JsonNumber)?.toLongOrNull() ?: return null
        val keywordItems = (o["keywords"] as? JsonArray)?.items ?: return null
        val keywords = LinkedHashSet<String>()
        for (k in keywordItems) keywords.add((k as? JsonString)?.value ?: return null)
        val capture =
            when (val c = o["capture"]) {
                is JsonNull -> {
                    null
                }

                is JsonString -> {
                    try {
                        LocalDateTime.parse(c.value, CAPTURE_FORMAT)
                    } catch (e: DateTimeParseException) {
                        return null
                    }
                }

                else -> {
                    return null
                }
            }
        val orientation =
            (o["orientation"] as? JsonNumber)
                ?.toLongOrNull()
                ?.takeIf { it in Orientation.NORMAL..Orientation.MAX }
                ?: return null
        return PhotoEntry(path, size, mtime, keywords, capture, orientation.toInt())
    }
}
