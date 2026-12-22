package app.gamenative.wow.ui

import java.util.Locale
import kotlin.math.roundToInt
import android.content.Context
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.annotation.StringRes
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable

import app.gamenative.R
import app.gamenative.wow.input.ControllerPaddles
import app.gamenative.wow.input.KeyboardAppTyping
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.touch.TouchSide
import app.gamenative.wow.touch.TouchOption
import app.gamenative.ui.component.UiModeLabels
import app.gamenative.wow.touch.UiMode
import app.gamenative.wow.touch.TouchSettings
import app.gamenative.wow.touch.TouchSpec
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.wow.touch.TouchLayoutStore
import app.gamenative.wow.ui.components.FwSlider
import app.gamenative.wow.ui.components.FwSwitch
import app.gamenative.wow.ui.components.FwSegmented
import app.gamenative.wow.ui.components.FwSettingRow

/** Settings, Physical keyboard: type Korean, Japanese or Chinese on a Bluetooth or USB keyboard (#101). */
@Composable
internal fun PhysicalKeyboardSection() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(KeyboardAppTyping.isEnabled(context)) }
    FwSection(stringResource(R.string.fw_physical_keyboard)) {
        Text(stringResource(R.string.fw_physical_keyboard_through_keyboard_app), style = Fw.Text)
        Text(stringResource(R.string.fw_physical_keyboard_through_keyboard_app_explanation), style = Fw.Secondary)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(true to stringResource(R.string.fw_on), false to stringResource(R.string.fw_off)).forEach { (value, label) ->
                FwRow(selected = enabled == value, onClick = {
                    KeyboardAppTyping.setEnabled(context, value)
                    enabled = value
                }) {
                    Text(label, style = Fw.Text, modifier = Modifier.weight(1f))
                    if (enabled == value) Text(stringResource(R.string.fw_selected), style = Fw.Data.copy(color = Fw.Brass))
                }
            }
        }
    }
}

/** Settings, Controls: back paddles on a handheld copy a pad button (#102). */
@Composable
internal fun PaddlesSection() {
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
    FwSection(stringResource(R.string.fw_paddles)) {
        Text(stringResource(R.string.fw_paddles_explanation), style = Fw.Secondary)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FwRow(selected = false, onClick = { left = cycle(false, left) }) {
                Text(stringResource(R.string.fw_paddle_left), style = Fw.Text, modifier = Modifier.weight(1f))
                Text(labels[choices.indexOf(left).coerceAtLeast(0)], style = Fw.Data)
            }
            FwRow(selected = false, onClick = { right = cycle(true, right) }) {
                Text(stringResource(R.string.fw_paddle_right), style = Fw.Text, modifier = Modifier.weight(1f))
                Text(labels[choices.indexOf(right).coerceAtLeast(0)], style = Fw.Data)
            }
        }
    }
}

/** Settings, Controls: the same UI mode as the in-game quick menu. */
@Composable
internal fun ControlsSection() {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(TouchSettings.uiMode(context)) }
    FwSection(stringResource(R.string.fw_controls)) {
        Text(stringResource(R.string.fw_controls_hint), style = Fw.Secondary)
        FwSegmented(
            options = UiMode.entries.map { stringResource(UiModeLabels.getValue(it)) },
            selected = UiMode.entries.indexOf(mode),
            onSelect = { index -> mode = UiMode.entries[index].also { TouchSettings.setUiMode(context, it) } },
            modifier = Modifier.fillMaxWidth(),
        )
    }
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

