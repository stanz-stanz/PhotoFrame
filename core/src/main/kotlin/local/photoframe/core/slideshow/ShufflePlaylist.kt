package local.photoframe.core.slideshow

import java.util.Random

/**
 * Shuffle playlist for the slideshow (slideshow spec: "Shuffle without
 * repeats" and "Selection change").
 *
 * Each item of the current selection is returned once per cycle, in random
 * order. When a new cycle starts and the selection holds more than one item,
 * its first item is never the item returned last. Items are identified by
 * [keyOf]; for photos this is `PhotoEntry::relativePath`.
 *
 * A new selection given to [setSelection] takes effect at the next call to
 * [next], so the item being shown is never interrupted. When the new selection
 * holds the same set of keys as the current one, the cycle progress is kept.
 *
 * Memory is O(n) for n items. Not thread-safe: call it from one thread, or
 * guard it externally.
 *
 * @param random source of randomness; inject a seeded instance for tests.
 * @param keyOf stable identity of an item.
 */
class ShufflePlaylist<T : Any>(
    private val random: Random,
    private val keyOf: (T) -> String,
) {
    /** Current selection by key, in the order it was given. */
    private var itemsByKey: LinkedHashMap<String, T> = LinkedHashMap()

    /** Keys of the current cycle in display order. */
    private var order: Array<String> = emptyArray()

    /** Index in [order] of the next item to return. */
    private var position = 0

    /** Key of the item returned last, or null when none was returned yet. */
    private var lastKey: String? = null

    /** Selection waiting for the next call to [next], or null when none. */
    private var pending: List<T>? = null

    /** Number of distinct items in the current selection, ignoring a pending one. */
    val size: Int
        get() = itemsByKey.size

    /**
     * Sets the selection to use from the next call to [next]. When called more
     * than once before [next], the last call wins. Items with a duplicate key
     * are ignored after the first one.
     */
    fun setSelection(items: List<T>) {
        pending = ArrayList(items)
    }

    /** Returns the next item to show, or null when the selection is empty. */
    fun next(): T? {
        applyPending()
        val count = order.size
        if (count == 0) return null
        if (position >= count) startCycle()
        val key = order[position++]
        lastKey = key
        return itemsByKey.getValue(key)
    }

    private fun applyPending() {
        val items = pending ?: return
        pending = null
        val byKey = LinkedHashMap<String, T>(capacityFor(items.size))
        for (item in items) {
            val key = keyOf(item)
            if (!byKey.containsKey(key)) byKey[key] = item
        }
        if (byKey.keys == itemsByKey.keys) {
            // Same selection: keep the cycle, but return the newest instances.
            itemsByKey = byKey
            return
        }
        itemsByKey = byKey
        order = byKey.keys.toTypedArray()
        // Force a new cycle on the next item.
        position = order.size
    }

    private fun startCycle() {
        val keys = order
        for (i in keys.size - 1 downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = keys[i]
            keys[i] = keys[j]
            keys[j] = tmp
        }
        if (keys.size > 1 && keys[0] == lastKey) {
            val j = 1 + random.nextInt(keys.size - 1)
            val tmp = keys[0]
            keys[0] = keys[j]
            keys[j] = tmp
        }
        position = 0
    }

    private fun capacityFor(count: Int): Int = maxOf(16, (count / 0.75f).toInt() + 1)
}
