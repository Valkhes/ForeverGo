package com.winlator.inputcontrols

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.InputDeviceBuilder

/** Real input events from two controllers, for the tests that send them through a whole input path. */
object ControllerEvents {
    const val PRO = 7
    const val XBOX = 8
    private val AXES = intArrayOf(MotionEvent.AXIS_X, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER)

    private fun device(id: Int) = InputDeviceBuilder.newBuilder().setId(id).setName("pad $id").setDescriptor("pad $id").apply {
        AXES.forEach { addMotionRange(it, InputDevice.SOURCE_JOYSTICK, -1f, 1f, 0f, 0f, 0f) }
    }.build()

    fun key(code: Int, down: Boolean, deviceId: Int = PRO) =
        KeyEvent(0, 0, if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code, 0, 0, deviceId, 0)

    /** Both triggers at [trigger]; a controller without trigger axes always reports 0. */
    fun motion(stick: Float = 0f, trigger: Float = 0f, deviceId: Int = PRO): MotionEvent {
        val pointers = arrayOf(MotionEvent.PointerProperties().apply { id = 0 })
        val values = MotionEvent.PointerCoords()
        AXES.zip(listOf(stick, trigger, trigger)).forEach { (axis, value) -> values.setAxisValue(axis, value) }
        val source = InputDevice.SOURCE_JOYSTICK
        return MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, 1, pointers, arrayOf(values), 0, 0, 1f, 1f, deviceId, 0, source, 0)
            .also { shadowOf(it).setDevice(device(deviceId)) }
    }
}
