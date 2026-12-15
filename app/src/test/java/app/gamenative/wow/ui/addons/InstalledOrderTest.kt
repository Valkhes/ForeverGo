package app.gamenative.wow.ui.addons

import android.app.Application
import app.gamenative.wow.addons.AddonFlavor
import app.gamenative.wow.addons.AddonListing
import app.gamenative.wow.addons.provider.RemoteAddon
import app.gamenative.wow.product.GameVersion
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class InstalledOrderTest {
    // Cancelled, so switching to Browse starts no search.
    private val scope = CoroutineScope(Dispatchers.Unconfined).apply { cancel() }
    private val controller = AddonsController(File("/nowhere/AddOns"), GameVersion.FOREVER, scope, RuntimeEnvironment.getApplication())
    private val items = listOf(listing("a"), listing("b", update = true), listing("c"), listing("d", update = true))

    @Test fun installedAddonsWithAnUpdateComeFirstAndKeepTheirOrder() {
        controller.show(items)
        assertEquals(listOf("b", "d", "a", "c"), controller.listings.map { it.remote.name })
    }

    @Test fun browseKeepsTheSitesOrder() {
        controller.switchMode(AddonsController.Mode.BROWSE)
        controller.show(items)
        assertEquals(listOf("a", "b", "c", "d"), controller.listings.map { it.remote.name })
    }
}

private fun listing(name: String, update: Boolean = false) = AddonListing(
    remote = RemoteAddon("test", name, name, "", "", null, 0, emptyMap(), null),
    bestFlavor = AddonFlavor.MAIN,
    installed = null,
    updateAvailable = update,
    sources = emptyList(),
)
