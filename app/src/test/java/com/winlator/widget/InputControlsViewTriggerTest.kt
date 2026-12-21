package com.winlator.widget

import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.winlator.inputcontrols.Binding
import com.winlator.inputcontrols.ControllerEvents
import com.winlator.inputcontrols.ControllerEvents.PRO
import com.winlator.inputcontrols.ControllerEvents.XBOX
import com.winlator.inputcontrols.ControlsProfile
import com.winlator.inputcontrols.ExternalControllerBinding
import com.winlator.xserver.XKeycode
import com.winlator.xserver.XServer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner

/** The view's own copy of the physical controller path, used when PhysicalControllerHandler takes no event. */
@RunWith(RobolectricTestRunner::class)
class InputControlsViewTriggerTest {
    private val profile = ControlsProfile(ApplicationProvider.getApplicationContext(), 4242).apply {
        addController("*").addControllerBinding(
            ExternalControllerBinding().apply {
                setKeyCode(KeyEvent.KEYCODE_BUTTON_R2)
                setBinding(Binding.GAMEPAD_BUTTON_R2)
            },
        )
    }
    private val view = InputControlsView(ApplicationProvider.getApplicationContext()).apply { setProfile(this@InputControlsViewTriggerTest.profile) }

    private fun key(down: Boolean) = view.onKeyEvent(ControllerEvents.key(KeyEvent.KEYCODE_BUTTON_R2, down))

    private fun motion(trigger: Float, deviceId: Int = PRO) = view.onGenericMotionEvent(ControllerEvents.motion(trigger = trigger, deviceId = deviceId))

    private fun assertTrigger(expected: Float) = assertEquals(expected, profile.gamepadState.triggerR, 0f)

    @Test
    fun `a button-only trigger stays held while a stick moves`() {
        key(true)
        repeat(3) { motion(0f) }
        assertTrigger(1f)
        key(false)
        assertTrigger(0f)
    }

    @Test
    fun `an analog trigger is released by its own axis only`() {
        motion(0.5f)
        assertTrigger(1f)
        motion(0f, deviceId = XBOX)
        assertTrigger(1f)
        motion(0f)
        assertTrigger(0f)
    }

    @Test
    fun `a button-only trigger stays held after another controller used an analog one`() {
        motion(0.5f, deviceId = XBOX)
        motion(0f, deviceId = XBOX)
        key(true)
        motion(0f)
        assertTrigger(1f)
        key(false)
        assertTrigger(0f)
    }

    /** A view whose R2 types E, as the fallback route sees it. */
    private fun withKeyTrigger(test: (InputControlsView, XServer) -> Unit) {
        val keyProfile = ControlsProfile(ApplicationProvider.getApplicationContext(), 4243).apply {
            addController("*").addControllerBinding(
                ExternalControllerBinding().apply {
                    setKeyCode(KeyEvent.KEYCODE_BUTTON_R2)
                    setBinding(Binding.KEY_E)
                },
            )
        }
        val xServer = mock<XServer>()
        val keyView = InputControlsView(ApplicationProvider.getApplicationContext()).apply {
            setXServer(xServer)
            setProfile(keyProfile)
        }
        test(keyView, xServer)
    }

    @Test
    fun `a trigger its axis holds ignores its button`() = withKeyTrigger { view, xServer ->
        view.onGenericMotionEvent(ControllerEvents.motion(trigger = 0.5f))
        view.onKeyEvent(ControllerEvents.key(KeyEvent.KEYCODE_BUTTON_R2, true))
        view.onKeyEvent(ControllerEvents.key(KeyEvent.KEYCODE_BUTTON_R2, false))
        verify(xServer, never()).injectKeyRelease(XKeycode.KEY_E)
        view.onGenericMotionEvent(ControllerEvents.motion(trigger = 0f))
        verify(xServer, times(1)).injectKeyRelease(XKeycode.KEY_E)
    }

    @Test
    fun `a key-up whose press was never seen lets go of nothing`() = withKeyTrigger { view, xServer ->
        view.onKeyEvent(ControllerEvents.key(KeyEvent.KEYCODE_BUTTON_R2, false))
        verify(xServer, never()).injectKeyRelease(XKeycode.KEY_E)
    }

    @Test
    fun `a menu lets go of a held button and ignores its later key-up`() = withKeyTrigger { view, xServer ->
        view.onKeyEvent(ControllerEvents.key(KeyEvent.KEYCODE_BUTTON_R2, true))
        view.releaseHeld()
        verify(xServer, times(1)).injectKeyRelease(XKeycode.KEY_E)
        view.onKeyEvent(ControllerEvents.key(KeyEvent.KEYCODE_BUTTON_R2, false))
        verify(xServer, times(1)).injectKeyRelease(XKeycode.KEY_E)
    }
}
