package app.gamenative.wow.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import app.gamenative.wow.ui.components.returnsFocus
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isHeading
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import android.content.Context
import android.os.Environment
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.Density
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.gamenative.PrefManager
import app.gamenative.wow.GraphicsTuning
import app.gamenative.wow.GraphicsWrapper
import app.gamenative.wow.WrapperSettings
import app.gamenative.wow.product.GameLanguage
import app.gamenative.wow.product.GameRegion
import app.gamenative.wow.product.GameRegions
import app.gamenative.wow.touch.TouchOption
import app.gamenative.wow.touch.TouchSettings
import app.gamenative.wow.ui.theme.ForeverGoTheme
import kotlinx.coroutines.test.TestScope
import java.text.SimpleDateFormat
import java.time.Duration
import java.util.Date
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowEnvironment
import org.robolectric.shadows.ShadowSystemClock

/** Robolectric has no storage volumes, which this one looks for. */
@Implements(Environment::class)
class AllFilesAccess : ShadowEnvironment() {
    companion object {
        @JvmStatic
        @Implementation
        fun isExternalStorageManager() = true
    }
}

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text heights.
@Config(sdk = [34], qualifiers = "w832dp-h384dp-land-xhdpi", shadows = [AllFilesAccess::class])
open class SettingsScreenTest {
    /** In touch mode buttons don't take focus, and a window reads the mode when it opens. */
    @get:Rule(order = 0)
    val controllerMode = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var font by mutableFloatStateOf(1f)
    private var left = 0
    private var rootBack by mutableStateOf(false)
    private val pill get() = rule.onNodeWithText("Saved for next Play")

    @Before
    fun setUp() {
        PrefManager.init(context)
        ShadowEnvironment.setExternalStorageState(context.getExternalFilesDir(null), Environment.MEDIA_MOUNTED)
        installFakeGame(context)
        NextPlay.pending = false
        GameRegions.chosen = null
        show()
    }

    @After
    fun tearDown() {
        NextPlay.pending = false
        GameRegions.chosen = null
    }

    private lateinit var launcher: LauncherController

