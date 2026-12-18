package local.photoframe.card

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * Task 6.3 verify line: mount, remove and remount the removable card. Runs
 * on the emulator's simulated card (scripts/dev/emulator.sh); skipped when
 * no removable volume exists.
 */
@RunWith(AndroidJUnit4::class)
class CardTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun shell(command: String): String {
        val fd = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun publicVolume(): String? =
        shell("sm list-volumes public")
            .lineSequence()
            .map { it.trim().split(" ") }
            .firstOrNull { it.size >= 2 }
            ?.get(0)

    private fun waitFor(
        timeoutMs: Long,
        condition: () -> Boolean,
    ): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (condition()) return true
            SystemClock.sleep(100)
        }
        return condition()
    }

    @Test
    fun cardIsFoundLostAndFoundAgainWithEvents() {
        val volume = publicVolume()
        assumeTrue("no removable volume on this device", volume != null)
        shell("sm mount $volume")
        assertTrue("card not mounted at start", waitFor(10_000) { CardLocator.find(context) != null })
        val first = CardLocator.find(context)
        assertNotNull(first)
        assertTrue(first!!.root.absolutePath.startsWith("/storage/"))

        val events = Collections.synchronizedList(ArrayList<Boolean>())
        val watcher = CardWatcher(context) { removed -> events.add(removed) }
        instrumentation.runOnMainSync { watcher.start() }
        try {
            shell("sm unmount $volume")
            // Photo-library spec: the missing-card message within 5 seconds.
            assertTrue("card still found after unmount", waitFor(5_000) { CardLocator.find(context) == null })
            assertTrue("no removal event", waitFor(5_000) { events.contains(true) })

            shell("sm mount $volume")
            assertTrue("card not found after remount", waitFor(10_000) { CardLocator.find(context) != null })
            assertTrue("no mount event", waitFor(5_000) { events.contains(false) })
            assertEquals(first.root, CardLocator.find(context)!!.root)
        } finally {
            instrumentation.runOnMainSync { watcher.stop() }
            shell("sm mount $volume")
        }
    }
}
