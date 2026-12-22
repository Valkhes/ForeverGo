package app.gamenative.wow.debug

import android.app.Application
import android.graphics.Rect
import android.view.View.MeasureSpec
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.children
import app.gamenative.wow.debug.DevStatus.Light
import app.gamenative.wow.ui.ForeverGoApp
import app.gamenative.wow.ui.TouchTourState
import app.gamenative.wow.ui.installFakeGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LONG_TEXT = "Put the phone down on the table, screen up, and leave it alone until the box turns green again"
private const val LONG_BEFORE = "Comparing ZeroFG against LSFG at 2x in Orgrimmar with the camera turning slowly"

/** Runs with -Pdev only, like the code it tests. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text sizes.
@Config(application = Application::class, sdk = [34])
class DevStatusBoxTest {
    @Test
    fun aLongTextAndTheStepBeforeAreShownInFull() {
        val app = RuntimeEnvironment.getApplication()
        DevStatus.save(app, DevStatus(Light.RED, LONG_TEXT, System.currentTimeMillis(), 3, 8, LONG_BEFORE))
        val box = DevStatusBox(app)
        box.refresh()
        val width = (500 * app.resources.displayMetrics.density).toInt()
        box.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))

        listOf(LONG_TEXT to box.textLayout!!, "✓ $LONG_BEFORE" to box.beforeLayout!!).forEach { (full, layout) ->
            assertEquals(full, layout.text.toString())
            assertTrue("${layout.lineCount} lines", layout.lineCount > 1)
            (0 until layout.lineCount).forEach { assertEquals(0, layout.getEllipsisCount(it)) }
        }
        val lines = box.textLayout!!.height + box.beforeLayout!!.height
        assertTrue("${box.measuredHeight} px for $lines px of text", box.measuredHeight > lines)
    }
}

/** The owner's phone: 2000 x 923 px. Runs with -Pdev only. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w838dp-h387dp-land-382dpi")
class DevStatusBoxLauncherTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val compose = createAndroidComposeRule<ComponentActivity>()

    // The box must be installed before the activity starts, as the app does.
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            DevStatus.save(app, DevStatus(Light.YELLOW, "Paused", System.currentTimeMillis(), 2, 7))
            DevStatusBox.install(app)
            DebugTimeline.on = true
        }

        override fun after() {
            DebugTimeline.on = false
        }
    }).around(compose)

    @Test
    fun coversNoLauncherTextOrControlForOneToThreeLines() {
        installFakeGame(app)
        TouchTourState.setDone(app, true)
        compose.setContent { ForeverGoApp(onPreparation = { _, _ -> }, onLaunch = {}) }
        compose.onNode(hasText("Recording on")).assertExists()

        listOf(
            DevStatus(Light.YELLOW, "Paused", System.currentTimeMillis(), 2, 7),
            DevStatus(Light.RED, LONG_TEXT, System.currentTimeMillis(), 3, 8, LONG_BEFORE),
        ).forEach { status ->
            DevStatus.save(app, status)
            compose.runOnUiThread(DevStatusBox::refreshAll)
            compose.waitForIdle()
            val decor = compose.activity.window.decorView as ViewGroup
            assertEquals(2000f, decor.width.toFloat(), 2f)
            val box = decor.children.filterIsInstance<DevStatusBox>().single()
            val lines = box.textLayout!!.lineCount + (box.beforeLayout?.lineCount ?: 0)
            val drawn = Rect(box.left, box.top, box.right, box.bottom)
            assertTrue("$lines lines, box $drawn", drawn.height() >= box.measuredHeight && drawn.right <= decor.width)

            val shown = SemanticsMatcher("text, description or action") {
                SemanticsProperties.Text in it.config || SemanticsProperties.ContentDescription in it.config
            } or hasClickAction()
            val nodes = compose.onAllNodes(shown, useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue(nodes.size > 10)
            nodes.forEach { node ->
                val at = node.boundsInWindow
                val under = Rect(at.left.toInt(), at.top.toInt(), at.right.toInt(), at.bottom.toInt())
                assertTrue("$lines lines: box $drawn covers ${node.config} at $under", !Rect.intersects(drawn, under))
            }
        }
    }
}
