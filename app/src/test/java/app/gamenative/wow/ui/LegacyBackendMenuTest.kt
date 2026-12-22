package app.gamenative.wow.ui

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.gamenative.PluviaApp
import app.gamenative.PrefManager
import app.gamenative.ui.component.LsfgQuickMenuState
import app.gamenative.ui.component.QuickMenu
import app.gamenative.ui.theme.PluviaTheme
import app.gamenative.utils.LsfgVkManager
import app.gamenative.wow.FrameGeneration
import com.winlator.container.Container
import com.winlator.core.envvars.EnvVars
import io.mockk.mockk
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** LSFG's Native and Legacy in the Quick Menu, with and without the layer in the running game. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xhdpi")
class LegacyBackendMenuTest {
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val legacy get() = rule.onNodeWithText("Legacy (layer)")
    private val native get() = rule.onNodeWithText("Native (renderer)")
    private val nextStart get() = rule.onNodeWithText("Applies the next time you start the game.")
    private val performance get() = rule.onNodeWithText("Performance mode")
    private lateinit var container: Container

    @Before
    fun setUp() {
        PrefManager.init(context)
        PluviaApp.xEnvironment = mockk(relaxed = true)
        val root = tmp.newFolder("container")
        File(root, ".local/share/lsfg-vk").mkdirs()
        File(root, ".local/share/lsfg-vk/Lossless.dll").writeText("dll")
        container = Container("c1").apply {
            rootDir = root
            containerVariant = Container.BIONIC
            putExtra(LsfgVkManager.EXTRA_ARMED, "true")
        }
    }

    @After
    fun tearDown() {
        PluviaApp.xEnvironment = null
    }

    private fun play(otherGpu: Boolean, backend: String) {
        container.putExtra(LsfgVkManager.EXTRA_OTHER_GPU, otherGpu.toString())
        container.putExtra(LsfgVkManager.EXTRA_BACKEND, backend)
        FrameGeneration.setBackend(context, backend)
        assertTrue(LsfgVkManager.writeConfig(container))
        LsfgVkManager.applyLaunchEnv(container, EnvVars())
        val lsfg = LsfgQuickMenuState(isAvailable = true, multiplier = 2)
        rule.setContent { PluviaTheme { QuickMenu(isVisible = true, onDismiss = {}, onItemSelected = { false }, container = container, lsfg = lsfg) } }
        rule.onNodeWithContentDescription("Tune frame generation").performClick()
        rule.onNodeWithText("Advanced").performScrollTo().performClick()
    }

    @Test
    fun offAdrenoLegacyIsOfferedAndWaitsForTheNextStart() {
        play(otherGpu = true, backend = "native")
        native.performScrollTo()
        performance.assertDoesNotExist()
        nextStart.assertDoesNotExist()

        legacy.performScrollTo().performClick()
        nextStart.assertExists()
        performance.assertDoesNotExist()
        assertEquals("legacy", FrameGeneration.backend(context))
        assertTrue(LsfgVkManager.isNativeBackend(container))

        native.performScrollTo().performClick()
        nextStart.assertDoesNotExist()
        assertEquals("native", FrameGeneration.backend(context))
    }

    @Test
    fun offAdrenoTheLayersOwnOptionsShowWhileItRuns() {
        play(otherGpu = true, backend = "legacy")
        performance.assertExists()
        nextStart.assertDoesNotExist()
        native.performScrollTo().performClick()
        performance.assertDoesNotExist()
        nextStart.assertDoesNotExist()
    }

    @Test
    fun onAdrenoBothRunAtOnceAndTheLayersOptionsStay() {
        play(otherGpu = false, backend = "native")
        performance.assertExists()
        legacy.performScrollTo().performClick()
        nextStart.assertDoesNotExist()
        performance.assertExists()
        assertTrue(LsfgVkManager.runsLegacy(container))
    }
}
