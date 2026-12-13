package app.gamenative.wow.input

import android.content.Context
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.winlator.inputcontrols.ExternalController
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ControllerPaddlesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("wow_settings", Context.MODE_PRIVATE)

    @Before
    fun reset() {
        prefs.edit().remove("paddle_left").remove("paddle_right").commit()
        ControllerPaddles.load(context)
    }

    @Test
    fun bothDefaultOff() {
        assertEquals(-1, ControllerPaddles.get(context, false))
        assertEquals(-1, ControllerPaddles.get(context, true))
        assertEquals(-1, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_C))
        assertEquals(-1, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_Z))
    }

    @Test
    fun leftPaddleCopiesTheButtonYouPick() {
        ControllerPaddles.set(context, false, ExternalController.IDX_BUTTON_L3.toInt())
        assertEquals(ExternalController.IDX_BUTTON_L3.toInt(), ControllerPaddles.buttonFor(KeyEvent.KEYCODE_BUTTON_C))
        assertEquals(-1, ControllerPaddles.buttonFor(KeyEvent.KEYCODE_BUTTON_Z))
    }

    @Test
    fun setRejectsAButtonThatIsNotAChoice() {
        ControllerPaddles.set(context, false, ExternalController.IDX_BUTTON_A.toInt())
        ControllerPaddles.set(context, false, 99)
        assertEquals(ExternalController.IDX_BUTTON_A.toInt(), ControllerPaddles.get(context, false))
        assertEquals(ExternalController.IDX_BUTTON_A.toInt(), prefs.getInt("paddle_left", -1))
    }

    @Test
    fun loadReadsSavedValues() {
        prefs.edit()
            .putInt("paddle_left", ExternalController.IDX_BUTTON_B.toInt())
            .putInt("paddle_right", ExternalController.IDX_BUTTON_Y.toInt())
            .commit()
        ControllerPaddles.load(context)
        assertEquals(ExternalController.IDX_BUTTON_B.toInt(), ControllerPaddles.buttonFor(KeyEvent.KEYCODE_BUTTON_C))
        assertEquals(ExternalController.IDX_BUTTON_Y.toInt(), ControllerPaddles.buttonFor(KeyEvent.KEYCODE_BUTTON_Z))
        assertEquals(ExternalController.IDX_BUTTON_B.toInt(), ControllerPaddles.get(context, false))
        assertEquals(ExternalController.IDX_BUTTON_Y.toInt(), ControllerPaddles.get(context, true))
    }

    @Test
    fun rightPaddleFollowsThePick() {
        ControllerPaddles.set(context, true, ExternalController.IDX_BUTTON_START.toInt())
        assertEquals(
            ExternalController.IDX_BUTTON_START.toInt(),
            ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_Z),
        )
        assertEquals(-1, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_C))
    }
}
