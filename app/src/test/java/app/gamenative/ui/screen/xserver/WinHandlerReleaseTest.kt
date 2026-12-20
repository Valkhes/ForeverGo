package app.gamenative.ui.screen.xserver

import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.winlator.inputcontrols.ControllerEvents
import com.winlator.inputcontrols.ControllerManager
import com.winlator.inputcontrols.ControllerEvents.PRO
import com.winlator.inputcontrols.ExternalController
import com.winlator.widget.XServerRendererView
import com.winlator.winhandler.WinHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** Player one's buttons that pass straight to the game, without a profile binding. */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.winlator.winhandler"], shadows = [WinHandlerReleaseTest.NoNativeLibrary::class])
class WinHandlerReleaseTest {
    /** The JVM has no evshim; instrumented, the class's native calls do nothing. */
    @Implements(WinHandler::class)
    class NoNativeLibrary {
        companion object {
            @JvmStatic @Implementation
            fun __staticInitializer__() = Unit
        }
    }

    @Test
    fun `a menu lets go of player one's passthrough buttons and button-held triggers`() {
        val view = mock<XServerRendererView> { on { context } doReturn ApplicationProvider.getApplicationContext() }
        ControllerManager.getInstance().init(ApplicationProvider.getApplicationContext())
        val handler = WinHandler(mock(), view)
        val pad = ExternalController().apply { ExternalController::class.java.getDeclaredField("deviceId").apply { isAccessible = true }.setInt(this, PRO) }
        WinHandler::class.java.getDeclaredField("currentController").apply { isAccessible = true }.set(handler, pad)

        handler.onKeyEvent(ControllerEvents.key(KeyEvent.KEYCODE_BUTTON_A, true))
        handler.onKeyEvent(ControllerEvents.key(KeyEvent.KEYCODE_BUTTON_R2, true))
        assertTrue(pad.state.isPressed(ExternalController.IDX_BUTTON_A.toInt()))
        handler.releaseHeld()

        assertFalse(pad.state.isPressed(ExternalController.IDX_BUTTON_A.toInt()))
        assertEquals(0f, pad.state.triggerR, 0f)
        assertFalse(pad.state.isPressed(ExternalController.IDX_BUTTON_R2.toInt()))
    }
}