// Owned or shared by the in-game hub: listed read-only, with the value the app read back from the game.
private val ADDON_TOUCH_ROWS = listOf(
    TouchRow(TouchOption.WHEEL, R.string.fw_touch_wheel),
    TouchRow(TouchOption.WHEEL_FOLD, R.string.fw_touch_wheel_fold, TouchOption.WHEEL),
    TouchRow(TouchOption.WHEEL_ROW3_HIDE, R.string.fw_touch_wheel_row3_hide, TouchOption.WHEEL),
    TouchRow(TouchOption.WHEEL_EMPTY_FADE, R.string.fw_touch_wheel_empty_fade, TouchOption.WHEEL),
    TouchRow(TouchOption.QUICK_BUTTONS, R.string.fw_touch_quick_buttons),
    TouchRow(TouchOption.PET_CLUSTER, R.string.fw_touch_pet_cluster),
    TouchRow(TouchOption.CAST_ON_DOWN, R.string.fw_touch_cast_on_down),
    TouchRow(TouchOption.DOCK_LEFT, R.string.fw_touch_dock_left),
    TouchRow(TouchOption.ONE_WINDOW, R.string.fw_touch_one_window, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WINDOW_SCALE, R.string.fw_touch_window_scale, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.DIM, R.string.fw_touch_dim, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.DIM_ALPHA, R.string.fw_touch_dim_alpha, TouchOption.DIM),
    TouchRow(TouchOption.BIG_CLOSE, R.string.fw_touch_big_close, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WIN_CHARACTER, R.string.fw_touch_win_character, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WIN_SPELLS, R.string.fw_touch_win_spells, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WIN_MAP, R.string.fw_touch_win_map, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WIN_SOCIAL, R.string.fw_touch_win_social, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WIN_GROUP, R.string.fw_touch_win_group, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WIN_COLLECTIONS, R.string.fw_touch_win_collections, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WIN_NPC, R.string.fw_touch_win_npc, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WIN_BANK, R.string.fw_touch_win_bank, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WIN_MENUS, R.string.fw_touch_win_menus, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WIN_OTHER, R.string.fw_touch_win_other, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.WIN_SIDE_FIT, R.string.fw_touch_win_side_fit, TouchOption.DOCK_LEFT),
    TouchRow(TouchOption.ITEM_MENU, R.string.fw_touch_item_menu),
    TouchRow(TouchOption.BAGS, R.string.fw_touch_bags),
    TouchRow(TouchOption.COMBINED_BAGS, R.string.fw_touch_combined_bags, TouchOption.BAGS),
    TouchRow(TouchOption.BAG_SCALE, R.string.fw_touch_bag_scale, TouchOption.BAGS),
    TouchRow(TouchOption.HUD, R.string.fw_touch_hud),
    TouchRow(TouchOption.HUD_TRACKER, R.string.fw_touch_hud_tracker, TouchOption.HUD),
    TouchRow(TouchOption.QUEST_BOX, R.string.fw_touch_quest_box, TouchOption.HUD_TRACKER),
    TouchRow(TouchOption.HUD_MINIMAP, R.string.fw_touch_hud_minimap, TouchOption.HUD),
    TouchRow(TouchOption.HUD_BUFFS, R.string.fw_touch_hud_buffs, TouchOption.HUD),
    TouchRow(TouchOption.HUD_CHAT, R.string.fw_touch_hud_chat, TouchOption.HUD),
    TouchRow(TouchOption.HUD_MICRO_MENU, R.string.fw_touch_hud_micro_menu, TouchOption.HUD),
    TouchRow(TouchOption.HUD_HIDE_BARS, R.string.fw_touch_hud_hide_bars),
    TouchRow(TouchOption.HUD_UNIT_FRAMES, R.string.fw_touch_hud_unit_frames),
    TouchRow(TouchOption.CHAT_PREVIEW, R.string.fw_touch_chat_preview),
    TouchRow(TouchOption.CHAT_PREVIEW_LINES, R.string.fw_touch_chat_preview_lines, TouchOption.CHAT_PREVIEW),
    TouchRow(TouchOption.TOUCH_STYLE, R.string.fw_touch_touch_style),
    TouchRow(TouchOption.PAD_STYLE, R.string.fw_touch_pad_style),
    TouchRow(TouchOption.FEEL_TARGETING, R.string.fw_touch_feel_targeting),
    TouchRow(TouchOption.FEEL_CAMERA, R.string.fw_touch_feel_camera),
    TouchRow(TouchOption.AUTO_LOOT, R.string.fw_touch_auto_loot),
    TouchRow(TouchOption.BIG_NAMEPLATES, R.string.fw_touch_big_nameplates),
    TouchRow(TouchOption.HIDE_TUTORIALS, R.string.fw_touch_hide_tutorials),
    TouchRow(TouchOption.BEACON, R.string.fw_touch_beacon),
)

private val TOUCH_PARENTS = (APP_TOUCH_ROWS + ADDON_TOUCH_ROWS).associate { it.option to it.parent }

