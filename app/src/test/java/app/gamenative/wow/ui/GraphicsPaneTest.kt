package app.gamenative.wow.ui

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.gamenative.ui.screen.wow.ADRENO_8XX_DRIVER
import app.gamenative.ui.screen.wow.GamePath
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.FrameGeneration
import app.gamenative.wow.GameGraphicsPresets
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.GraphicsOption
import app.gamenative.wow.GraphicsPreset
import app.gamenative.wow.GraphicsTuning
import app.gamenative.wow.GraphicsWrapper
import app.gamenative.wow.WrapperSettings
import app.gamenative.wow.fakeLibrary
import app.gamenative.wow.product.RenderSize
import app.gamenative.wow.product.RenderSizes
import app.gamenative.wow.product.WowProduct
import app.gamenative.wow.touch.TouchSettings
import app.gamenative.wow.ui.components.LocalTips
import app.gamenative.wow.ui.theme.ForeverGoTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings, Graphics and its two pages, beside the rail, on a wide and a narrow phone. */
@OptIn(ExperimentalTestApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text sizes.
@Config(sdk = [34])
class GraphicsPaneTest(private val size: String) {
    // Before the compose rule opens its activity.
    @get:Rule(order = 0)
    val screen = object : ExternalResource() {
        override fun before() {
            RuntimeEnvironment.setQualifiers("$size-land-xhdpi")
            // In touch mode nothing takes focus, so a controller could not be tested.
            InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        }
    }

    @get:Rule(order = 1)
    val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var focus: FocusManager

    @Before
    fun setUp() {
        NextPlay.pending = false
        RenderSizes.save(context, RenderSize.DEFAULT)
    }

    private fun launcher(): LauncherController {
        installFakeGame(context)
        return LauncherController(context, CoroutineScope(Dispatchers.Unconfined)) {}.apply {
            useGpu(GpuProfile.ADRENO_830)
            put("files", GamePath.status(context, gamePath))
        }
    }

    private fun show(tips: Boolean = false, content: @Composable () -> Unit) = rule.setContent {
        focus = LocalFocusManager.current
        CompositionLocalProvider(LocalTips provides tips, LocalTwoColumns provides (size == "w832dp-h384dp")) {
            ForeverGoTheme { Box(Modifier.padding(start = 21.dp, end = 88.dp).verticalScroll(rememberScrollState())) { content() } }
        }
    }

    private fun click(text: String) = rule.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()

    private fun move(direction: FocusDirection) = rule.runOnIdle { assertTrue("$direction", focus.moveFocus(direction)) }

    /** A ZIP the player added: usable, but never a catalog build. */
    private fun addDriver() = File(GraphicsDrivers.driversDir(context), "MyDriver").apply {
        mkdirs()
        File(this, "meta.json").writeText("""{"schemaVersion":1,"name":"MyDriver","driverVersion":"1","libraryName":"libvulkan_freedreno.so"}""")
        File(this, "libvulkan_freedreno.so").writeBytes(fakeLibrary())
    }

    @Test
    fun retailHidesPresetsAndRenderScale() {
        val launcher = launcher()
        launcher.put("files", launcher.files.copy(product = WowProduct.RETAIL))
        show { GraphicsPane(launcher, {}) }
        listOf("Fast", "Balanced", "Detailed", "Render scale").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
        rule.onNodeWithText("Resolution").assertExists()
    }

    @Test
    fun theRecommendedCardSaysSo() {
        show { GraphicsPane(launcher(), {}) }
        rule.onNodeWithText("Best for you").assert(hasText("Balanced")).assertIsNotSelected().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
    }

    @Test
    fun thePresetsAreEquallyHighAndKeepTheirLine() {
        show(tips = true) { GraphicsPane(launcher(), {}) }
        val cards = mapOf("Fast" to "Smoothest", "Balanced" to "Best for you", "Detailed" to "Farther view").map { (name, line) -> rule.onNodeWithText(name).assert(hasText(line)).getUnclippedBoundsInRoot() }
        cards.forEach { assertEquals(60f, (it.bottom - it.top).value, 1f) }
    }

    @Test
    fun aPresetAppliesAtOnceAndBringsItsRenderScale() {
        val launcher = launcher()
        show { GraphicsPane(launcher, {}) }
        click("Fast")
        rule.waitUntil(5_000) { NextPlay.pending }
        assertEquals(GraphicsPreset.MINIMUM, GameGraphicsPresets.lastApplied(context))
        rule.onNodeWithText("Fast").assertIsSelected()
        rule.waitUntil(5_000) { rule.onNodeWithText("75%").fetchSemanticsNode().config[SemanticsProperties.Selected] }

        NextPlay.pending = false
        click("85%")
        rule.waitUntil(5_000) { NextPlay.pending }
        val root = File(launcher.gamePath)
        assertEquals(0.85f, GameGraphicsPresets.renderScale(context, root, launcher.files.product!!), 0f)

        NextPlay.pending = false
        click("Fast")
        rule.waitUntil(5_000) { NextPlay.pending }
        assertEquals("the picked preset puts back what was changed", 0.75f, GameGraphicsPresets.renderScale(context, root, launcher.files.product!!), 0f)

        NextPlay.pending = false
        click("Fast")
        Thread.sleep(300)
        rule.waitForIdle()
        assertFalse("and does nothing while it still fits", NextPlay.pending)
    }

    @Test
    fun aRenderScaleOfTheGameItselfHasASegmentWhileItIsTheValue() {
        val launcher = launcher()
        val config = File(launcher.gamePath, "_forever_/WTF/Config.wtf").apply { parentFile!!.mkdirs() }
        val text = "SET RenderScale \"0.8\"\nSET locale \"enUS\"\n"
        config.writeText(text)
        show { GraphicsPane(launcher, {}) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("80%")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("80%").assertIsSelected()
        val lefts = listOf("75%", "80%", "85%", "100%").map { rule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.left }
        assertEquals(lefts.sorted(), lefts)

        click("80%")
        Thread.sleep(300)
        rule.waitForIdle()
        assertFalse(NextPlay.pending)
        assertEquals("showing it or tapping it writes nothing", text, config.readText())

        click("85%")
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("80%")).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("85%").assertIsSelected()
        assertTrue("SET RenderScale \"0.85\"" in config.readText())
    }

    @Test
    fun onlySavedChoicesAskForTheNextPlay() {
        show { GraphicsPane(launcher(), {}) }
        click("Cool down when hot")
        click("Save when idle")
        assertTrue(TouchSettings.thermalProtection(context))
        assertFalse(TouchSettings.batterySaver(context))
        rule.onNodeWithText("Idle after").assertDoesNotExist()
        assertFalse(NextPlay.pending)

        click("900")
        assertEquals(RenderSize.P900, RenderSizes.selected)
        assertTrue(NextPlay.pending)
    }

    @Test
    fun frameGenerationHasAPageAndASwitch() {
        FrameGeneration.setEngine(context, FrameGenEngine.ZEROFG)
        var opened: SettingsPage? = null
        show { GraphicsPane(launcher(), { opened = it }) }
        val row = rule.onNode(hasText("Frame gen") and hasClickAction()).performScrollTo()
        val switch = rule.onNodeWithContentDescription("Frame generation")
        row.requestFocus().assertIsFocused()
        move(FocusDirection.Right)
        switch.assertIsFocused().assertIsOff().performClick().assertIsOn()
        assertTrue(FrameGeneration.isEnabled(context))
        assertTrue(NextPlay.pending)
        assertNull(opened)

        row.performClick()
        assertEquals(SettingsPage.FRAME_GEN, opened)
        click("Driver")
        assertEquals(SettingsPage.DRIVER, opened)
    }

    @Test
    fun lsfgWithoutItsFileSaysWhatItNeeds() {
        FrameGeneration.setEngine(context, FrameGenEngine.LSFG)
        show { GraphicsPane(launcher(), {}) }
        rule.onNodeWithText("Needs your own Lossless.dll").assertDoesNotExist()
        rule.onNodeWithContentDescription("Frame generation").performScrollTo().performClick()
        rule.onNodeWithText("Needs your own Lossless.dll").assertExists()
    }

    @Test
    fun theFrameGenerationPageAsksForTheFileOnlyForLsfg() {
        FrameGeneration.setEngine(context, FrameGenEngine.ZEROFG)
        show { FrameGenerationPage(launcher(), {}) }
        rule.onNodeWithText("Choose Lossless.dll").assertDoesNotExist()
        click("LSFG")
        assertEquals(FrameGenEngine.LSFG, FrameGeneration.engine(context))
        assertTrue(NextPlay.pending)
        rule.onNodeWithText("Choose Lossless.dll").assertExists()
    }

    @Test
    fun resetAllAsksFirst() {
        WrapperSettings.chooseDriver(context, GpuProfile.ADRENO_830, GraphicsDrivers.SYSTEM)
        WrapperSettings.choose(context, GraphicsWrapper.GAMENATIVE)
        GraphicsTuning.choose(context, GraphicsOption.MEMORY, "3072")
        fun saved() = Triple(GraphicsDrivers.chosen(context), WrapperSettings.chosen(context), GraphicsTuning.load(context).size)
        show { DriverPage(launcher(), {}) }
        val before = saved()
        rule.onNodeWithText("1 changed", useUnmergedTree = true).assertExists()

        click("Reset all")
        assertEquals(before, saved())
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(before, saved())
        assertFalse(NextPlay.pending)

        click("Reset all")
        rule.onNode(hasText("Reset all") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        rule.waitForIdle()
        assertEquals(Triple(null, GraphicsWrapper.AUTO, 0), saved())
        assertTrue(NextPlay.pending)
    }

    @Test
    fun anAddedDriverIsChosenOnlyAfterItsWarning() {
        addDriver()
        show { DriverPage(launcher(), {}) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("MyDriver")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("MyDriver").assert(hasText("Added by you"))
        click("MyDriver")
        assertNull(GraphicsDrivers.chosen(context))
        rule.onNodeWithText("Cancel").performClick()
        assertNull(GraphicsDrivers.chosen(context))
        assertFalse(NextPlay.pending)

        click("MyDriver")
        rule.onNodeWithText("Enable driver").performClick()
        rule.waitForIdle()
        assertEquals("MyDriver", GraphicsDrivers.chosen(context))
        rule.onNode(hasText("MyDriver") and hasText("Added by you")).assertIsSelected()
        assertTrue(NextPlay.pending)
    }

    @Test
    fun aControllerReachesRemove() {
        val driver = addDriver()
        show { DriverPage(launcher(), {}) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("MyDriver")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("MyDriver").performScrollTo().requestFocus().assertIsFocused()
        move(FocusDirection.Right)
        val remove = rule.onNode(hasContentDescription("Remove, MyDriver")).assertIsFocused()
        remove.performClick()
        assertTrue(driver.exists())
        rule.onNodeWithText("Remove this driver?").assertExists()
    }

    @Test
    fun aDownloadShowsItsSourceAndAsksFirst() {
        show { DriverPage(launcher(), {}) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Turnip V38")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Turnip V41").assert(hasText("Newest"))
        click("Turnip V41")
        rule.onNodeWithText("Released", substring = true).assertExists()
        rule.onNodeWithText("from StevenMXZ on GitHub? This adds third-party graphics code", substring = true).assertExists()
    }

    @Test
    fun nextLaunchShowsOnlyWhenItDiffers() {
        show { DriverPage(launcher(), {}) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Turnip V41")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("NEXT LAUNCH").assertDoesNotExist()
        click("Phone's own driver")
        assertEquals(GraphicsDrivers.SYSTEM, GraphicsDrivers.chosen(context))
        rule.onNodeWithText("NEXT LAUNCH").assertExists()
        rule.onNode(hasText("Tuned for WoW", substring = true)).performClick()
        assertEquals(ADRENO_8XX_DRIVER, GraphicsDrivers.chosen(context))
        rule.onNodeWithText("NEXT LAUNCH").assertDoesNotExist()
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun sizes() = listOf("w832dp-h384dp", "w640dp-h360dp")
    }
}
