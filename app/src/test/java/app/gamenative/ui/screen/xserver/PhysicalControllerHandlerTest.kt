package app.gamenative.ui.screen.xserver

import android.graphics.PointF
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.winlator.inputcontrols.Binding
import com.winlator.inputcontrols.BindingCombo
import com.winlator.inputcontrols.ControllerEvents.PRO
import com.winlator.inputcontrols.ControllerEvents.XBOX
import com.winlator.inputcontrols.ControllerEvents.key
import com.winlator.inputcontrols.ControllerEvents.motion
import com.winlator.inputcontrols.ControlsProfile
import com.winlator.inputcontrols.ExternalController
import com.winlator.inputcontrols.ExternalControllerBinding
import com.winlator.inputcontrols.GamepadState
import com.winlator.xserver.Pointer
import com.winlator.xserver.XServer
import com.winlator.xserver.XKeycode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit.MILLISECONDS

@RunWith(RobolectricTestRunner::class)
class PhysicalControllerHandlerTest {
    @Test
    fun `vertical physical stick release clears gamepad state`() {
        val deviceId = 42
        val rawDownSource = ExternalControllerBinding.getKeyCodeForAxis(MotionEvent.AXIS_Y, 1)
        val rawUpSource = ExternalControllerBinding.getKeyCodeForAxis(MotionEvent.AXIS_Y, -1)
        val controller = motionController(rawDownSource, Binding.GAMEPAD_LEFT_THUMB_UP).apply {
            addControllerBinding(
                ExternalControllerBinding().apply {
                    setKeyCode(rawUpSource)
                    setBinding(Binding.GAMEPAD_LEFT_THUMB_DOWN)
                },
            )
        }
        val gamepadState = GamepadState()
        val profile = mock<ControlsProfile>()
        whenever(profile.getController(deviceId)).thenReturn(controller)
        whenever(profile.gamepadState).thenReturn(gamepadState)
        val handler = PhysicalControllerHandler(
            profile = profile,
            xServer = mock<XServer>(),
            gamepadStateSender = {},
        )
        val event = motionEvent(deviceId)

        try {
            controller.state.thumbLY = 0.8f
            assertTrue(handler.onGenericMotionEvent(event))
            assertEquals(0.8f, gamepadState.thumbLY, 0f)

            controller.state.thumbLY = 0f
            assertTrue(handler.onGenericMotionEvent(event))
            assertEquals(0f, gamepadState.thumbLY, 0f)
        } finally {
            handler.cleanup()
        }
    }

    @Test
    fun `switching profiles transmits the released old gamepad state`() {
        val deviceId = 42
        val keyCode = KeyEvent.KEYCODE_BUTTON_A
        val controllerBinding = ExternalControllerBinding().apply {
            setKeyCode(keyCode)
            setBinding(Binding.GAMEPAD_BUTTON_A)
        }
        val controller = mock<ExternalController>()
        whenever(controller.getControllerBinding(keyCode)).thenReturn(controllerBinding)
        val oldGamepadState = GamepadState()
        val oldProfile = mock<ControlsProfile>()
        whenever(oldProfile.getController(deviceId)).thenReturn(controller)
        whenever(oldProfile.gamepadState).thenReturn(oldGamepadState)
        val newProfile = mock<ControlsProfile>()
        val xServer = mock<XServer>()
        val transmittedButtonStates = mutableListOf<Boolean>()
        val handler = PhysicalControllerHandler(
            profile = oldProfile,
            xServer = xServer,
            gamepadStateSender = { state ->
                transmittedButtonStates.add(
                    state?.isPressed(ExternalController.IDX_BUTTON_A.toInt()) == true,
                )
            },
        )
        val downEvent = mock<KeyEvent>()
        whenever(downEvent.repeatCount).thenReturn(0)
        whenever(downEvent.deviceId).thenReturn(deviceId)
        whenever(downEvent.keyCode).thenReturn(keyCode)
        whenever(downEvent.action).thenReturn(KeyEvent.ACTION_DOWN)

        try {
            assertTrue(handler.onKeyEvent(downEvent))
            assertTrue(oldGamepadState.isPressed(ExternalController.IDX_BUTTON_A.toInt()))
            transmittedButtonStates.clear()

            handler.setProfile(newProfile)

            assertFalse(oldGamepadState.isPressed(ExternalController.IDX_BUTTON_A.toInt()))
            assertEquals(listOf(false), transmittedButtonStates)
        } finally {
            handler.cleanup()
        }
    }

