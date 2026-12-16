package app.gamenative.wow.touch

import android.app.Application
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import com.winlator.xserver.XKeycode
import java.lang.reflect.Proxy
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Jump holds Space as long as the finger stays and never leaves it stuck; the other buttons tap. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class KeyButtonsViewTest {
    private val calls = mutableListOf<String>()
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    private fun show(key: KeyButton): KeyButtonsView {
        val sink = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(TouchSink::class.java)) { _, method, args ->
            calls += "${method.name} ${(args[0] as? Chord)?.key ?: args[0]}"
            null
        } as TouchSink
        val view = KeyButtonsView(activity, sink, key)
        activity.setContentView(FrameLayout(activity).apply { addView(view, ViewGroup.LayoutParams(100, 100)) })
        pass(0)
        return view
    }

    private fun KeyButtonsView.touch(action: Int, x: Float = 50f) = onTouchEvent(MotionEvent.obtain(0, 0, action, x, 50f, 0))

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun holdingJumpHoldsSpaceUntilTheFingerLifts() {
        val view = show(KeyButton.JUMP)
        view.touch(MotionEvent.ACTION_DOWN)
        assertEquals(listOf(DOWN), calls)
        view.touch(MotionEvent.ACTION_MOVE, x = 900f)
        pass(5000)
        assertEquals(listOf(DOWN), calls)
        view.touch(MotionEvent.ACTION_UP, x = 900f)
        pass(1000)
        assertEquals(listOf(DOWN, UP), calls)
    }

    @Test fun quickTapStaysDownLongEnough() {
        val view = show(KeyButton.JUMP)
        view.touch(MotionEvent.ACTION_DOWN)
        pass(10)
        view.touch(MotionEvent.ACTION_UP)
        pass(TouchSpec.TAP_HOLD_MS - 11)
        assertEquals(listOf(DOWN), calls)
        pass(1)
        assertEquals(listOf(DOWN, UP), calls)
    }

    @Test fun twoQuickTapsAreTwoJumps() {
        val view = show(KeyButton.JUMP)
        view.touch(MotionEvent.ACTION_DOWN)
        view.touch(MotionEvent.ACTION_UP)
        pass(10)
        view.touch(MotionEvent.ACTION_DOWN)
        assertEquals(listOf(DOWN, UP, DOWN), calls)
        // The first tap's release must not end the second press.
        pass(1000)
        assertEquals(listOf(DOWN, UP, DOWN), calls)
        view.touch(MotionEvent.ACTION_UP)
        assertEquals(listOf(DOWN, UP, DOWN, UP), calls)
    }

    private fun assertReleasesAtOnce(interrupt: (KeyButtonsView) -> Unit) {
        for (lifted in listOf(false, true)) {
            val view = show(KeyButton.JUMP)
            calls.clear()
            view.touch(MotionEvent.ACTION_DOWN)
            if (lifted) view.touch(MotionEvent.ACTION_UP)
            interrupt(view)
            assertEquals(listOf(DOWN, UP), calls)
            view.touch(MotionEvent.ACTION_UP)
            pass(1000)
            assertEquals(listOf(DOWN, UP), calls)
        }
    }

    @Test fun cancelReleasesAtOnce() = assertReleasesAtOnce { it.touch(MotionEvent.ACTION_CANCEL) }

    @Test fun detachReleasesAtOnce() = assertReleasesAtOnce { (it.parent as ViewGroup).removeView(it) }

    @Test fun focusLossReleasesAtOnce() = assertReleasesAtOnce { it.onWindowFocusChanged(false) }

    @Test fun useAndChatStillTap() {
        for (key in listOf(KeyButton.USE, KeyButton.CHAT)) {
            calls.clear()
            val view = show(key)
            view.touch(MotionEvent.ACTION_DOWN)
            pass(1000)
            view.touch(MotionEvent.ACTION_UP)
            pass(1000)
            assertEquals(listOf("tap ${key.chord.key}"), calls)
        }
    }

    private companion object {
        val DOWN = "keyDown ${XKeycode.KEY_SPACE}"
        val UP = "keyUp ${XKeycode.KEY_SPACE}"
    }
}
