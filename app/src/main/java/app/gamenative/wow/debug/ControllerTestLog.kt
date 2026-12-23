package app.gamenative.wow.debug

import android.view.KeyEvent
import androidx.compose.runtime.mutableStateListOf

/** The controller test's presses, newest first. Kept for the session so a debug report can include them. */
object ControllerTestLog {
    private const val MAX_PRESSES = 40

    data class Press(val keyCode: Int, val scanCode: Int, val deviceId: Int, val deviceName: String?, val result: InputRouting.Result) {
        val keyName: String get() = KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
    }

    val presses = mutableStateListOf<Press>()

    fun add(event: KeyEvent) {
        presses.add(0, Press(event.keyCode, event.scanCode, event.deviceId, event.device?.name, InputRouting.route(event.device, event.keyCode)))
        while (presses.size > MAX_PRESSES) presses.removeAt(presses.lastIndex)
    }

    fun clear() = presses.clear()

    fun report(devices: List<String>): String = buildString {
        appendLine("Controller test")
        presses.forEach {
            appendLine("${it.keyName} (scan code ${it.scanCode}) from ${it.deviceName ?: "an unknown device"} (id ${it.deviceId}): ${it.result.route}, ${it.result.detail}")
        }
        appendLine()
        appendLine("Input devices")
        devices.forEach { appendLine(it) }
    }
}
