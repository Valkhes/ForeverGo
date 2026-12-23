package app.gamenative.wow.ui

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.PluviaApp
import app.gamenative.R
import app.gamenative.events.AndroidEvent
import app.gamenative.wow.debug.ControllerTestLog
import app.gamenative.wow.debug.InputRouting
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwGroup
import app.gamenative.wow.ui.components.FwTopBar
import app.gamenative.wow.ui.theme.Fw
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HOLD_TO_LEAVE_MS = 2_000L

/**
 * Settings, Controller test: every button press, the device it came from, and what the game would do
 * with it. Takes all button input while open, so B can be tested too; holding B (or tapping Back) leaves.
 */
@Composable
fun ControllerTestScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val leave by rememberUpdatedState(onBack)
    var sticks by remember { mutableStateOf<String?>(null) }
    var devices by remember { mutableStateOf(InputRouting.devices().map(InputRouting::describe)) }
    val presses = ControllerTestLog.presses

    DisposableEffect(Unit) {
        var holdJob: Job? = null
        val onKey: (AndroidEvent.KeyEvent) -> Boolean = { e ->
            val event = e.event
            val isLeaveKey = event.keyCode == KeyEvent.KEYCODE_BUTTON_B || event.keyCode == KeyEvent.KEYCODE_BACK
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                ControllerTestLog.add(event)
                devices = InputRouting.devices().map(InputRouting::describe)
                if (isLeaveKey) {
                    holdJob?.cancel()
                    holdJob = scope.launch {
                        delay(HOLD_TO_LEAVE_MS)
                        leave()
                    }
                }
            } else if (event.action == KeyEvent.ACTION_UP && isLeaveKey) {
                holdJob?.cancel()
            }
            true
        }
        val onMotion: (AndroidEvent.MotionEvent) -> Boolean = { e ->
            e.event?.let { sticks = describeAxes(context, it) }
            true
        }
        PluviaApp.events.on<AndroidEvent.KeyEvent, Boolean>(onKey)
        PluviaApp.events.on<AndroidEvent.MotionEvent, Boolean>(onMotion)
        onDispose {
            holdJob?.cancel()
            PluviaApp.events.off<AndroidEvent.KeyEvent, Boolean>(onKey)
            PluviaApp.events.off<AndroidEvent.MotionEvent, Boolean>(onMotion)
        }
    }

    val shareTitle = stringResource(R.string.fw_share_controller_test)
    Column(Modifier.fillMaxSize()) {
        // Without the rail the app leaves this to the screen: the line under the bar goes on behind the camera.
        val insets = WindowInsets.displayCutout.union(WindowInsets.systemBars).asPaddingValues()
        val direction = LocalLayoutDirection.current
        CompositionLocalProvider(LocalHeroBleed provides Pair(insets.calculateLeftPadding(direction), insets.calculateRightPadding(direction))) {
            FwTopBar(stringResource(R.string.fw_controller_test), onBack) {
                FwButton(stringResource(R.string.fw_clear), ControllerTestLog::clear, kind = FwButtonKind.Ghost, enabled = presses.isNotEmpty(), small = true)

                FwButton(stringResource(R.string.fw_share_results), {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, ControllerTestLog.report(devices))
                    context.startActivity(Intent.createChooser(send, shareTitle))
                }, kind = FwButtonKind.Ghost, enabled = presses.isNotEmpty(), small = true)
            }
        }

        BoxWithConstraints(Modifier.weight(1f)) {
            val beside = maxWidth >= 600.dp
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 21.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.fw_controller_test_explanation), style = Fw.Secondary)

                    Text(stringResource(R.string.fw_hold_b_to_leave), style = Fw.Data)
                }

                if (beside) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DeviceCard(devices, sticks, Modifier.weight(0.36f))

                        PressCard(presses, Modifier.weight(0.64f))
                    }
                } else {
                    DeviceCard(devices, sticks)

                    PressCard(presses)
                }
            }
        }
    }
}

private val CardRow = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)

@Composable
private fun DeviceCard(devices: List<String>, sticks: String?, modifier: Modifier = Modifier) {
    FwGroup(modifier) {
        Text(stringResource(R.string.fw_input_devices).uppercase(), style = Fw.Label, modifier = CardRow)

        devices.forEach { line ->
            val name = line.substringBeforeLast(": ")
            val kind = line.substringAfterLast(": ", "")
            Column(CardRow) {
                Text(name, style = Fw.RowTitle.copy(fontSize = 13.sp, lineHeight = 17.sp))

                if (kind.isNotEmpty()) Text(kind, style = Fw.Data)
            }
        }

        Text(sticks ?: stringResource(R.string.fw_move_a_stick_or_trigger_to_see), style = Fw.Data, modifier = CardRow)
    }
}

@Composable
private fun PressCard(presses: List<ControllerTestLog.Press>, modifier: Modifier = Modifier) {
    FwGroup(modifier) {
        PressLine {
            Text(stringResource(R.string.fw_press).uppercase(), style = Fw.Label, modifier = Modifier.weight(1.1f))
            Text(stringResource(R.string.fw_from).uppercase(), style = Fw.Label, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.fw_in_the_game).uppercase(), style = Fw.Label, modifier = Modifier.weight(1.2f))
        }

        if (presses.isEmpty()) Text(stringResource(R.string.fw_no_presses_yet), style = Fw.Secondary, modifier = CardRow)

        presses.forEach { press ->
            PressLine {
                Text(press.key, style = Fw.RowTitle.copy(fontSize = 13.sp, lineHeight = 17.sp), modifier = Modifier.weight(1.1f))
                Text(press.device, style = Fw.Data, modifier = Modifier.weight(1f))
                Text(press.result.detail, style = Fw.Data.copy(color = routeColor(press)), modifier = Modifier.weight(1.2f))
            }
        }
    }
}

@Composable
private fun PressLine(content: @Composable RowScope.() -> Unit) = Row(CardRow, horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

private fun routeColor(press: ControllerTestLog.Press): Color = when (press.result.route) {
    InputRouting.Route.CONTROLLER, InputRouting.Route.KEYBOARD -> Fw.Ok
    InputRouting.Route.GAME_MENU -> Fw.Brass
    InputRouting.Route.IGNORED -> Fw.Warn
}

private fun describeAxes(context: Context, event: MotionEvent): String {
    fun f(value: Float) = "%.2f".format(value)
    fun pair(x: Int, y: Int) = "${f(event.getAxisValue(x))}, ${f(event.getAxisValue(y))}"
    fun trigger(axis: Int, other: Int) = f(maxOf(event.getAxisValue(axis), event.getAxisValue(other)))
    return context.getString(
        R.string.fw_controller_axes,
        pair(MotionEvent.AXIS_X, MotionEvent.AXIS_Y),
        pair(MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ),
        trigger(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE),
        trigger(MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS),
        pair(MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y),
    )
}
