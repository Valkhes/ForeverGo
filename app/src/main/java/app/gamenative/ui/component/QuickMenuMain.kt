package app.gamenative.ui.component

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.ui.util.SnackbarManager
import app.gamenative.utils.LsfgVkManager
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.FrameGeneration
import app.gamenative.wow.debug.DebugMark
import app.gamenative.wow.debug.DebugTimeline
import app.gamenative.wow.touch.SessionMode
import app.gamenative.wow.touch.TouchOption
import app.gamenative.wow.touch.TouchSession
import app.gamenative.wow.touch.TouchSettings
import app.gamenative.wow.ui.components.FwIconLabel
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwSegmented
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.components.FwTile
import app.gamenative.wow.ui.components.fwFocus
import app.gamenative.wow.ui.theme.Fw
import com.winlator.container.Container
import kotlinx.coroutines.delay

private const val EXIT_CONFIRM_MS = 3_000L

/** What is used every day, on one screen. Everything else is a page away. */
@Composable
internal fun QuickMenuMain(
    nav: QuickMenuNav,
    isVisible: Boolean,
    live: LiveStats,
    performance: PerformanceQuickMenuState,
    lsfg: LsfgQuickMenuState,
    /** The engine this phone's driver turned down since the menu opened. */
    refused: FrameGenEngine?,
    container: Container?,
    hasPicture: Boolean,
    onItemSelected: (Int) -> Boolean,
) {
    val title = stringResource(R.string.quick_menu_title)
    Column(Modifier.fillMaxSize().semantics { paneTitle = title }) {
        LiveHeader(live, nav.close)

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (DebugTimeline.on) MarkProblemRow(nav.close)

            Tiles(nav, performance.hudEnabled, onItemSelected)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FpsLimitLine(nav, performance)

                if (lsfg.isAvailable) FrameGenLine(nav, lsfg, live, refused, container)
            }
        }

        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FooterButton(stringResource(R.string.fw_qm_picture), FwIcons.Picture, { nav.open(QuickMenuPage.PICTURE) }, nav.opener(QuickMenuPage.PICTURE), enabled = hasPicture)

            FooterButton(stringResource(R.string.fw_controls), FwIcons.Controller, { nav.open(QuickMenuPage.CONTROLS) }, nav.opener(QuickMenuPage.CONTROLS), enabled = TouchSession.attached)

            FooterButton(stringResource(R.string.fw_touch_more), FwIcons.More, { nav.open(QuickMenuPage.MORE) }, nav.opener(QuickMenuPage.MORE))

            ExitButton(isVisible) { if (onItemSelected(QuickMenuAction.EXIT_GAME)) nav.close() }
        }
    }
}

@Composable
private fun LiveHeader(live: LiveStats, onClose: () -> Unit) {
    val (fps, _, battery, temperature) = live
    Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val fpsText = fps?.let { liveText("$it", stringResource(R.string.fw_qm_live_fps)) }
        val temperatureText = temperature?.let { liveText("$it°", stringResource(R.string.fw_qm_live_temp)) }
        val batteryText = battery?.let { liveText(stringResource(R.string.performance_hud_percentage_value, it), stringResource(R.string.fw_qm_live_battery)) }
        val measurer = rememberTextMeasurer()
        BoxWithConstraints(Modifier.weight(1f)) {
            val texts = listOfNotNull(fpsText, temperatureText, batteryText)
            val needed = texts.sumOf { measurer.measure(it, LiveStyle, maxLines = 1).size.width } + with(LocalDensity.current) { LiveGap.roundToPx() } * (texts.size - 1)
            // The ° and the % say it too.
            val short = needed > constraints.maxWidth
            Row(horizontalArrangement = Arrangement.spacedBy(LiveGap)) {
                if (fps != null && fpsText != null) LiveValue(fpsText, stringResource(R.string.fw_qm_live_fps_spoken, fps))
                if (temperature != null && temperatureText != null) LiveValue(if (short) AnnotatedString("$temperature°") else temperatureText, stringResource(R.string.fw_qm_live_temp_spoken, temperature))
                if (battery != null && batteryText != null) LiveValue(if (short) AnnotatedString(stringResource(R.string.performance_hud_percentage_value, battery)) else batteryText, stringResource(R.string.fw_qm_live_battery_spoken, battery))
            }
        }
        QuickMenuIconButton(FwIcons.Close, stringResource(R.string.fw_close), onClose)
    }
}

