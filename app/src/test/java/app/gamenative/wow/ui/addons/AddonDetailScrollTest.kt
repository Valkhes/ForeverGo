package app.gamenative.wow.ui.addons

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.gamenative.wow.addons.AddonFlavor
import app.gamenative.wow.addons.AddonListing
import app.gamenative.wow.product.GameVersion
import app.gamenative.wow.addons.provider.RemoteAddon
import app.gamenative.wow.ui.theme.ForeverGoTheme
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w832dp-h384dp-land-xhdpi")
class AddonDetailScrollTest {
    /** A window reads the mode when it opens. */
    @get:Rule(order = 0)
    val controllerMode = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun aControllerReadsALongDescriptionToItsEnd() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val controller = AddonsController(temp.newFolder("AddOns"), GameVersion.FOREVER, TestScope(), context)
        val summary = List(60) { "Line $it of what this addon does." }.joinToString(" ")
        val remote = RemoteAddon(
            provider = "test", projectId = "q", name = "Questie", summary = summary, author = "", iconUrl = null, downloads = 0,
            latest = emptyMap(), websiteUrl = "https://example.org/questie", categories = emptySet(),
        )
        val listing = AddonListing(remote, AddonFlavor.MAIN, installed = null, updateAvailable = false, sources = emptyList())
        rule.setContent { ForeverGoTheme { DetailPage(controller, listing, onBack = {}) } }

        val text = rule.onNode(hasScrollAction() and hasAnyDescendant(hasText(summary)))
        fun at() = text.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }.let { rule.waitForIdle() }
        assertTrue("the text is longer than its room", at().maxValue() > 0f)

        rule.onNodeWithContentDescription("Back").requestFocus()
        press(Key.DirectionDown)
        assertEquals("first the focus moves to the text", 0f, at().value(), 0f)
        repeat(30) { if (at().value() < at().maxValue()) press(Key.DirectionDown) }
        assertEquals(at().maxValue(), at().value(), 0f)
        press(Key.DirectionUp)
        assertTrue("and back up", at().value() < at().maxValue())
    }
}
