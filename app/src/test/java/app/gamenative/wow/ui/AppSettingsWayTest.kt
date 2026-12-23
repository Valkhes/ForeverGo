package app.gamenative.wow.ui

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import app.gamenative.ui.screen.wow.GamePath
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What leads to the app's own update or version opens Settings on App, everything else on Graphics. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xhdpi", shadows = [AllFilesAccess::class])
class AppSettingsWayTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = TouchTourState.setDone(context, true)

    private fun show() = rule.setContent { ForeverGoApp(onPreparation = { _, _ -> }, onLaunch = {}) }

    private fun assertOn(tab: String) = rule.onNode(hasText(tab) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).assertIsSelected()

    private fun rail(name: String) = rule.onNode((hasText(name) or hasContentDescription(name)) and hasClickAction()).performClick()

    @Test
    fun homesAppShortcutOpensTheAppTabAndTheRailGraphics() {
        installFakeGame(context)
        show()
        rule.onNode(hasText("App") and hasClickAction()).performClick()
        assertOn("App")
        rail("Home")
        rail("Settings")
        assertOn("Graphics")
    }

    @Test
    fun theSetupsLinkForAnotherVersionOpensTheAppTab() {
        GamePath.save(context, File(context.filesDir, "none").path)
        show()
        rule.onNodeWithText("Playing another version of WoW?").performClick()
        assertOn("App")
    }
}