    @Test
    fun `removing a controller releases its held digital bindings`() {
        val deviceId = 42
        val keyCode = KeyEvent.KEYCODE_BUTTON_A
        val bindingCombo = BindingCombo.fromBindings(
            listOf(Binding.KEY_E, Binding.MOUSE_LEFT_BUTTON, Binding.GAMEPAD_BUTTON_A),
        )
        val controllerBinding = ExternalControllerBinding().apply {
            setKeyCode(keyCode)
            setBindingCombo(bindingCombo)
        }
        val controller = mock<ExternalController>()
        whenever(controller.getControllerBinding(keyCode)).thenReturn(controllerBinding)
        val gamepadState = GamepadState()
        val profile = mock<ControlsProfile>()
        whenever(profile.getController(deviceId)).thenReturn(controller)
        whenever(profile.gamepadState).thenReturn(gamepadState)
        val xServer = mock<XServer>()
        val handler = PhysicalControllerHandler(profile, xServer)
        val downEvent = mock<KeyEvent>()
        whenever(downEvent.repeatCount).thenReturn(0)
        whenever(downEvent.deviceId).thenReturn(deviceId)
        whenever(downEvent.keyCode).thenReturn(keyCode)
        whenever(downEvent.action).thenReturn(KeyEvent.ACTION_DOWN)

        try {
            assertTrue(handler.onKeyEvent(downEvent))
            assertTrue(gamepadState.isPressed(ExternalController.IDX_BUTTON_A.toInt()))

            handler.onInputDeviceRemoved(deviceId)

            verify(xServer).injectKeyPress(XKeycode.KEY_E)
            verify(xServer).injectKeyRelease(XKeycode.KEY_E)
            verify(xServer).injectPointerButtonPress(Pointer.Button.BUTTON_LEFT)
            verify(xServer).injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT)
            assertFalse(gamepadState.isPressed(ExternalController.IDX_BUTTON_A.toInt()))
        } finally {
            handler.cleanup()
        }
    }

    @Test
    fun `removing a controller releases its held analog trigger binding`() = withTriggers(BindingCombo.of(Binding.KEY_E)) { handler, _, xServer ->
        assertTrue(handler.onGenericMotionEvent(motion(trigger = 1f)))
        handler.onInputDeviceRemoved(PRO)

        verify(xServer, times(2)).injectKeyPress(XKeycode.KEY_E)
        verify(xServer, times(2)).injectKeyRelease(XKeycode.KEY_E)
    }

    @Test
    fun `sequence releases mouse movement without another motion event`() {
        val keyCode = KeyEvent.KEYCODE_BUTTON_A
        val sequenceDelayMs = 150
        val controllerBinding = ExternalControllerBinding().apply {
            setKeyCode(keyCode)
            setBindingCombo(
                BindingCombo.fromBindings(
                    listOf(Binding.MOUSE_MOVE_RIGHT, Binding.KEY_E),
                    BindingCombo.Mode.SEQUENCE,
                    sequenceDelayMs,
                ),
            )
        }
        val controller = mock<ExternalController>()
        whenever(controller.getControllerBinding(keyCode)).thenReturn(controllerBinding)
        val profile = mock<ControlsProfile>()
        whenever(profile.getController(KeyEvent(KeyEvent.ACTION_DOWN, keyCode).deviceId)).thenReturn(controller)
        whenever(profile.cursorSpeed).thenReturn(1f)
        val handler = PhysicalControllerHandler(profile, mock<XServer>())

        try {
            handler.onKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            shadowOf(Looper.getMainLooper()).idleFor(1, MILLISECONDS)
            assertEquals(1f, mouseMoveOffset(handler).x, 0f)

            shadowOf(Looper.getMainLooper()).idleFor(sequenceDelayMs.toLong() - 1, MILLISECONDS)
            assertEquals(0f, mouseMoveOffset(handler).x, 0f)
            assertNull(privateField(handler, "mouseMoveTimer"))
        } finally {
            handler.cleanup()
        }
    }

    /** Runs [test] with a handler on a real profile whose shared controller binds both triggers to [combo], or to themselves. */
    private fun withTriggers(combo: BindingCombo? = null, test: (PhysicalControllerHandler, ControlsProfile, XServer) -> Unit) {
        val profile = ControlsProfile(ApplicationProvider.getApplicationContext(), 4242)
        val own = mapOf(L2 to Binding.GAMEPAD_BUTTON_L2, R2 to Binding.GAMEPAD_BUTTON_R2)
        own.forEach { (code, binding) ->
            profile.addController("*").addControllerBinding(
                ExternalControllerBinding().apply {
                    setKeyCode(code)
                    setBindingCombo(combo ?: BindingCombo.of(binding))
                },
            )
        }
        for ((sign, binding) in listOf(1 to Binding.GAMEPAD_LEFT_THUMB_RIGHT, -1 to Binding.GAMEPAD_LEFT_THUMB_LEFT)) {
            profile.addController("*").addControllerBinding(
                ExternalControllerBinding().apply {
                    setKeyCode(ExternalControllerBinding.getKeyCodeForAxis(MotionEvent.AXIS_X, sign.toByte()))
                    setBinding(binding)
                },
            )
        }
        val xServer = mock<XServer>()
        val handler = PhysicalControllerHandler(profile, xServer, gamepadStateSender = {})
        try {
            test(handler, profile, xServer)
        } finally {
            handler.cleanup()
        }
    }

    private fun ControlsProfile.trigger(code: Int) = gamepadState.run { if (code == L2) triggerL else triggerR }

    @Test
    fun `a trigger that only sends its button stays held while a stick moves`() = withTriggers { handler, profile, _ ->
        for (code in listOf(R2, L2)) {
            assertTrue(handler.onGenericMotionEvent(motion(stick = 0.5f)))
            handler.onKeyEvent(key(code, true))
            for (stick in listOf(0.2f, 0.6f, 0f, -1f)) {
                assertTrue(handler.onGenericMotionEvent(motion(stick)))
                assertEquals(stick, profile.gamepadState.thumbLX, 0.0001f)
                assertEquals("held after stick at $stick", 1f, profile.trigger(code), 0f)
            }

            handler.onKeyEvent(key(code, false))
            assertEquals(0f, profile.trigger(code), 0f)
            handler.onGenericMotionEvent(motion(stick = 0.9f))
            assertEquals("not pressed again", 0f, profile.trigger(code), 0f)
        }
    }

    @Test
    fun `a button-only trigger bound to a key is pressed and released once`() =
        withTriggers(BindingCombo.fromBindings(listOf(Binding.KEY_E, Binding.MOUSE_LEFT_BUTTON))) { handler, _, xServer ->
            handler.onKeyEvent(key(R2, true))
            repeat(5) { handler.onGenericMotionEvent(motion(stick = it / 5f)) }
            verify(xServer, never()).injectKeyRelease(XKeycode.KEY_E)

            handler.onKeyEvent(key(R2, false))
            handler.onGenericMotionEvent(motion(stick = 0.5f))
            verify(xServer, times(1)).injectKeyPress(XKeycode.KEY_E)
            verify(xServer, times(1)).injectKeyRelease(XKeycode.KEY_E)
            verify(xServer, times(1)).injectPointerButtonPress(Pointer.Button.BUTTON_LEFT)
            verify(xServer, times(1)).injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT)
        }

    @Test
    fun `stick movement does not fire a held trigger's sequence again`() =
        withTriggers(BindingCombo.fromBindings(listOf(Binding.KEY_E, Binding.KEY_F), BindingCombo.Mode.SEQUENCE, 100)) { handler, _, xServer ->
            handler.onKeyEvent(key(R2, true))
            repeat(5) {
                handler.onGenericMotionEvent(motion(stick = it / 5f))
                shadowOf(Looper.getMainLooper()).idleFor(200, MILLISECONDS)
            }
            handler.onKeyEvent(key(R2, false))
            shadowOf(Looper.getMainLooper()).idleFor(500, MILLISECONDS)
            verify(xServer, times(1)).injectKeyPress(XKeycode.KEY_E)
            verify(xServer, times(1)).injectKeyPress(XKeycode.KEY_F)
        }

    @Test
    fun `an analog trigger follows its axis even when its button comes first`() = withTriggers { handler, profile, _ ->
        handler.onKeyEvent(key(R2, true))
        handler.onGenericMotionEvent(motion(stick = 0.5f))
        for (pull in listOf(0.2f, 0.7f, 0.05f)) {
            handler.onGenericMotionEvent(motion(trigger = pull))
            assertEquals(pull, profile.trigger(R2), 0.0001f)
        }
        handler.onKeyEvent(key(R2, false))
        handler.onGenericMotionEvent(motion())
        assertEquals(0f, profile.trigger(R2), 0f)

        // Later pulls: the button alone no longer counts.
        handler.onKeyEvent(key(R2, true))
        assertEquals(0f, profile.trigger(R2), 0f)
        handler.onGenericMotionEvent(motion(trigger = 0.3f))
        handler.onGenericMotionEvent(motion())
        handler.onKeyEvent(key(R2, false))
        assertEquals(0f, profile.trigger(R2), 0f)
    }

    @Test
    fun `one controller's stick does not release another's trigger`() = withTriggers { handler, profile, _ ->
        handler.onKeyEvent(key(R2, true))
        handler.onGenericMotionEvent(motion(stick = 0.5f, deviceId = XBOX))
        assertEquals(1f, profile.trigger(R2), 0f)
        handler.onKeyEvent(key(R2, false))

        handler.onGenericMotionEvent(motion(trigger = 0.6f, deviceId = XBOX))
        handler.onGenericMotionEvent(motion(stick = 0.5f))
        assertEquals(0.6f, profile.trigger(R2), 0.0001f)
        handler.onGenericMotionEvent(motion(deviceId = XBOX))
        assertEquals(0f, profile.trigger(R2), 0f)
    }

    @Test
    fun `a button-only trigger works after another controller used an analog one`() = withTriggers { handler, profile, _ ->
        handler.onGenericMotionEvent(motion(trigger = 0.6f, deviceId = XBOX))
        handler.onGenericMotionEvent(motion(deviceId = XBOX))
        for (code in listOf(R2, L2)) {
            handler.onKeyEvent(key(code, true))
            handler.onGenericMotionEvent(motion(stick = 0.5f))
            assertEquals(1f, profile.trigger(code), 0f)
            handler.onKeyEvent(key(code, false))
            assertEquals(0f, profile.trigger(code), 0f)

            handler.onKeyEvent(key(code, true, deviceId = XBOX))
            assertEquals("the analog one still ignores its button", 0f, profile.trigger(code), 0f)
        }
    }

    @Test
    fun `a stick does not press a trigger another controller holds`() = withTriggers(BindingCombo.of(Binding.KEY_E)) { handler, _, xServer ->
        handler.onGenericMotionEvent(motion(trigger = 0.6f, deviceId = XBOX))
        handler.onGenericMotionEvent(motion(stick = 0.5f))
        handler.onInputDeviceRemoved(XBOX)
        handler.onGenericMotionEvent(motion(stick = 0.2f))
        // L2 and R2 are both bound to it here.
        verify(xServer, times(2)).injectKeyPress(XKeycode.KEY_E)
        verify(xServer, times(2)).injectKeyRelease(XKeycode.KEY_E)
    }

    @Test
    fun `a trigger let go in a menu is released, one not held is left alone`() = withTriggers { handler, profile, _ ->
        handler.onKeyEvent(key(R2, true))
        handler.releaseHeldButton(key(R2, false, deviceId = XBOX))
        assertEquals(1f, profile.trigger(R2), 0f)
        handler.releaseHeldButton(key(R2, false))
        assertEquals(0f, profile.trigger(R2), 0f)
    }

    @Test
    fun `a menu lets go of sticks and analog triggers, and one still held works again with its next event`() = withTriggers { handler, profile, _ ->
        handler.onGenericMotionEvent(motion(stick = 0.8f, trigger = 0.6f))
        handler.releaseHeld()
        assertEquals(0f, profile.gamepadState.thumbLX, 0f)
        assertEquals(0f, profile.trigger(R2), 0f)

        handler.onGenericMotionEvent(motion(stick = 0.7f, trigger = 0.5f))
        assertEquals(0.7f, profile.gamepadState.thumbLX, 0.0001f)
        assertEquals(0.5f, profile.trigger(R2), 0.0001f)
        handler.onGenericMotionEvent(motion())
        assertEquals(0f, profile.gamepadState.thumbLX, 0f)
        assertEquals(0f, profile.trigger(R2), 0f)
    }

    @Test
    fun `a menu lets go of a button-only trigger, and a new press works`() = withTriggers { handler, profile, _ ->
        handler.onKeyEvent(key(R2, true))
        handler.onGenericMotionEvent(motion(stick = 0.8f))
        handler.releaseHeld()
        assertEquals(0f, profile.trigger(R2), 0f)
        handler.releaseHeldButton(key(R2, false))
        handler.onKeyEvent(key(R2, true))
        assertEquals(1f, profile.trigger(R2), 0f)
        handler.onKeyEvent(key(R2, false))
        assertEquals(0f, profile.trigger(R2), 0f)
    }

    @Test
    fun `a menu lets go of held buttons and ignores their later key-up`() =
        withTriggers(BindingCombo.fromBindings(listOf(Binding.KEY_E, Binding.MOUSE_LEFT_BUTTON))) { handler, _, xServer ->
            handler.onKeyEvent(key(R2, true))
            handler.releaseHeld()
            verify(xServer).injectKeyRelease(XKeycode.KEY_E)
            verify(xServer).injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT)

            handler.releaseHeldButton(key(R2, false))
            handler.onKeyEvent(key(R2, false))
            verify(xServer, times(1)).injectKeyRelease(XKeycode.KEY_E)
            verify(xServer, times(1)).injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT)
        }

    @Test
    fun `a menu stops held mouse movement and scrolling`() =
        withTriggers(BindingCombo.fromBindings(listOf(Binding.MOUSE_MOVE_RIGHT, Binding.MOUSE_SCROLL_DOWN))) { handler, _, _ ->
            handler.onKeyEvent(key(R2, true))
            handler.releaseHeld()
            assertEquals(0f, mouseMoveOffset(handler).x, 0f)
            assertNull(privateField(handler, "mouseMoveTimer"))
            assertNull(privateField(handler, "scrollRepeatTimer"))
        }

    @Test
    fun `a key-up whose press was never seen lets go of nothing`() =
        withTriggers(BindingCombo.of(Binding.KEY_E)) { handler, _, xServer ->
            handler.onKeyEvent(key(R2, false))
            verify(xServer, never()).injectKeyRelease(XKeycode.KEY_E)
        }

    @Test
    fun `a trigger its axis holds ignores its button, for keys and sequences, axis first`() {
        for (combo in listOf(BindingCombo.fromBindings(listOf(Binding.KEY_E, Binding.MOUSE_LEFT_BUTTON)), sequence())) {
            withTriggers(combo) { handler, _, xServer ->
                handler.onGenericMotionEvent(motion(trigger = 0.6f))
                handler.onKeyEvent(key(R2, true))
                handler.onKeyEvent(key(R2, false))
                shadowOf(Looper.getMainLooper()).idleFor(500, MILLISECONDS)
                if (combo.isSequence) {
                    // L2 and R2 are both bound to it here: one sequence each.
                    verify(xServer, times(2)).injectKeyPress(XKeycode.KEY_F)
                } else {
                    verify(xServer, never()).injectKeyRelease(XKeycode.KEY_E)
                    verify(xServer, never()).injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT)
                    handler.onGenericMotionEvent(motion())
                    verify(xServer, times(2)).injectKeyRelease(XKeycode.KEY_E)
                }
            }
        }
    }

    @Test
    fun `a trigger its axis takes over keeps the button's press until the axis lets go, button first`() {
        for (combo in listOf(BindingCombo.fromBindings(listOf(Binding.KEY_E, Binding.MOUSE_LEFT_BUTTON)), sequence())) {
            withTriggers(combo) { handler, _, xServer ->
                handler.onKeyEvent(key(R2, true))
                handler.onGenericMotionEvent(motion(trigger = 0.6f))
                handler.onKeyEvent(key(R2, false))
                shadowOf(Looper.getMainLooper()).idleFor(500, MILLISECONDS)
                if (combo.isSequence) {
                    verify(xServer, times(2)).injectKeyPress(XKeycode.KEY_F)
                } else {
                    verify(xServer, never()).injectKeyRelease(XKeycode.KEY_E)
                    handler.onGenericMotionEvent(motion())
                    verify(xServer, times(2)).injectKeyRelease(XKeycode.KEY_E)
                    handler.releaseHeld()
                    verify(xServer, times(2)).injectKeyRelease(XKeycode.KEY_E)
                }
            }
        }
    }

    private fun sequence() = BindingCombo.fromBindings(listOf(Binding.KEY_E, Binding.KEY_F), BindingCombo.Mode.SEQUENCE, 100)

    @Test
    fun `a held button-only trigger is released when its controller, profile or handler goes`() {
        val endings = listOf<(PhysicalControllerHandler) -> Unit>({ it.onInputDeviceRemoved(PRO) }, { it.setProfile(null) }, { it.cleanup() })
        endings.forEach { end ->
            withTriggers { handler, profile, _ ->
                handler.onKeyEvent(key(R2, true))
                handler.onGenericMotionEvent(motion(stick = 0.5f))
                assertEquals(1f, profile.trigger(R2), 0f)
                end(handler)
                assertEquals(0f, profile.trigger(R2), 0f)
            }
        }
    }

    private fun mouseMoveOffset(handler: PhysicalControllerHandler): PointF {
        return privateField(handler, "mouseMoveOffset") as PointF
    }

    private fun motionController(keyCode: Int, binding: Binding): ExternalController {
        return object : ExternalController() {
            override fun updateStateFromMotionEvent(event: MotionEvent): Boolean = true
        }.apply {
            addControllerBinding(
                ExternalControllerBinding().apply {
                    setKeyCode(keyCode)
                    setBinding(binding)
                },
            )
        }
    }

    private fun motionEvent(deviceId: Int): MotionEvent {
        return mock<MotionEvent>().also { event ->
            whenever(event.deviceId).thenReturn(deviceId)
        }
    }

    private fun privateField(handler: PhysicalControllerHandler, name: String): Any? {
        val field = PhysicalControllerHandler::class.java.getDeclaredField(name)
        field.isAccessible = true
        return field.get(handler)
    }

    private companion object {
        const val L2 = KeyEvent.KEYCODE_BUTTON_L2
        const val R2 = KeyEvent.KEYCODE_BUTTON_R2
    }
}
