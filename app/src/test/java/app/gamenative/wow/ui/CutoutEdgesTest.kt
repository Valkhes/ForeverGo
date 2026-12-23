package app.gamenative.wow.ui

import org.robolectric.shadows.ShadowEnvironment
import android.os.Environment
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import app.gamenative.PrefManager
import app.gamenative.ui.component.QuickMenu
import app.gamenative.ui.theme.PluviaTheme
import app.gamenative.wow.ui.theme.Fw
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val CAMERA = 90
private const val BAR = 40

/** The rail and a side panel reach the screen's edges behind the camera and the bars; nothing in it does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [34], qualifiers = "w838dp-h387dp-land-382dpi")
class CutoutEdgesTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()
    private val decor get() = rule.activity.window.decorView

    @Before
    fun setUp() = PrefManager.init(RuntimeEnvironment.getApplication())

    private fun turn(left: Int, right: Int) {
        rule.runOnUiThread {
            WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false)
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(left, 0, right, 0))
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, BAR, 0, BAR))
                .build()
            ViewCompat.dispatchApplyWindowInsets(decor, insets)
        }
        rule.waitForIdle()
    }

    private fun screen(): Bitmap {
        rule.waitForIdle()
        return rule.runOnUiThread<Bitmap> { Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888).also { decor.draw(Canvas(it)) } }
    }

    private fun assertColour(expected: Int, x: Int, y: Int, at: Bitmap) = assertEquals("$x, $y of ${at.width} x ${at.height}", Integer.toHexString(expected), Integer.toHexString(at.getPixel(x, y)))

    private fun assertControlsClear(left: Int, right: Int) = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { node ->
        val (from, _, to) = node.boundsInWindow
        // Empty when scrolled out of sight.
        if (from < to) assertTrue("${node.config} from $from to $to", from >= left && to <= decor.width - right)
    }

    private fun category(name: String) = rule.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performScrollTo()

    @Test
    fun settingsKeepsItsRailAtTheEdgeAndItsControlsClear() {
        installFakeGame(RuntimeEnvironment.getApplication())
        TouchTourState.setDone(RuntimeEnvironment.getApplication(), true)
        rule.setContent { ForeverGoApp(onPreparation = { _, _ -> }, onLaunch = {}) }
        rule.onAllNodes((hasText("Settings") or hasContentDescription("Settings")) and hasClickAction()).onFirst().performClick()
        fun check(left: Int, right: Int) {
            val at = screen()
            val bottom = at.height - 1
            // The rail is opposite the camera, the other edge is the page's.
            val (rail, page) = if (left > right) at.width - 1 to 0 else 0 to at.width - 1
            listOf(0, bottom / 2, bottom).forEach { assertColour(Fw.Rail.toArgb(), rail, it, at) }
            assertColour(Fw.Ground.toArgb(), page, bottom, at)
            assertControlsClear(left, right)
        }
        listOf(CAMERA to 0, 0 to CAMERA).forEach { (left, right) ->
            turn(left, right)
            category("Graphics").performClick()
            check(left, right)
            rule.onNode(hasText("Driver") and hasClickAction()).performScrollTo().performClick()
            check(left, right)
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            // A page that pads its own content.
            category("Controls").performClick()
            rule.onNode(hasText("Touch controls") and hasClickAction()).performScrollTo().performClick()
            check(left, right)
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        }
    }

    /** Setup's own link to Settings: there is no Home yet for the rail to lead to. */
    @Test
    @Config(shadows = [AllFilesAccess::class])
    fun settingsOpenedFromSetupHasNoRailAndGoesBackToSetup() {
        ShadowEnvironment.setExternalStorageState(rule.activity.getExternalFilesDir(null), Environment.MEDIA_MOUNTED)
        rule.setContent { ForeverGoApp(onPreparation = { _, _ -> }, onLaunch = {}) }
        val link = rule.onNodeWithText("another version", substring = true, ignoreCase = true)
        link.performScrollTo().performClick()
        category("Graphics").assertExists()
        rule.onNodeWithText("Addons").assertDoesNotExist()
        rule.onNodeWithContentDescription("Back").performClick()
        link.assertExists()
    }

    @Test
    fun theQuickMenuReachesTheEdgeAndLeavesTheCameraFree() {
        rule.setContent { PluviaTheme { QuickMenu(isVisible = true, onDismiss = {}, onItemSelected = { true }) } }
        fun closeButton() = rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Close"))).fetchSemanticsNode().boundsInWindow.right
        turn(CAMERA, 0)
        val free = decor.width - closeButton()
        turn(0, CAMERA)
        assertEquals(CAMERA + free, decor.width - closeButton(), 1f)
        val at = screen()
        listOf(0, at.height / 2, at.height - 1).forEach { assertColour(Color.rgb(0x0F, 0x1B, 0x24), at.width - 1, it, at) }
    }
}
