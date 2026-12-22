package app.gamenative.wow.ui

import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.annotation.StringRes
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.foundation.selection.selectableGroup

import app.gamenative.R
import app.gamenative.wow.touch.UiMode
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.touch.TouchSpec
import app.gamenative.wow.touch.TouchOption
import app.gamenative.wow.touch.TouchSettings
import app.gamenative.wow.input.ControllerPaddles
import app.gamenative.wow.input.KeyboardAppTyping
import app.gamenative.wow.touch.TouchLayoutStore
import app.gamenative.ui.component.UiModeLabels
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwNavRow
import app.gamenative.wow.ui.components.FwSlider
import app.gamenative.wow.ui.components.FwSwitch
import app.gamenative.wow.ui.components.LocalTips
import app.gamenative.wow.ui.components.FwPickCard
import app.gamenative.wow.ui.components.FwSettingRow
import com.winlator.inputcontrols.ControllerManager

/** Settings, Controls. */
@Composable
internal fun ControlsPane(onOpen: (SettingsPage) -> Unit) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(TouchSettings.uiMode(context)) }
    var vibration by remember { mutableStateOf(TouchSettings.bool(context, TouchOption.HAPTICS)) }
    val gestures = remember { GESTURES.count { TouchSettings.bool(context, it) } }

    SettingsHeading(stringResource(R.string.fw_set_play_with), stringResource(R.string.fw_set_play_with_tip))

    // The same UI mode as the in-game Quick Menu.
    Row(Modifier.padding(bottom = 6.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        UiMode.entries.forEach { choice ->
            FwPickCard(
                title = stringResource(UiModeLabels.getValue(choice)),
                selected = choice == mode,
                onClick = {
                    mode = choice
                    TouchSettings.setUiMode(context, choice)
                },
                modifier = Modifier.weight(1f).heightIn(min = 100.dp),
                icon = UI_MODE_ICONS.getValue(choice),
                tall = true,
            )
        }
    }

    SettingsPair(
        { FwNavRow(stringResource(R.string.fw_touch_controls), { onOpen(SettingsPage.TOUCH) }, tip = stringResource(R.string.fw_set_touch_controls_tip), icon = FwIcons.Layout) },
        {
            FwNavRow(
                stringResource(R.string.fw_set_gestures),
                { onOpen(SettingsPage.GESTURES) },
                value = stringResource(R.string.fw_set_gestures_on, gestures),
                tip = stringResource(R.string.fw_set_gestures_tip),
                icon = FwIcons.Touch,
            )
        },
    )

    SettingsPair(
        {
            FwNavRow(
                stringResource(R.string.fw_qm_ui_mode_pad),
                { onOpen(SettingsPage.CONTROLLER) },
                value = stringResource(if (connectedController() != null) R.string.fw_set_connected else R.string.fw_set_not_connected),
                tip = stringResource(R.string.fw_set_controller_tip),
                icon = FwIcons.Controller,
            )
        },
        { FwNavRow(stringResource(R.string.keyboard), { onOpen(SettingsPage.KEYBOARD) }, tip = stringResource(R.string.fw_set_keyboard_tip), icon = FwIcons.Keyboard) },
    )

    MicrophoneSection {
        SettingsSwitchCard(
            stringResource(R.string.fw_set_vibration),
            vibration,
            {
                vibration = it
                TouchSettings.set(context, TouchOption.HAPTICS, it)
            },
            tip = stringResource(R.string.fw_set_vibration_tip),
            icon = FwIcons.Vibration,
        )
    }
}

private val UI_MODE_ICONS = mapOf(UiMode.AUTO to FwIcons.Auto, UiMode.TOUCH to FwIcons.Touch, UiMode.PAD to FwIcons.Controller, UiMode.DESKTOP to FwIcons.Desktop)

/** The first connected controller's name, kept up to date while it's shown. */
@Composable
private fun connectedController(): String? {
    val manager = remember { ControllerManager.getInstance() }
    var name by remember { mutableStateOf(manager.detectedDevices.firstOrNull()?.name) }
    DisposableEffect(manager) {
        val listener = ControllerManager.OnSlotsChangedListener { name = manager.detectedDevices.firstOrNull()?.name }
        manager.addOnSlotsChangedListener(listener)
        onDispose { manager.removeOnSlotsChangedListener(listener) }
    }
    return name
}

private val GESTURES = listOf(TouchOption.TWO_FINGER_TURN, TouchOption.KB_SWIPE, TouchOption.STICK_AUTORUN)

