package app.gamenative.wow.debug

import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.winlator.inputcontrols.ExternalController
import com.winlator.xserver.Keyboard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Where a button press goes once the game is running. Mirrors the in-game key path (XServerScreen's
 * key handler, then MainActivity): controllers first, then the keyboard, then Back opens the game menu.
 */
object InputRouting {
    enum class Route { CONTROLLER, KEYBOARD, GAME_MENU, IGNORED }

    data class Result(val route: Route, val detail: String)

    private val CONTROLLER_BUTTONS = mapOf(
        KeyEvent.KEYCODE_BUTTON_A to "A",
        KeyEvent.KEYCODE_BUTTON_B to "B",
        KeyEvent.KEYCODE_BUTTON_X to "X",
        KeyEvent.KEYCODE_BUTTON_Y to "Y",
        KeyEvent.KEYCODE_BUTTON_L1 to "L1",
        KeyEvent.KEYCODE_BUTTON_R1 to "R1",
        KeyEvent.KEYCODE_BUTTON_L2 to "L2",
        KeyEvent.KEYCODE_BUTTON_R2 to "R2",
        KeyEvent.KEYCODE_BUTTON_THUMBL to "L3",
        KeyEvent.KEYCODE_BUTTON_THUMBR to "R3",
        KeyEvent.KEYCODE_BUTTON_START to "Start",
        KeyEvent.KEYCODE_BUTTON_SELECT to "Select",
        KeyEvent.KEYCODE_DPAD_UP to "D-pad up",
        KeyEvent.KEYCODE_DPAD_DOWN to "D-pad down",
        KeyEvent.KEYCODE_DPAD_LEFT to "D-pad left",
        KeyEvent.KEYCODE_DPAD_RIGHT to "D-pad right",
    )

    fun route(isController: Boolean, isKeyboard: Boolean, keyCode: Int, hasKeyMapping: (Int) -> Boolean = Keyboard::hasKeyMapping): Result {
        if (isController) CONTROLLER_BUTTONS[keyCode]?.let { return Result(Route.CONTROLLER, "the controller's $it button") }
        if (isKeyboard && hasKeyMapping(keyCode)) return Result(Route.KEYBOARD, "a keyboard key")
        if (keyCode == KeyEvent.KEYCODE_BACK) return Result(Route.GAME_MENU, "opens the in-game menu")
        return Result(Route.IGNORED, "nothing. This press doesn't reach the game.")
    }

    fun route(device: InputDevice?, keyCode: Int): Result =
        route(ExternalController.isGameController(device), Keyboard.isKeyboardDevice(device), keyCode)

    enum class Kind(val label: String) { CONTROLLER("controller"), KEYBOARD("keyboard"), VIRTUAL("virtual"), EXTERNAL("external"), UNUSED("not used by the game") }

    fun kinds(device: InputDevice) = buildList {
        if (ExternalController.isGameController(device)) add(Kind.CONTROLLER)
        if (Keyboard.isKeyboardDevice(device)) add(Kind.KEYBOARD)
        if (device.isVirtual) add(Kind.VIRTUAL)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && device.isExternal) add(Kind.EXTERNAL)
    }.ifEmpty { listOf(Kind.UNUSED) }

    fun title(device: InputDevice) = "%s (id ${device.id}, %04x:%04x, sources 0x%x)".format(device.name, device.vendorId, device.productId, device.sources)

    /** One line per input device, for the debug report. */
    fun describe(device: InputDevice) = "${title(device)}: ${kinds(device).joinToString(", ") { it.label }}"

    fun devices(): List<InputDevice> = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }

    const val LOG_LINES = 60
    private val lines = ArrayDeque<String>()
    private val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    /** What the touch controls sent the game, newest last, for Copy diagnostics. Discrete actions only, never stick or cursor moves. */
    @Synchronized
    fun log(line: String) {
        DebugParts.input.log { line }
        lines.addLast("${time.format(Date())} $line")
        while (lines.size > LOG_LINES) lines.removeFirst()
    }

    @Synchronized
    fun recent() = lines.toList()

    private const val STICK_OUT = 0.5f
    private var sticksOut = emptySet<String>()

    /** Every finger as it reaches the app, before anything takes it. Not its moves: the gestures log what they made of them. */
    fun onTouch(event: MotionEvent) = DebugParts.input.log {
        val what = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> "down"
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> "up"
            MotionEvent.ACTION_CANCEL -> "cancelled by Android"
            else -> return
        }
        val index = event.actionIndex
        val tool = if (event.getToolType(index) == MotionEvent.TOOL_TYPE_MOUSE) "mouse" else "finger"
        "$tool ${event.getPointerId(index)} $what at ${event.getX(index).toInt()},${event.getY(index).toInt()}, ${event.eventTime - event.downTime} ms after the first"
    }

    /** A key that writes a character is only "a key": it can be part of a password or a chat line. */
    fun onKey(event: KeyEvent) = DebugParts.input.log {
        if (event.repeatCount > 0) return
        "${keyName(event.keyCode, event.isPrintingKey || event.keyCode == KeyEvent.KEYCODE_UNKNOWN)} ${if (event.action == KeyEvent.ACTION_DOWN) "down" else "up"}, goes to ${route(event.device, event.keyCode).route}"
    }

    internal fun keyName(code: Int, writes: Boolean) = when {
        writes || code == KeyEvent.KEYCODE_SPACE || code == KeyEvent.KEYCODE_DEL -> "a key"
        else -> CONTROLLER_BUTTONS[code] ?: KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
    }

    /** Sticks and triggers, when they leave or come back to the middle. */
    fun onMotion(event: MotionEvent) {
        if (!DebugTimeline.on || event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return

        val now = AXES.filter { (_, axes) -> axes.any { abs(event.getAxisValue(it)) > STICK_OUT } }.keys
        (now - sticksOut).forEach { name -> DebugParts.input.log { "$name pushed" } }
        (sticksOut - now).forEach { name -> DebugParts.input.log { "$name back" } }
        sticksOut = now
    }

    private val AXES = mapOf(
        "left stick" to listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y), "right stick" to listOf(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ),
        "D-pad" to listOf(MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y),
        "left trigger" to listOf(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE), "right trigger" to listOf(MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS),
    )
}
