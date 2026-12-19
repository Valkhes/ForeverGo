package app.gamenative.wow.ui.addons

import android.app.Application
import app.gamenative.R
import app.gamenative.wow.addons.provider.CurseForgeProvider
import app.gamenative.wow.addons.provider.Fixtures
import app.gamenative.wow.addons.provider.Fixtures.base
import app.gamenative.wow.product.GameVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What an empty Browse list says: refused, offline and really empty are three different things. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class BrowseErrorTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val context = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val server = MockWebServer()
    private var answer = MockResponse(code = 403, body = "Forbidden: API Key missing or invalid")
    private lateinit var controller: AddonsController

    @Before
    fun setUp() {
        server.dispatcher = Fixtures.dispatcher { answer }
        server.start()
        val provider = CurseForgeProvider("", OkHttpClient(), apiBase = server.base(), proxy = true)
        controller = AddonsController(temp.newFolder("AddOns"), GameVersion.FOREVER, scope, context, listOf(provider))
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
    }

    private fun browse(query: String = "") {
        if (controller.mode == AddonsController.Mode.BROWSE) controller.search(query) else controller.switchMode(AddonsController.Mode.BROWSE)
        val end = System.nanoTime() + 10_000_000_000L
        do {
            assertTrue("timed out", System.nanoTime() < end)
            Thread.sleep(10)
        } while (controller.loading)
    }

    private val results get() = Fixtures.json(Fixtures.load("cf-search.schema.json", server.base()))

    @Test
    fun aRefusalSaysCurseForgeIsUnavailableAndIsNotCached() {
        listOf(401, 403, 404, 429, 500, 503).forEach { code ->
            answer = MockResponse(code = code)
            controller.switchMode(AddonsController.Mode.INSTALLED)
            browse()
            assertEquals("$code", context.getString(R.string.fw_addon_curseforge_unavailable), controller.browseError)
            assertTrue(controller.listings.isEmpty())
        }
        answer = results
        controller.switchMode(AddonsController.Mode.INSTALLED)
        browse()
        assertNull(controller.browseError)
        assertTrue(controller.listings.isNotEmpty())
    }

    @Test
    fun withoutAConnectionItSaysToCheckIt() {
        server.close()
        browse()
        assertEquals(context.getString(R.string.fw_addon_sites_unreachable), controller.browseError)
    }

    @Test
    fun onlyASearchThatWorkedFindsNothing() {
        answer = Fixtures.json("""{"data":[]}""")
        browse()
        assertNull(controller.browseError)
        assertTrue(controller.listings.isEmpty())
    }

    @Test
    fun earlierResultsDoNotStayUnderAnError() {
        answer = results
        browse()
        assertTrue(controller.listings.isNotEmpty())

        answer = MockResponse(code = 403)
        controller.search("something else")
        val end = System.nanoTime() + 10_000_000_000L
        while (controller.browseError == null && System.nanoTime() < end) Thread.sleep(10)
        assertEquals(context.getString(R.string.fw_addon_curseforge_unavailable), controller.browseError)
        assertTrue(controller.listings.isEmpty())
        assertNull(controller.selected)
    }
}