/** Settings, Controls, Gestures: the same saved options as in Touch controls, with a drawing of each. */
@Composable
internal fun GesturesPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val on = remember { mutableStateMapOf<TouchOption, Boolean>().apply { GESTURES.forEach { put(it, TouchSettings.bool(context, it)) } } }
    val card: @Composable (TouchOption, Int, Int, @Composable () -> Unit) -> Unit = { option, title, tip, art ->
        SettingsSwitchCard(
            stringResource(title),
            on[option] == true,
            {
                on[option] = it
                TouchSettings.set(context, option, it)
            },
            Modifier.fillMaxWidth().heightIn(min = 148.dp),
            tip = stringResource(tip),
            art = art,
        )
    }
    SettingsPageHeader(stringResource(R.string.fw_set_gestures), onBack) {
        if (LocalTips.current) Text(stringResource(R.string.fw_set_gestures_when), style = Fw.Data)
    }

    SettingsPair(
        { card(TouchOption.TWO_FINGER_TURN, R.string.fw_set_turn, R.string.fw_set_turn_tip) { GestureArt(Modifier.fillMaxWidth()) { drawTurn() } } },
        { card(TouchOption.STICK_AUTORUN, R.string.fw_set_auto_run, R.string.fw_set_auto_run_tip) { GestureArt(Modifier.fillMaxWidth()) { drawAutoRun() } } },
    )

    card(TouchOption.KB_SWIPE, R.string.fw_set_tap, R.string.fw_set_tap_tip) {
        Row {
            FingerTap(R.string.fw_set_tap_three, THREE_FINGERS, Modifier.weight(1f))

            FingerTap(R.string.fw_set_tap_four, FOUR_FINGERS, Modifier.weight(1f))
        }
    }
}

@Composable
private fun FingerTap(@StringRes label: Int, fingers: List<Offset>, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        GestureArt { drawTap(fingers) }

        Text(stringResource(label), style = Fw.Data, textAlign = TextAlign.Center)
    }
}

/** A drawing on the board's 184 by 88 grid. */
@Composable
private fun GestureArt(modifier: Modifier = Modifier, draw: DrawScope.() -> Unit) {
    Box(modifier.padding(top = 8.dp), contentAlignment = Alignment.Center) { Canvas(Modifier.size(184.dp, 88.dp)) { scale(density, Offset.Zero, draw) } }
}

private val THREE_FINGERS = listOf(Offset(64f, 44f), Offset(92f, 38f), Offset(120f, 44f))
private val FOUR_FINGERS = listOf(Offset(50f, 44f), Offset(78f, 38f), Offset(106f, 38f), Offset(134f, 44f))
private val ART_LINE = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val TURN_ARROWS = addPathNodes("M52 44H26m8-8-8 8 8 8M132 44h26m-8-8 8 8-8 8M92 26V10m-6 6 6-6 6 6M92 62v16m-6-6 6 6 6-6").toPath()
private val AUTO_RUN_ARROW = addPathNodes("M130 40V14m-8 8 8-8 8 8").toPath()

private fun DrawScope.drawTurn() {
    drawPath(TURN_ARROWS, SettingsGlow, style = ART_LINE)
    drawCircle(Fw.Brass, 10f, Offset(78f, 44f))
    drawCircle(Fw.Brass, 10f, Offset(106f, 44f))
}

private fun DrawScope.drawTap(fingers: List<Offset>) = fingers.forEach {
    drawCircle(Fw.Brass, 10f, it)
    drawCircle(Fw.Brass, 15f, it, alpha = 0.5f, style = Stroke(2f))
}

private fun DrawScope.drawAutoRun() {
    drawCircle(Fw.SwitchOff, 34f, Offset(92f, 50f), style = Stroke(3f))
    drawCircle(Fw.Brass, 15f, Offset(92f, 26f))
    drawPath(AUTO_RUN_ARROW, SettingsGlow, style = ART_LINE)
}

