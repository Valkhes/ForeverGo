package app.gamenative.wow.ui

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

/** A side panel's colour reaches the screen's edges behind the camera and the bars; nothing in it does. */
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
    fun theSettingsColumnReachesTheEdges() {
        installFakeGame(RuntimeEnvironment.getApplication())
        TouchTourState.setDone(RuntimeEnvironment.getApplication(), true)
        rule.setContent { ForeverGoApp(onPreparation = { _, _ -> }, onLaunch = {}) }
        rule.onAllNodes((hasText("Settings") or hasContentDescription("Settings")) and hasClickAction()).onFirst().performClick()
        fun check(left: Int, right: Int) {
            val at = screen()
            val bottom = at.height - 1
            listOf(0 to 0, 0 to bottom / 2, 0 to bottom, left to 0, left + 100 to bottom).forEach { (x, y) -> assertColour(Fw.Rail.toArgb(), x, y, at) }
            listOf(0, bottom / 2, bottom).forEach { assertColour(Fw.Ground.toArgb(), at.width - 1, it, at) }
            assertControlsClear(left, right)
        }
        listOf(CAMERA to 0, 0 to CAMERA).forEach { (left, right) ->
            turn(left, right)
            category("Graphics").performClick()
            check(left, right)
            // A page beside the categories.
            rule.onNode(hasText("Driver") and hasClickAction()).performScrollTo().performClick()
            check(left, right)
            // A page over the whole screen.
            category("Controls").performClick()
            rule.onNode(hasText("Touch controls") and hasClickAction()).performScrollTo().performClick()
            val at = screen()
            listOf(0, at.width - 1).forEach { assertColour(Fw.Ground.toArgb(), it, at.height / 2, at) }
            assertControlsClear(left, right)
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        }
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
