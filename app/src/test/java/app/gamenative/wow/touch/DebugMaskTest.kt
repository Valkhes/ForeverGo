package app.gamenative.wow.touch

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.children
import app.gamenative.wow.debug.DebugStrip
import app.gamenative.wow.debug.DebugTimeline
import com.winlator.xserver.ScreenInfo
import com.winlator.xserver.XServer
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Debug Log switched on while the game runs: the black mask grows over the addon's log strip at once. */
@RunWith(RobolectricTestRunner::class)
class DebugMaskTest {
    @After
    fun tearDown() {
        DebugTimeline.on = false
    }

    @Test
    fun maskFollowsDebugLogDuringAGame() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val host = FrameLayout(activity).also(activity::setContentView)
        val xServer = mockk<XServer>(relaxed = true)
        val screen = ScreenInfo("1414x652")
        XServer::class.java.getField("screenInfo").apply { isAccessible = true }.set(xServer, screen)
        every { xServer.renderer } returns mockk(relaxed = true)
        WowTouchLayer.attach(host, xServer, mockk(relaxed = true), {}, {}, {}, {})
        shadowOf(Looper.getMainLooper()).idle()
        val layer = WowTouchLayer.root as ViewGroup
        val mask = layer.children.first { (it.background as? ColorDrawable)?.color == Color.BLACK }
        fun covers(columns: Int, rows: Int) = mask.width >= columns * 4 * layer.width / 1414 && mask.height >= rows * 4 * layer.height / 652

        assertTrue(layer.width > 0 && covers(BeaconCodec.CELLS + BeaconV2.CELLS, 1))
        val small = mask.width

        DebugTimeline.on = true
        TouchSession.debug(true)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("log strip uncovered", covers(DebugStrip.COLUMNS, 1 + DebugStrip.ROWS) && mask.width > small)

        DebugTimeline.on = false
        TouchSession.debug(false)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("small again", mask.width == small)
        host.removeView(layer as View)
    }
}