/** Settings, Controls, Controller: the test, and back paddles on a handheld that copy a pad button (#102). */
@Composable
internal fun ControllerPage(onOpenControllerTest: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var left by remember { mutableStateOf(ControllerPaddles.get(context, false)) }
    var right by remember { mutableStateOf(ControllerPaddles.get(context, true)) }
    val choices = ControllerPaddles.CHOICES
    // Same order as CHOICES.
    val labels = listOf(stringResource(R.string.fw_paddle_off), "A", "B", "X", "Y", "LB", "RB", "L3", "R3", "View", "Menu")
    fun cycle(rightPaddle: Boolean, current: Int): Int {
        val next = choices[(choices.indexOf(current) + 1) % choices.size]
        ControllerPaddles.set(context, rightPaddle, next)
        return next
    }
    val paddle: @Composable (Int, Int, () -> Unit) -> Unit = { title, button, onClick ->
        FwSettingRow(stringResource(title), onClick = onClick, tip = stringResource(R.string.fw_set_paddle_tip), card = true) {
            Text(labels[choices.indexOf(button).coerceAtLeast(0)], style = Fw.Data.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight(600)))
        }
    }
    SettingsPageHeader(stringResource(R.string.fw_qm_ui_mode_pad), onBack) {
        connectedController()?.let { Text(it, style = Fw.Data, modifier = Modifier.widthIn(max = 240.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }

    FwNavRow(stringResource(R.string.fw_set_test_controller), onOpenControllerTest, tip = stringResource(R.string.fw_set_test_controller_hint), icon = FwIcons.Controller)

    SettingsHeading(stringResource(R.string.fw_paddles))

    SettingsPair(
        { paddle(R.string.fw_paddle_left, left) { left = cycle(false, left) } },
        { paddle(R.string.fw_paddle_right, right) { right = cycle(true, right) } },
    )

    SettingsNote(stringResource(R.string.fw_paddles_explanation))
}

/** Settings, Controls, Keyboard: type Korean, Japanese or Chinese on a Bluetooth or USB keyboard (#101). */
@Composable
internal fun KeyboardPage(onBack: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(KeyboardAppTyping.isEnabled(context)) }
    SettingsPageHeader(stringResource(R.string.keyboard), onBack)

    SettingsHeading(stringResource(R.string.fw_physical_keyboard))

    SettingsSwitchCard(
        stringResource(R.string.fw_physical_keyboard_through_keyboard_app),
        enabled,
        {
            KeyboardAppTyping.setEnabled(context, it)
            enabled = it
        },
        icon = FwIcons.Keyboard,
    )

    SettingsNote(stringResource(R.string.fw_physical_keyboard_through_keyboard_app_explanation))
}

private class TouchRow(val option: TouchOption, @StringRes val label: Int, val parent: TouchOption? = null)

private val APP_TOUCH_ROWS = listOf(
    TouchRow(TouchOption.STICK, R.string.fw_touch_stick),
    TouchRow(TouchOption.STICK_AUTORUN, R.string.fw_touch_stick_autorun, TouchOption.STICK),
    TouchRow(TouchOption.STICK_LOCK, R.string.fw_touch_stick_lock, TouchOption.STICK),
    TouchRow(TouchOption.KEY_BUTTONS, R.string.fw_touch_key_buttons),
    TouchRow(TouchOption.MOD_LATCH, R.string.fw_touch_mod_latch),
    TouchRow(TouchOption.MIC, R.string.fw_touch_mic),
    TouchRow(TouchOption.TWO_FINGER_TURN, R.string.fw_touch_two_finger_turn),
    TouchRow(TouchOption.KB_SWIPE, R.string.fw_touch_kb_swipe),
    TouchRow(TouchOption.HAPTICS, R.string.fw_touch_haptics),
    TouchRow(TouchOption.PAD_HANDOFF, R.string.fw_touch_pad_handoff),
)

private val TOUCH_PARENTS = APP_TOUCH_ROWS.associate { it.option to it.parent }

@Composable
internal fun TouchControlsPage(onClose: () -> Unit) {
    val context = LocalContext.current
    val values = remember { mutableStateMapOf<TouchOption, Boolean>().apply { (APP_TOUCH_ROWS.map { it.option } + TouchOption.ADDON_UI).forEach { put(it, TouchSettings.bool(context, it)) } } }
    fun on(option: TouchOption) = values[option] == true
    fun active(option: TouchOption): Boolean = TOUCH_PARENTS[option]?.let { on(it) && active(it) } ?: true
    fun change(option: TouchOption, value: Boolean) {
        TouchSettings.set(context, option, value)
        values[option] = value
    }
    val addonOn = on(TouchOption.ADDON_UI)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SettingsBackButton(onClose)
            Text(
                stringResource(R.string.fw_touch_controls),
                style = Fw.Title.copy(fontSize = 18.sp),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(stringResource(R.string.fw_settings_controls_path), style = Fw.Data, modifier = Modifier.padding(end = 12.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Fw.Rule))
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.fw_touch_controls_hint), style = Fw.Secondary)
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Fw.Selected, Fw.CardShape)
                    .border(1.dp, Fw.SelectedLine, Fw.CardShape)
                    .padding(horizontal = 12.dp),
            ) {
                FwSettingRow(
                    title = stringResource(R.string.fw_set_touch_ui),
                    subtitle = stringResource(R.string.fw_touch_change_in_game),
                    onClick = { change(TouchOption.ADDON_UI, !addonOn) },
                ) {
                    FwSwitch(addonOn, { change(TouchOption.ADDON_UI, it) }, enabled = true)
                }
            }
            TouchGroupCard(R.string.fw_touch_group_overlay, APP_TOUCH_ROWS, { on(it) }, { active(it) }, { option, value -> change(option, value) })
        }
    }
}