    private fun show() {
        launcher = LauncherController(context, TestScope()) {}
        val rail = FocusRequester()
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
                // The room of the rail beside it.
                ForeverGoTheme {
                    Box {
                        Box(Modifier.padding(end = 67.dp)) { SettingsScreen(launcher, onBack = { left++ }, rootBack = rootBack) }
                        Box(Modifier.align(Alignment.CenterEnd).width(53.dp).fillMaxHeight().returnsFocus(Key.DirectionLeft).focusProperties { enter = { rail } }.focusGroup()) {
                            // As in the shell, the focus enters at one entry.
                            Box(Modifier.fillMaxSize().testTag("rail").focusRequester(rail).focusable())
                        }
                    }
                }
            }
        }
    }

    private fun category(name: String) = rule.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performScrollTo()

    private fun category(name: String, shown: Boolean) = rule.onAllNodes(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).assertCountEquals(if (shown) 1 else 0)

    private fun open(name: String) = category(name).performClick()

    private fun row(name: String) = rule.onNode(hasText(name) and hasClickAction() and !SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    private fun SemanticsNodeInteraction.press() {
        requestFocus()
        assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    private fun systemBack() = rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun opensOnGraphicsAndEveryCategoryShowsItsRows() {
        category("Graphics").assertIsSelected()
        val rows = mapOf(
            "Controls" to listOf("Auto", "Touch", "Desktop", "Touch controls", "Gestures", "Keyboard", "Voice chat", "Vibration"),
            "Game" to listOf("Americas", "Europe", "Korea", "Taiwan", "Game language", "Start WoW when ForeverGo opens", "Layout backups"),
            "Storage" to listOf("Copy the game", "Other copies"),
            "Fix a problem" to listOf("Test controller", "Restore layout", "Reset graphics", "Record a problem", "Share the report", "Device report"),
            "App" to listOf("Check for updates", "App language", "Show the touch tour", "Made by HouseLegend", "Credits and licenses"),
        )
        rows.forEach { (name, titles) ->
            open(name).assertIsSelected()
            titles.forEach { row(it).performScrollTo().assertExists() }
        }
    }

    @Test
    fun backLeavesThePageThenSettings() {
        val pages = listOf(
            Triple("Controls", "Touch controls", "Movement stick"),
            Triple("Controls", "Gestures", "Auto-run"),
            Triple("Controls", "Controller", "Left paddle"),
            Triple("Controls", "Keyboard", "Type through the Android keyboard app"),
            Triple("Game", "Game language", "Deutsch"),
            Triple("Game", "Layout backups", "Before every launch, ForeverGo saves your Edit Mode layouts and keybinds when they changed. The last 10 are kept."),
            Triple("Storage", "Other copies", null),
            Triple("Storage", "Copy the game", "Delete the old copy when done"),
            Triple("Fix a problem", "Restore layout", "Before every launch, ForeverGo saves your Edit Mode layouts and keybinds when they changed. The last 10 are kept."),
            Triple("Fix a problem", "Device report", "Copy diagnostics"),
            Triple("App", "App language", "Deutsch"),
            Triple("App", "Credits and licenses", "Winlator"),
        )
        pages.forEach { (category, title, inside) ->
            open(category)
            // The Controller card of "Play with" has the same name.
            val opener = if (title == "Controller") row("Not connected") else row(title)
            opener.performScrollTo().performClick()
            inside?.let { rule.onNodeWithText(it).performScrollTo().assertExists() }
            systemBack()
            inside?.let { rule.onNodeWithText(it).assertDoesNotExist() }
            category(category).assertIsSelected()
            assertEquals(title, 0, left)
        }
        rule.onNodeWithContentDescription("Back").assertDoesNotExist()
        rootBack = true
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, left)
    }

    @Test
    fun aPageTakesTheControllersFocusAndGivesItBack() {
        listOf(
            Triple("Controls", "Touch controls", "Touch-friendly game windows and HUD"),
            Triple("Controls", "Gestures", "Turn and scroll"),
            Triple("Controls", "Not connected", "Test controller"),
            Triple("Controls", "Keyboard", "Type through the Android keyboard app"),
            Triple("Game", "Game language", GameLanguage.entries.first().label),
            Triple("App", "App language", "System default"),
            Triple("App", "Credits and licenses", "GitHub"),
        ).forEach { (category, title, first) ->
            category(category).press()
            row(title).performScrollTo().press()
            row(first).assertIsFocused()
            systemBack()
            row(title).assertIsFocused()
        }
    }

    @Test
    fun upToDateIsOnlySaidAfterACheck() {
        open("App")
        rule.onNodeWithText("Up to date", substring = true).assertDoesNotExist()
        rule.runOnIdle { launcher.appUpdateChecked = true }
        rule.onNodeWithText("Up to date", substring = true).assertExists()
    }

    @Test
    fun thePagesArrowGoesBackToo() {
        row("Driver").performScrollTo().performClick()
        rule.onNode(hasText("Driver") and isHeading()).assertExists()
        category("Graphics", shown = false)
        rule.onNodeWithContentDescription("Back").performClick()
        category("Graphics").assertIsSelected()
        assertEquals(0, left)
    }

    @Test
    fun theRailGivesTheFocusBackToTheRowItCameFrom() {
        fun move(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }
        // The last one is in a strip with a scroll of its own. In one column the switch of the next card is to its right.
        val strip = "100%".takeIf { rule.activity.resources.configuration.screenWidthDp >= 720 }
        listOfNotNull("Save when idle", "Detailed", strip).forEach {
            row(it).performScrollTo().requestFocus()
            move(Key.DirectionRight)
            assertTrue("$it to the rail, not ${rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { at -> at.config.getOrNull(SemanticsProperties.Text) }}", rule.onAllNodes(hasTestTag("rail") and isFocused()).fetchSemanticsNodes().size == 1)
            move(Key.DirectionLeft)
            row(it).assertIsFocused()
        }
    }

    @Test
    fun theRailGivesTheFocusBackOnAPageToo() {
        fun move(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }
        open("Controls")
        listOf("Touch controls" to "Voice button", "Not connected" to "Right paddle").forEach { (page, control) ->
            row(page).performScrollTo().press()
            row(control).performScrollTo().requestFocus()
            move(Key.DirectionRight)
            rule.onNodeWithTag("rail").assertIsFocused()
            move(Key.DirectionLeft)
            row(control).assertIsFocused()
            systemBack()
            row(page).assertIsFocused()
        }
    }

    @Test
    fun tipsMoveNoRow() {
        val rows = mapOf(
            "Controls" to listOf("Touch controls", "Gestures", "Voice chat", "Vibration"),
            "Game" to listOf("Americas", "Game language", "Start WoW when ForeverGo opens", "Layout backups"),
            "Storage" to listOf("Copy the game", "Other copies"),
            "Fix a problem" to listOf("Test controller", "Device report"),
            "App" to listOf("App language", "Credits and licenses"),
        )
        val tips = rule.onNodeWithContentDescription("Show tips")
        listOf(1f, 1.5f).forEach { scale ->
            font = scale
            rows.forEach { (name, titles) ->
                open(name)
                if (name == "Storage") rule.waitUntil(5_000) { rule.onAllNodesWithText("Kept if you uninstall").fetchSemanticsNodes().isNotEmpty() && rule.onAllNodesWithText("Counting the size…").fetchSemanticsNodes().isEmpty() }
                fun bounds() = titles.map { row(it).getUnclippedBoundsInRoot() }
                tips.assertIsOff()
                val before = bounds()
                tips.performClick().assertIsOn()
                assertEquals("$name at $scale", before, bounds())
                tips.performClick()
            }
        }
    }

    @Test
    fun onlyWhatTheGameReadsAtStartShowsThePill() {
        open("Controls")
        row("Vibration").performScrollTo().performClick().assertIsOff()
        assertFalse(TouchSettings.bool(context, TouchOption.HAPTICS))
        pill.assertDoesNotExist()

        open("Game")
        row("Korea").performClick().assertIsSelected()
        assertEquals(GameRegion.KR, GameRegions.chosen)
        pill.assertExists()
    }

    @Test
    fun theOpenMicrophoneIsToldWithoutTips() {
        open("Controls")
        rule.onNodeWithContentDescription("Show tips").assertIsOff()
        rule.onNodeWithText("Mic is open while you play").assertExists()
        fun height(name: String) = row(name).getUnclippedBoundsInRoot().run { bottom - top }
        listOf(1f, 1.15f).forEach {
            font = it
            if (rule.activity.resources.configuration.screenWidthDp >= 720) assertEquals(height("Voice chat"), height("Vibration"))
        }
    }

    @Test
    fun aBackupIsShownByDay() {
        // Robolectric's clock starts in 1970.
        ShadowSystemClock.advanceBy(Duration.ofMillis(System.currentTimeMillis()))
        val now = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        assertTrue(backupDay(context, "$now-142000").startsWith("Today, 2:20"))
        assertTrue(backupDay(context, "20240310-142000").contains("2024"))
        assertEquals("unreadable", backupDay(context, "unreadable"))
    }

    @Test
    fun theFirstPickSavesTheRegionAlreadyShown() {
        open("Game")
        row("Americas").performClick()
        assertEquals(GameRegion.US, GameRegions.chosen)
    }

    @Test
    fun touchControlsHasNoAddonList() {
        open("Controls")
        row("Touch controls").performScrollTo().performClick()
        rule.onNodeWithText("Addon settings").assertDoesNotExist()
        rule.onNodeWithText("Movement stick").assertExists()
    }

    @Test
    fun resetGraphicsAsksFirst() {
        WrapperSettings.choose(context, GraphicsWrapper.GAMENATIVE)
        open("Fix a problem")
        row("Reset graphics").performScrollTo().performClick()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(GraphicsWrapper.GAMENATIVE, WrapperSettings.chosen(context))
        pill.assertDoesNotExist()

        row("Reset graphics").performClick()
        rule.onNodeWithText("Reset").performClick()
        assertEquals(GraphicsWrapper.AUTO, WrapperSettings.chosen(context))
        pill.assertExists()
    }
}

@Config(qualifiers = "w640dp-h360dp-land-xhdpi")
class SettingsScreenNarrowTest : SettingsScreenTest()
