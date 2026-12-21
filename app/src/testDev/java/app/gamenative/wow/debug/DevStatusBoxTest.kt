package app.gamenative.wow.debug

import android.app.Application
import android.view.View.MeasureSpec
import app.gamenative.wow.debug.DevStatus.Light
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Runs with -Pdev only, like the code it tests. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text sizes.
@Config(application = Application::class, sdk = [34])
class DevStatusBoxTest {
    @Test
    fun aLongTextAndTheStepBeforeAreShownInFull() {
        val app = RuntimeEnvironment.getApplication()
        val text = "Put the phone down on the table, screen up, and leave it alone until the box turns green again"
        val before = "Comparing ZeroFG against LSFG at 2x in Orgrimmar with the camera turning slowly"
        DevStatus.save(app, DevStatus(Light.RED, text, System.currentTimeMillis(), 3, 8, before))
        val box = DevStatusBox(app)
        box.refresh()
        val width = (500 * app.resources.displayMetrics.density).toInt()
        box.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))

        listOf(text to box.textLayout!!, "✓ $before" to box.beforeLayout!!).forEach { (full, layout) ->
            assertEquals(full, layout.text.toString())
            assertTrue("${layout.lineCount} lines", layout.lineCount > 1)
            (0 until layout.lineCount).forEach { assertEquals(0, layout.getEllipsisCount(it)) }
        }
        val lines = box.textLayout!!.height + box.beforeLayout!!.height
        assertTrue("${box.measuredHeight} px for $lines px of text", box.measuredHeight > lines)
    }
}