@Composable
private fun TouchGroupCard(
    title: Int,
    rows: List<TouchRow>,
    valueOf: (TouchOption) -> Boolean,
    active: (TouchOption) -> Boolean,
    onChange: (TouchOption, Boolean) -> Unit,
) {
    Column(TouchCard) {
        Text(stringResource(title).uppercase(), style = Fw.Label, modifier = Modifier.padding(vertical = 4.dp))
        rows.forEach { row ->
            val option = row.option
            TouchSettingLine(row, valueOf(option), active(option)) { onChange(option, it) }
            if (option == TouchOption.STICK) {
                TouchScaleRow(R.string.fw_touch_stick_size, listOf("stick"), active(option))
                StickDeadzoneRow(active(option))
            }
            if (option == TouchOption.KEY_BUTTONS) TouchScaleRow(R.string.fw_touch_key_size, TouchLayoutStore.KEY_IDS, active(option))
        }
    }
}

private val TouchCard = Modifier
    .fillMaxWidth()
    .background(Color(0xFF132029), Fw.CardShape)
    .border(1.dp, Color(0xFF1C2B36), Fw.CardShape)
    .padding(horizontal = 12.dp, vertical = 6.dp)

private fun touchDepth(option: TouchOption): Int {
    var depth = 0
    var parent = TOUCH_PARENTS[option]
    while (parent != null) {
        depth++
        parent = TOUCH_PARENTS[parent]
    }
    return depth
}

/** Depth 1 starts 10dp in. Depth 2+ starts at 12dp per level, so a grandchild is 24dp. */
@Composable
private fun TouchIndent(depth: Int, active: Boolean, content: @Composable () -> Unit) {
    val dim = if (active) Modifier else Modifier.alpha(0.4f)
    if (depth <= 0) {
        Box(dim.fillMaxWidth()) { content() }
        return
    }
    val lead = if (depth >= 2) (12 * depth).dp else 10.dp
    Box(
        dim
            .fillMaxWidth()
            .drawBehind {
                val x = lead.toPx()
                val w = 2.dp.toPx()
                drawRect(color = Fw.Rule, topLeft = Offset(x, 0f), size = Size(w, size.height))
            }
            .padding(start = lead + 2.dp + 12.dp),
    ) { content() }
}

@Composable
private fun TouchSettingLine(row: TouchRow, value: Boolean, active: Boolean, onChange: (Boolean) -> Unit) {
    TouchIndent(touchDepth(row.option), active) {
        // Dimmed rows stay clickable. FwSettingRow.enabled would swallow the click.
        FwSettingRow(title = stringResource(row.label), onClick = { onChange(!value) }) {
            FwSwitch(value, onChange, enabled = true)
        }
    }
}

/** Size of an Android-owned control, kept in the touch layout. Several ids share one row (both key buttons). */
@Composable
private fun TouchScaleRow(@StringRes label: Int, ids: List<String>, enabled: Boolean) {
    val context = LocalContext.current
    var scale by remember { mutableStateOf(TouchLayoutStore.scaleOf(context, ids.first())) }
    val range = TouchLayoutStore.scaleRange(ids.first())
    fun apply(raw: Float) {
        val next = ((raw.coerceIn(range.start, range.endInclusive) * 20).roundToInt() / 20f).coerceIn(range.start, range.endInclusive)
        if (next == scale) return
        scale = next
        ids.forEach { TouchLayoutStore.setScale(context, it, next) }
    }
    FwSettingRow(title = stringResource(label), modifier = if (enabled) Modifier else Modifier.alpha(0.4f)) {
        FwSlider(
            value = scale,
            range = range,
            step = 0.05f,
            onChange = { apply(it) },
            valueLabel = "%.2f×".format(Locale.US, scale),
            modifier = Modifier.width(200.dp),
        )
    }
}

/** Stick dead zone in whole percent; the overlay reads it when the game starts. */
@Composable
private fun StickDeadzoneRow(enabled: Boolean) {
    val context = LocalContext.current
    var percent by remember { mutableStateOf((TouchSettings.stickDeadzone(context) * 100).roundToInt()) }
    FwSettingRow(title = stringResource(R.string.fw_touch_stick_deadzone), modifier = if (enabled) Modifier else Modifier.alpha(0.4f)) {
        FwSlider(
            value = percent.toFloat(),
            range = 0f..TouchSpec.STICK_DEADZONE_MAX * 100,
            step = 1f,
            onChange = { raw ->
                val next = raw.roundToInt()
                if (next == percent) return@FwSlider
                percent = next
                TouchSettings.setStickDeadzone(context, next / 100f)
            },
            valueLabel = "$percent%",
            modifier = Modifier.width(200.dp),
        )
    }
}
