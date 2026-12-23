package app.gamenative.wow.ui

import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.gamenative.PrefManager
import app.gamenative.ui.component.QuickMenu
import app.gamenative.ui.screen.wow.GamePath
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.ui.screen.wow.WoWLauncherState
import app.gamenative.ui.screen.wow.WowClientDownloader.VersionCheckResult
import app.gamenative.ui.theme.PluviaTheme
import app.gamenative.wow.ui.theme.ForeverGoTheme
import java.io.File
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Auto-start checkbox next to Play and its switch in the Quick Menu. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xhdpi")
class AutoStartCheckboxTest {
    @get:Rule
    val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val home get() = rule.onNodeWithText("Auto-start")
    private val menu get() = rule.onNodeWithText("Start WoW with ForeverGo")
    private val play get() = rule.onNodeWithText("Play")
    private val gear get() = rule.onNodeWithContentDescription("Game options")

    @Before
    fun setUp() {
        // In touch mode buttons don't take focus, so a controller could not be tested.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        TouchTourState.setDone(context, true)
        WoWLauncherState.setStartsOnOpen(context, false)
    }

    private fun showHome(launcher: LauncherController) = rule.setContent { ForeverGoTheme { HomeScreen(launcher, 0, 0, {}, {}, {}, {}) } }

    private fun launcherWithGame(): LauncherController {
        installFakeGame(context)
        return LauncherController(context, TestScope()) {}
    }

    @Test
    fun savesTheChoiceAndNeverStartsTheGame() {
        val launcher = launcherWithGame()
        showHome(launcher)
        home.assertIsOff().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
        home.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)

        home.performClick().assertIsOn()
        assertTrue(WoWLauncherState.startsOnOpen(context))
        assertFalse(launcher.isLaunching)

