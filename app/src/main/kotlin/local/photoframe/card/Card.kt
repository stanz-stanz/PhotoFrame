package local.photoframe.card

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Environment
import java.io.File

/** A mounted removable card (design D5). [uuid] keys the photo index; it may be absent. */
data class Card(
    val root: File,
    val uuid: String?,
) {
    /** The only photo source (photo-library spec, "Photo location"). */
    val photos: File get() = File(root, PHOTOS_PATH)

    companion object {
        const val PHOTOS_PATH = "PhotoFrame/photos"
        const val CONFIG_PATH = "PhotoFrame/frame.json"
    }
}

/** Finds the mounted removable card, as proven on the tablet in task 2.3. */
object CardLocator {
    fun find(context: Context): Card? {
        val suffix = "/Android/data/${context.packageName}/files"
        for (dir in context.getExternalFilesDirs(null)) {
            if (dir == null || !Environment.isExternalStorageRemovable(dir)) continue
            if (Environment.getExternalStorageState(dir) != Environment.MEDIA_MOUNTED) continue
            val root = File(dir.absolutePath.removeSuffix(suffix))
            // A removable volume is mounted at /storage/<UUID>.
            return Card(root, root.name.takeIf { it.isNotEmpty() })
        }
        return null
    }
}

/**
 * Calls [onChange] on the main thread whenever a card is mounted, unmounted,
 * ejected or removed, including a card inserted after the app started
 * (design D5). [removed] is true for the events that take the card away.
 */
class CardWatcher(
    private val context: Context,
    private val onChange: (removed: Boolean) -> Unit,
) {
    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                onChange(intent.action != Intent.ACTION_MEDIA_MOUNTED)
            }
        }

    fun start() {
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_MEDIA_MOUNTED)
                addAction(Intent.ACTION_MEDIA_UNMOUNTED)
                addAction(Intent.ACTION_MEDIA_EJECT)
                addAction(Intent.ACTION_MEDIA_REMOVED)
                addDataScheme("file")
            }
        context.registerReceiver(receiver, filter)
    }

    fun stop() {
        context.unregisterReceiver(receiver)
    }
}