@Composable
internal fun TouchControlsPage(onClose: () -> Unit) {
    val context = LocalContext.current
    val values = remember { mutableStateMapOf<TouchOption, Any>().apply { TouchOption.entries.forEach { put(it, readTouch(context, it)) } } }
    fun on(option: TouchOption) = values[option] == true
    fun active(option: TouchOption): Boolean = (option.side == TouchSide.OVERLAY || on(TouchOption.ADDON_UI)) && (TOUCH_PARENTS[option]?.let { on(it) && active(it) } ?: true)
    fun change(option: TouchOption, value: Any) {
        TouchSettings.set(context, option, value)
        values[option] = value
    }
    fun valueOf(option: TouchOption) = values.getValue(option)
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
                    title = stringResource(R.string.fw_touch_addon_ui),
                    onClick = { change(TouchOption.ADDON_UI, !addonOn) },
                ) {
                    FwSwitch(addonOn, { change(TouchOption.ADDON_UI, it) }, enabled = true)
                }
            }
            TouchGroupCard(R.string.fw_touch_group_overlay, APP_TOUCH_ROWS, { valueOf(it) }, { active(it) }, { option, value -> change(option, value) })
            AddonSettingsAccordion(ADDON_TOUCH_ROWS, { valueOf(it) }, { active(it) })
        }
    }
}

@Composable
private fun TouchGroupCard(
    title: Int,
    rows: List<TouchRow>,
    valueOf: (TouchOption) -> Any,
    active: (TouchOption) -> Boolean,
    onChange: (TouchOption, Any) -> Unit,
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

@Composable
private fun AddonSettingsAccordion(rows: List<TouchRow>, valueOf: (TouchOption) -> Any, active: (TouchOption) -> Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(TouchCard) {
        FwSettingRow(title = stringResource(R.string.fw_touch_addon_settings), subtitle = stringResource(R.string.fw_touch_change_in_game), onClick = { open = !open }) {
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = Fw.Ash)
        }
        if (open) rows.forEach { row -> TouchSettingLine(row, valueOf(row.option), active(row.option)) {} }
    }
}

private val TouchCard = Modifier
    .fillMaxWidth()
    .background(Color(0xFF132029), Fw.CardShape)
    .border(1.dp, Color(0xFF1C2B36), Fw.CardShape)
    .padding(horizontal = 12.dp, vertical = 6.dp)

private fun readTouch(context: Context, option: TouchOption): Any = if (option.default is Boolean) TouchSettings.bool(context, option) else TouchSettings.float(context, option)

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
private fun TouchSettingLine(row: TouchRow, value: Any, active: Boolean, onChange: (Any) -> Unit) {
    TouchIndent(touchDepth(row.option), active) {
        // The in-game hub owns or shares these; the no-op click only lets a controller's focus walk the list.
        if (row.option.side == TouchSide.ADDON) {
            val shown = if (value is Boolean) stringResource(if (value) R.string.fw_on else R.string.fw_off) else touchSliderLabel(row.option, value as Float)
            FwSettingRow(title = stringResource(row.label), onClick = {}) { Text(shown, style = Fw.Data) }
        } else if (value is Boolean) {
            // Dimmed rows stay clickable. FwSettingRow.enabled would swallow the click.
            FwSettingRow(title = stringResource(row.label), onClick = { onChange(!value) }) {
                FwSwitch(value, { onChange(it) }, enabled = true)
            }
        } else {
            val option = row.option
            val number = value as Float
            FwSettingRow(title = stringResource(row.label)) {
                FwSlider(
                    value = number,
                    range = option.min..option.max,
                    step = option.step,
                    onChange = { raw ->
                        val next = snapStep(raw, option.min, option.max, option.step)
                        if (next != number) onChange(next)
                    },
                    valueLabel = touchSliderLabel(option, number),
                    modifier = Modifier.width(200.dp),
                )
            }
        }
    }
}

private fun snapStep(raw: Float, min: Float, max: Float, step: Float): Float {
    val clamped = raw.coerceIn(min, max)
    if (step <= 0f) return clamped
    return ((clamped / step).roundToInt() * step).coerceIn(min, max)
}

private fun touchSliderLabel(option: TouchOption, value: Float): String = when (option) {
    TouchOption.BAG_SCALE -> "%.2f×".format(Locale.US, value)
    TouchOption.WINDOW_SCALE, TouchOption.DIM_ALPHA -> "${(value * 100).roundToInt()}%"
    TouchOption.CHAT_PREVIEW_LINES -> "${value.roundToInt()}"
    else -> if (option.step >= 1f) "${value.roundToInt()}" else "%.2f".format(Locale.US, value)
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