        home.performClick().assertIsOff()
        assertFalse(WoWLauncherState.startsOnOpen(context))
    }

    @Test
    fun followsTheOptionsForAControllerAndDoesNotTrapIt() {
        val launcher = launcherWithGame()
        lateinit var focus: FocusManager
        rule.setContent {
            focus = LocalFocusManager.current
            ForeverGoTheme { HomeScreen(launcher, 0, 0, {}, {}, {}, {}) }
        }
        play.assertIsFocused()
        rule.runOnIdle { focus.moveFocus(FocusDirection.Right) }
        gear.assertIsFocused()
        rule.runOnIdle { focus.moveFocus(FocusDirection.Right) }
        home.assertIsFocused()
        home.performKeyInput { pressKey(Key.DirectionCenter) }
        home.assertIsOn()
        rule.runOnIdle { focus.moveFocus(FocusDirection.Left) }
        gear.assertIsFocused()

        home.requestFocus()
        rule.runOnIdle { assertTrue(focus.moveFocus(FocusDirection.Up)) }
        home.assertIsNotFocused()
    }

    @Test
    @Config(qualifiers = "ru-w504dp-h320dp-land-xhdpi")
    fun leavesPlayAndTheOptionsTheirSizeOnTheNarrowestScreen() {
        val launcher = launcherWithGame()
        launcher.put("versionStatus", VersionCheckResult("1.60.1.1", "1.60.1.2", isOutdated = true))
        showHome(launcher)
        val update = rule.onNode(hasText("Обновить") and hasClickAction()).getUnclippedBoundsInRoot()
        val options = rule.onNodeWithContentDescription(context.getString(app.gamenative.R.string.fw_game_options)).getUnclippedBoundsInRoot()
        val box = rule.onNodeWithText("Автозапуск").getUnclippedBoundsInRoot()
        val anyway = rule.onNode(hasText("Всё равно запустить") and hasClickAction()).getUnclippedBoundsInRoot()
        assertTrue(update.width >= 184.dp)
        assertEquals(52f, options.width.value, 0.5f)
        assertTrue(box.left >= options.right && box.right <= 504.dp)
        assertTrue(anyway.bottom <= update.top && anyway.right <= 504.dp)
    }

    private val outdated = VersionCheckResult("1.60.1.1", "1.60.1.2", isOutdated = true)
    private fun button(label: String) = rule.onNode(hasText(label) and hasClickAction())

    @Test
    fun theLoginRowFollowsThePickBeforePlay() {
        showHome(launcherWithGame())
        rule.onNodeWithText("Browser sign-in on Play").assertExists()

        play.performClick()
        rule.onNodeWithText("Game login").performClick()
        rule.onNodeWithText("Browser sign-in on Play").assertDoesNotExist()
        rule.onNodeWithText("No login saved").assertExists()
    }

    /** Every state of the game keeps the button row where it is, and the options with it. */
    @Test
    fun nothingMovesBetweenTheStatesOfTheGame() {
        val launcher = launcherWithGame()
        showHome(launcher)
        val ready = play.getUnclippedBoundsInRoot() to gear.getUnclippedBoundsInRoot()
        fun check(label: String) = assertEquals(label, ready, button(label).getUnclippedBoundsInRoot() to gear.getUnclippedBoundsInRoot())

        launcher.put("versionStatus", outdated)
        check("Update")
        launcher.put("errorMessage", "Update failed: ${"no connection to the server ".repeat(8)}")
        check("Update")
        rule.onNodeWithText("Launch anyway").assertExists()
        launcher.put("updateStatusText", "Updating game files 42%")
        launcher.put("isUpdating", true)
        check("Working…")
        rule.onNodeWithText("Updating game files 42%").assertExists()
        rule.onNodeWithText("Launch anyway").assertDoesNotExist()
    }

    @Test
    fun aControllerReachesLaunchAnywayAboveUpdate() {
        val launcher = launcherWithGame()
        launcher.put("versionStatus", outdated)
        lateinit var focus: FocusManager
        rule.setContent {
            focus = LocalFocusManager.current
            ForeverGoTheme { HomeScreen(launcher, 0, 0, {}, {}, {}, {}) }
        }
        val anyway = button("Launch anyway").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        button("Update").assertIsFocused()
        rule.runOnIdle { focus.moveFocus(FocusDirection.Up) }
        anyway.assertIsFocused()
        rule.runOnIdle { focus.moveFocus(FocusDirection.Down) }
        button("Update").assertIsFocused()
    }

    @Test
    fun isHiddenWithoutAGame() {
        GamePath.save(context, File(context.filesDir, "none").path)
        showHome(LauncherController(context, TestScope()) {})
        home.assertDoesNotExist()
    }

    @Test
    fun quickMenuShowsAndSavesTheSameChoice() {
        WoWLauncherState.setStartsOnOpen(context, true)
        PrefManager.init(context)
        var open by mutableStateOf(true)
        var dismissed = 0
        rule.setContent { PluviaTheme { QuickMenu(isVisible = open, onDismiss = { dismissed++ }, onItemSelected = { false }) } }
        rule.onNodeWithText("More").performClick()
        menu.performScrollTo().assertIsOn().assertHeightIsAtLeast(48.dp)
        menu.performClick().assertIsOff()
        assertFalse(WoWLauncherState.startsOnOpen(context))
        assertEquals("the menu stays open", 0, dismissed)

        menu.requestFocus()
        menu.performKeyInput { pressKey(Key.DirectionCenter) }
        menu.assertIsOn()

        open = false
        rule.waitForIdle()
        WoWLauncherState.setStartsOnOpen(context, false)
        open = true
        rule.onNodeWithText("More").performClick()
        menu.assertIsOff()
    }
}

/** A game folder the launcher takes as installed. */
internal fun installFakeGame(context: Context) {
    val root = File(context.filesDir, "WoW Forever")
    File(root, "Data/data").mkdirs()
    File(root, "_forever_").mkdirs()
    File(root, "_forever_/Wow-arm64.exe").createNewFile()
    File(root, ".build.info").writeText("Branch!STRING:0|Active!DEC:1|Version!STRING:0|Product!STRING:0\nus|1|1.60.1.1|wowf\n")
    GamePath.save(context, root.path)
}

/** The test device has no known GPU. */
internal fun LauncherController.useGpu(gpu: GpuProfile) {
    LauncherController::class.java.getDeclaredField("gpu\$delegate").apply { isAccessible = true }.set(this, lazyOf(gpu))
}

/** Puts the launcher in a state that otherwise needs the network. */
@Suppress("UNCHECKED_CAST")
internal fun LauncherController.put(name: String, value: Any?) {
    val field = LauncherController::class.java.getDeclaredField("$name\$delegate").apply { isAccessible = true }
    (field.get(this) as MutableState<Any?>).value = value
}
