package com.winlator.inputcontrols

import android.view.KeyEvent
import com.winlator.inputcontrols.ControllerEvents.PRO
import com.winlator.inputcontrols.ControllerEvents.XBOX
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** L2/R2 for controllers whose triggers are analog, digital, or both (#44). */
@RunWith(RobolectricTestRunner::class)
class ExternalControllerTriggerTest {

    private val ID = KeyEvent(0, 0).deviceId

    private fun key(code: Int, down: Boolean) = KeyEvent(if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code)

    @Test
    fun aTriggerThatOnlySendsItsButtonWorks() {
        val c = ExternalController()
        c.updateStateFromKeyEvent(key(KeyEvent.KEYCODE_BUTTON_L2, true))
        assertEquals(1f, c.state.triggerL, 0f)
        assertTrue(c.state.isPressed(ExternalController.IDX_BUTTON_L2.toInt()))
        // a stick moving sends motion events with the trigger axis at 0; the held button stays held
        c.applyAnalogTriggers(ID, 0f, 0f)
        assertEquals(1f, c.state.triggerL, 0f)
        c.updateStateFromKeyEvent(key(KeyEvent.KEYCODE_BUTTON_L2, false))
        assertEquals(0f, c.state.triggerL, 0f)
        assertFalse(c.state.isPressed(ExternalController.IDX_BUTTON_L2.toInt()))
        assertFalse(c.hasAnalogTrigger(KeyEvent.KEYCODE_BUTTON_L2, ID))
    }

    @Test
    fun anAnalogTriggerUsesItsAxisAndIgnoresItsButtonFromThenOn() {
        val c = ExternalController()
        c.applyAnalogTriggers(ID, 0f, 0.4f)
        assertTrue(c.hasAnalogTrigger(KeyEvent.KEYCODE_BUTTON_R2, ID))
        assertEquals(0.4f, c.state.triggerR, 0.0001f)
        // the digital press some controllers send alongside the axis doesn't jump it to a full press
        c.updateStateFromKeyEvent(key(KeyEvent.KEYCODE_BUTTON_R2, true))
        assertEquals(0.4f, c.state.triggerR, 0.0001f)
        c.applyAnalogTriggers(ID, 0f, 0f)
        assertEquals(0f, c.state.triggerR, 0f)
        assertFalse(c.state.isPressed(ExternalController.IDX_BUTTON_R2.toInt()))
    }

    @Test
    fun eachTriggerIsDetectedOnItsOwn() {
        val c = ExternalController()
        c.applyAnalogTriggers(ID, 0f, 0.7f)
        assertFalse(c.hasAnalogTrigger(KeyEvent.KEYCODE_BUTTON_L2, ID))
        c.updateStateFromKeyEvent(key(KeyEvent.KEYCODE_BUTTON_L2, true))
        assertEquals(1f, c.state.triggerL, 0f)
    }

    @Test
    fun anAnalogTriggerIsRememberedPerDevice() {
        val c = ExternalController()
        val code = KeyEvent.KEYCODE_BUTTON_R2
        c.updateStateFromMotionEvent(ControllerEvents.motion(trigger = 0.5f, deviceId = XBOX))
        c.updateStateFromMotionEvent(ControllerEvents.motion(deviceId = XBOX))
        c.updateStateFromKeyEvent(ControllerEvents.key(code, true, XBOX))
        assertEquals("its own button is ignored", 0f, c.state.triggerR, 0f)

        // A button-only pad, or the same pad connected again under a new ID.
        c.updateStateFromKeyEvent(ControllerEvents.key(code, true, PRO))
        c.updateStateFromMotionEvent(ControllerEvents.motion(stick = 0.5f, deviceId = PRO))
        assertEquals(1f, c.state.triggerR, 0f)
        c.updateStateFromKeyEvent(ControllerEvents.key(code, false, PRO))
        assertEquals(0f, c.state.triggerR, 0f)
    }

    @Test
    fun releasingTheAxesLetsGoOfWhatTheyHoldButNotOfATriggersButton() {
        val c = ExternalController()
        c.updateStateFromMotionEvent(ControllerEvents.motion(stick = 0.8f))
        c.updateStateFromKeyEvent(ControllerEvents.key(KeyEvent.KEYCODE_BUTTON_L2, true))
        assertTrue(c.releaseAxes())
        assertEquals(0f, c.state.thumbLX, 0f)
        assertEquals(1f, c.state.triggerL, 0f)
        assertFalse("nothing left to let go", c.releaseAxes())

        c.updateStateFromMotionEvent(ControllerEvents.motion(trigger = 0.6f))
        assertTrue(c.releaseAxes())
        assertEquals(0f, c.state.triggerR, 0f)
        assertFalse(c.state.isPressed(ExternalController.IDX_BUTTON_R2.toInt()))
        c.updateStateFromMotionEvent(ControllerEvents.motion(trigger = 0.5f))
        assertEquals("still held: its next event counts", 0.5f, c.state.triggerR, 0.0001f)
    }
}
