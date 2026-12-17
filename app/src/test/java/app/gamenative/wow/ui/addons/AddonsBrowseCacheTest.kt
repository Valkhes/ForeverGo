package app.gamenative.wow.ui.addons

import android.app.Application
import app.gamenative.wow.addons.AddonCategory
import app.gamenative.wow.addons.AddonFlavor
import app.gamenative.wow.addons.AddonListing
import app.gamenative.wow.addons.InstalledAddon
import app.gamenative.wow.addons.provider.RemoteAddon
import app.gamenative.wow.product.GameVersion
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class AddonsBrowseCacheTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun cacheRespectsTtlLruEvictionEmptySkipAndInPlacePatch() {
        val cache = AddonsBrowseCache(ttlMs = 1_000L, maxEntries = 2)
        val kAll = BrowseCacheKey(null, "")
        val kQuests = BrowseCacheKey(AddonCategory.QUESTS, "")
        val kMap = BrowseCacheKey(AddonCategory.MAP, "")

        // Empty lists (e.g. offline) are never cached.
        cache.put(kAll, emptyList(), nowMs = 100L)
        assertNull(cache.get(kAll, nowMs = 100L))

        cache.put(kAll, listOf(sampleListing("Questie")), nowMs = 100L)
        cache.put(kQuests, listOf(sampleListing("Masque")), nowMs = 200L)

        // Touch kAll so kQuests becomes least-recently-used.
        assertEquals(listOf("Questie"), cache.get(kAll, nowMs = 300L)?.map { it.remote.name })

        // Inserting a 3rd entry evicts LRU (kQuests), keeping kAll and kMap.
        cache.put(kMap, listOf(sampleListing("TomTom")), nowMs = 400L)
        assertNull(cache.get(kQuests, nowMs = 450L))
        assertNotNull(cache.get(kAll, nowMs = 450L))
        assertNotNull(cache.get(kMap, nowMs = 450L))

        // Patching updates cached listings without throwing ConcurrentModificationException.
        val installed = InstalledAddon(
            id = "test:Questie",
            name = "Questie",
            folders = listOf("Questie"),
            version = "1.0",
            flavor = AddonFlavor.MAIN,
            source = null,
            installedAt = 500L,
        )
        cache.patch { l -> if (l.remote.name == "Questie") l.copy(installed = installed) else l }
        assertEquals(installed, cache.get(kAll, nowMs = 500L)?.single()?.installed)

        // TTL expiry evicts stale entries.
        assertNull(cache.get(kAll, nowMs = 1_101L))
        assertNotNull(cache.get(kMap, nowMs = 1_101L))
    }

    @Test
    fun switchingBackToBrowseServesCachedCategoryImmediatelyWithoutLoading() {
        // Cancelled scope proves no background fetch is needed when the cache hits.
        val scope = CoroutineScope(Dispatchers.Unconfined).apply { cancel() }
        val controller = AddonsController(File("/nowhere/AddOns"), GameVersion.FOREVER, scope, RuntimeEnvironment.getApplication())
        var now = 1_000L
        controller.clockMs = { now }

        val quests = listOf(sampleListing("Questie", AddonCategory.QUESTS))
        val all = listOf(sampleListing("Questie", AddonCategory.QUESTS), sampleListing("Masque"))
        controller.browseCache.put(BrowseCacheKey(null, ""), all, now)
        controller.browseCache.put(BrowseCacheKey(AddonCategory.QUESTS, ""), quests, now)

        controller.switchMode(AddonsController.Mode.BROWSE)
        assertFalse(controller.loading)
        assertEquals(listOf("Questie", "Masque"), controller.listings.map { it.remote.name })

        controller.selectCategory(AddonCategory.QUESTS)
        assertFalse(controller.loading)
        assertEquals(listOf("Questie"), controller.listings.map { it.remote.name })

        // Switching to Installed and back to Browse serves the cached Quests list instantly.
        controller.switchMode(AddonsController.Mode.INSTALLED)
        controller.switchMode(AddonsController.Mode.BROWSE)
        assertFalse(controller.loading)
        assertEquals(listOf("Questie"), controller.listings.map { it.remote.name })
    }

    @Test
    fun cachedPagesFollowInstallsAndRemovals() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = AddonsController(temp.newFolder("AddOns"), GameVersion.FOREVER, scope, RuntimeEnvironment.getApplication())
        val record = InstalledAddon(id = "test:Questie", name = "Questie", folders = listOf("Questie"), version = "1.0", flavor = AddonFlavor.MAIN, source = null, installedAt = 500L)
        val page = BrowseCacheKey(null, "")
        val cached = { controller.browseCache.get(page, controller.clockMs())!!.single().installed }
        try {
            controller.refreshInstalled()
            waitFor { controller.installed != null }

            // As an install leaves it while another one still runs: the installed list is only read again after the last.
            val listing = sampleListing("Questie").copy(installed = record)
            controller.browseCache.put(page, listOf(listing), controller.clockMs())
            controller.switchMode(AddonsController.Mode.BROWSE)
            assertEquals(record, controller.listings.single().installed)

            controller.remove(listing)
            waitFor { cached() == null }
        } finally {
            scope.cancel()
        }
    }

    private fun waitFor(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000L
        while (!condition()) {
            assertTrue("timed out", System.nanoTime() < end)
            Thread.sleep(10)
        }
    }
}

private fun sampleListing(name: String, category: AddonCategory? = null) = AddonListing(
    remote = RemoteAddon(
        provider = "test",
        projectId = name,
        name = name,
        summary = "",
        author = "",
        iconUrl = null,
        downloads = 0,
        latest = emptyMap(),
        websiteUrl = null,
        categories = category?.let(::setOf).orEmpty(),
    ),
    bestFlavor = AddonFlavor.MAIN,
    installed = null,
    updateAvailable = false,
    sources = emptyList(),
)