private val LiveGap = 14.dp
private val LiveStyle = Fw.Heading.copy(fontSize = 14.sp, fontWeight = FontWeight(700), fontFeatureSettings = "tnum")

private fun liveText(value: String, unit: String) = buildAnnotatedString {
    append(value)
    withStyle(SpanStyle(color = Fw.Ash, fontSize = 12.sp, fontWeight = FontWeight(600))) { append(" $unit") }
}

@Composable
private fun LiveValue(text: AnnotatedString, spoken: String) = Text(
    text,
    style = LiveStyle,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
)

@Composable
private fun MarkProblemRow(onDismiss: () -> Unit) {
    val context = LocalContext.current
    FwSettingRow(
        title = stringResource(R.string.fw_qm_mark_problem),
        icon = FwIcons.Record,
        card = true,
        onClick = {
            val number = DebugMark.mark(context)
            SnackbarManager.show(number?.let { context.getString(R.string.fw_qm_problem_marked, it) } ?: context.getString(R.string.fw_qm_marks_full))
            onDismiss()
        },
    )
}

/** With a controller the button has its own switch on top of the voice button's. */
internal fun voiceOn(context: Context, pad: Boolean = TouchSession.mode == SessionMode.PAD) =
    TouchSettings.bool(context, TouchOption.MIC) && (!pad || TouchSettings.bool(context, TouchOption.PAD_VOICE))

internal fun setVoice(context: Context, on: Boolean, pad: Boolean = TouchSession.mode == SessionMode.PAD) {
    if (pad) TouchSettings.set(context, TouchOption.PAD_VOICE, on)
    if (!pad || on) TouchSettings.set(context, TouchOption.MIC, on)
    TouchSession.refresh()
}

@Composable
private fun Tiles(nav: QuickMenuNav, statsOn: Boolean, onItemSelected: (Int) -> Boolean) {
    val context = LocalContext.current
    val attached = TouchSession.attached
    var wheel by remember { mutableStateOf(TouchSettings.bool(context, TouchOption.WHEEL)) }
    var saver by remember { mutableStateOf(TouchSettings.batterySaver(context)) }
    var voice by remember { mutableStateOf(voiceOn(context)) }
    // A controller coming or going changes which switch counts.
    DisposableEffect(Unit) {
        val stop = TouchSession.listen { voice = voiceOn(context) }
        onDispose(stop)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FwTile(stringResource(R.string.keyboard), FwIcons.Keyboard, { if (onItemSelected(QuickMenuAction.KEYBOARD)) nav.close() }, nav.first.weight(1f).fillMaxHeight())

            FwTile(stringResource(R.string.fw_paste), FwIcons.Paste, { if (onItemSelected(QuickMenuAction.PASTE)) nav.close() }, Modifier.weight(1f).fillMaxHeight())

            FwTile(stringResource(R.string.fw_qm_fix_stick), FwIcons.FixStick, { TouchSession.reload(); nav.close() }, Modifier.weight(1f).fillMaxHeight(), enabled = attached)

            FwTile(stringResource(R.string.fw_qm_touch_ui), FwIcons.Touch, { TouchSession.openHub(); nav.close() }, Modifier.weight(1f).fillMaxHeight(), enabled = attached)
        }

        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FwTile(stringResource(R.string.fw_touch_wheel), FwIcons.Spellwheel, { wheel = !wheel; setSpellwheel(context, wheel) }, Modifier.weight(1f).fillMaxHeight(), on = wheel, enabled = attached)

            FwTile(stringResource(R.string.fw_qm_stats), FwIcons.Stats, { onItemSelected(QuickMenuAction.PERFORMANCE_HUD) }, Modifier.weight(1f).fillMaxHeight(), on = statsOn)

            FwTile(stringResource(R.string.fw_qm_voice), FwIcons.Mic, { voice = !voice; setVoice(context, voice) }, Modifier.weight(1f).fillMaxHeight(), on = voice, enabled = attached)

            FwTile(stringResource(R.string.fw_qm_idle_saver), FwIcons.IdleSaver, { saver = !saver; TouchSettings.setBatterySaver(context, saver) }, Modifier.weight(1f).fillMaxHeight(), on = saver)
        }
    }
}

