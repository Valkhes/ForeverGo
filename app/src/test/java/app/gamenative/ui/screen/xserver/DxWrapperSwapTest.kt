package app.gamenative.ui.screen.xserver

import com.winlator.container.Container
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DxWrapperSwapTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** The container as the next launch reads it. */
    private fun Container.reloaded() = Container(id).also {
        it.rootDir = rootDir
        it.loadData(JSONObject(configFile.readText()))
    }

    @Test
    fun aFailedSwapIsCopiedAgainEvenWhenSwitchingBack() {
        val installed = Container("c1").apply {
            rootDir = tmp.root
            putExtra("dxwrapper", "dxvk-old-1")
            saveData()
        }
        assertFalse("nothing changed", startDxWrapperSwap(installed, "dxvk-old-1", force = false))
        assertEquals("dxvk-old-1", installed.reloaded().getExtra("dxwrapper"))

        // This one fails: nothing saves the new marker.
        assertTrue(startDxWrapperSwap(installed, "dxvk-new-1", force = false))
        assertTrue("switched back", startDxWrapperSwap(installed.reloaded(), "dxvk-old-1", force = false))
        assertTrue("tried again", startDxWrapperSwap(installed.reloaded(), "dxvk-new-1", force = false))
    }

    @Test
    fun aChangedPrefixCopiesTheSameVersion() {
        val container = Container("c1").apply {
            rootDir = tmp.root
            putExtra("dxwrapper", "dxvk-old-1")
        }
        assertTrue(startDxWrapperSwap(container, "dxvk-old-1", force = true))
        assertEquals("", container.reloaded().getExtra("dxwrapper"))
    }
}