@Composable
private fun FpsLimitLine(nav: QuickMenuNav, performance: PerformanceQuickMenuState) {
    val on = performance.fpsLimiterEnabled
    val target = performance.fpsLimiterTarget
    val choices = remember(performance.fpsLimiterMax) { fpsLimitChoices(performance.fpsLimiterMax) }
    val picked = if (on) choices.indexOf(target) else -1
    QuickMenuLine(stringResource(R.string.fw_qm_fps_limit), note = if (on && picked < 0) "$target" else null) {
        FwSegmented(
            options = listOf(stringResource(R.string.fw_off)) + choices.map { "$it" },
            selected = if (!on) 0 else if (picked < 0) -1 else picked + 1,
            onSelect = { index ->
                if (index == 0) {
                    performance.onFpsLimiterEnabledChanged(false)
                } else {
                    performance.onFpsLimiterChanged(choices[index - 1])
                    if (!on) performance.onFpsLimiterEnabledChanged(true)
                }
            },
            modifier = Modifier.weight(1f),
        )
        QuickMenuIconButton(FwIcons.Tune, stringResource(R.string.fw_qm_fps_tune), { nav.open(QuickMenuPage.FPS) }, nav.opener(QuickMenuPage.FPS), filled = true)
    }
}

@Composable
private fun FrameGenLine(nav: QuickMenuNav, lsfg: LsfgQuickMenuState, live: LiveStats, refused: FrameGenEngine?, container: Container?) {
    val context = LocalContext.current
    val waits = remember(container) { container != null && frameGenWaits(context, container) }
    val note = when {
        refused != null -> stringResource(R.string.fw_qm_frame_gen_refused, refused.label)
        waits -> stringResource(R.string.fw_qm_frame_gen_waits)
        live.frameGenStopped -> stringResource(R.string.fw_qm_frame_gen_stopped)
        else -> live.onScreen?.let { stringResource(R.string.fw_qm_on_screen, it) }
    }
    QuickMenuLine(stringResource(R.string.fw_qm_tab_lsfg), note = note) {
        MultiplierChoice(lsfg, Modifier.weight(1f))
        QuickMenuIconButton(FwIcons.Tune, stringResource(R.string.fw_qm_frame_gen_tune), { nav.open(QuickMenuPage.FRAME_GEN) }, nav.opener(QuickMenuPage.FRAME_GEN), filled = true)
    }
}

/** Whether the running game stays on another engine or backend than the picked one until its next start. */
private fun frameGenWaits(context: Context, container: Container): Boolean {
    val engine = FrameGeneration.engine(context)
    if (engine != LsfgVkManager.engine(container)) return true

    return engine == FrameGenEngine.LSFG && (pickedBackend(context, container) == LsfgVkManager.BACKEND_LEGACY) != LsfgVkManager.runsLegacy(container)
}

@Composable
private fun RowScope.ExitButton(isVisible: Boolean, onExit: () -> Unit) {
    var sure by remember(isVisible) { mutableStateOf(false) }
    LaunchedEffect(sure) {
        if (!sure) return@LaunchedEffect
        delay(EXIT_CONFIRM_MS)
        sure = false
    }
    FooterButton(
        label = stringResource(if (sure) R.string.fw_qm_exit_sure else R.string.exit_game),
        icon = FwIcons.Exit,
        onClick = { if (sure) onExit() else sure = true },
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        ink = if (sure) Fw.BrassInk else Fw.DangerText,
        line = if (sure) Fw.Danger else Fw.DangerLine,
        fill = if (sure) Fw.Danger else Color.Transparent,
    )
}

@Composable
private fun RowScope.FooterButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    ink: Color = Fw.Bone,
    line: Color = Color(0xFF2E4351),
    fill: Color = Color.Transparent,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .fillMaxHeight()
            .then(if (enabled) Modifier else Modifier.alpha(0.4f))
            .fwFocus(interaction, shape, lift = false)
            .background(fill, shape)
            .border(1.dp, line, shape)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 3.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        FwIconLabel(label, ink)
    }
}
