package app.gamenative.ui.component

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.PluviaApp
import app.gamenative.R
import app.gamenative.ui.data.PerformanceHudConfig
import app.gamenative.ui.data.PerformanceHudSize
import app.gamenative.ui.screen.wow.WoWLauncherState
import app.gamenative.utils.LsfgQuickMenuHelper
import app.gamenative.utils.LsfgVkManager
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.FrameGenReport
import app.gamenative.wow.FrameGeneration
import app.gamenative.wow.debug.DebugReport
import app.gamenative.wow.touch.SessionMode
import app.gamenative.wow.touch.TouchOption
import app.gamenative.wow.touch.TouchSession
import app.gamenative.wow.touch.TouchSettings
import app.gamenative.wow.touch.UiMode
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwNavRow
import app.gamenative.wow.ui.components.FwPickCard
import app.gamenative.wow.ui.components.FwSegmented
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.components.FwSlider
import app.gamenative.wow.ui.components.FwSwitch
import app.gamenative.wow.ui.components.ShrinkToFit
import app.gamenative.wow.ui.components.fwFocus
import app.gamenative.wow.ui.theme.Fw
import com.winlator.container.Container
import com.winlator.renderer.lsfg.LosslessScaling
import com.winlator.winhandler.ProcessInfo
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/** A sub-page: a header that stays, and a body that scrolls. Coming in, focus goes to the body's first control. */
@Composable
internal fun QuickMenuPageFrame(title: String, nav: QuickMenuNav, action: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().semantics { paneTitle = title }) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 4.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            QuickMenuIconButton(FwIcons.Back, stringResource(R.string.fw_back), nav.back, Modifier.focusRequester(nav.backArrow))
            Text(
                title,
                style = Fw.Title.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight(700)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 8.dp).semantics { heading() },
            )
            action()
            QuickMenuIconButton(FwIcons.Close, stringResource(R.string.fw_close), nav.close)
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp).then(nav.first),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun QuickMenuIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .size(44.dp)
            .fwFocus(interaction, shape, lift = false)
            .background(if (filled) Fw.Stone2 else Color.Transparent, shape)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Fw.Bone, modifier = Modifier.size(if (filled) 22.dp else 24.dp))
    }
}

/** A label at the start, with one short [note] under it, and its control. */
@Composable
internal fun QuickMenuLine(label: String, note: String? = null, labelWidth: Dp = 92.dp, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.width(labelWidth)) {
            BasicText(label, style = Fw.Heading.copy(fontSize = 14.sp, lineHeight = 18.sp), maxLines = if (' ' in label) 2 else 1, overflow = TextOverflow.Ellipsis, autoSize = ShrinkToFit(14.sp))
            note?.let { Text(it, style = Fw.Data.copy(lineHeight = 16.sp)) }
        }
        content()
    }
}

/** The whole row is the switch, as one control for a controller and TalkBack. */
@Composable
internal fun QuickMenuSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, subtitle: String? = null, icon: ImageVector? = null) {
    val interaction = remember { MutableInteractionSource() }
    FwSettingRow(
        title = title,
        modifier = modifier
            .fwFocus(interaction, Fw.RowShape, lift = false)
            .toggleable(value = checked, interactionSource = interaction, indication = null, role = Role.Switch, onValueChange = onChange),
        subtitle = subtitle,
        icon = icon,
        card = true,
    ) {
        FwSwitch(checked, onChange, Modifier.focusProperties { canFocus = false }.clearAndSetSemantics {})
    }
}

/** [FwSlider] says no name and speaks a percentage of its range, so TalkBack gets [label] and [valueLabel] here. */
@Composable
internal fun QuickMenuSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onChange: (Float) -> Unit,
    valueLabel: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = FwSlider(
    value = value,
    range = range,
    step = step,
    onChange = onChange,
    valueLabel = valueLabel,
    modifier = modifier.clearAndSetSemantics {
        contentDescription = label
        stateDescription = valueLabel
        progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(range), range, ((range.endInclusive - range.start) / step).roundToInt() - 1)
        if (enabled) setProgress { onChange(((it / step).roundToInt() * step).coerceIn(range)); true } else disabled()
    },
    enabled = enabled,
)

/** A row that opens what most players never need, right below it. */
@Composable
internal fun QuickMenuExpander(title: String, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val toggle = {
        open = !open
        true
    }
    FwSettingRow(
        title = title,
        modifier = Modifier.semantics { if (open) collapse(action = toggle) else expand(action = toggle) },
        onClick = { toggle() },
        icon = FwIcons.Tune,
        card = true,
    ) {
        Icon(FwIcons.Next, contentDescription = null, tint = Fw.Bone, modifier = Modifier.size(18.dp).rotate(if (open) 90f else 0f))
    }
    if (open) content()
}

@Composable
internal fun LoadingPage(nav: QuickMenuNav, title: Int) = QuickMenuPageFrame(stringResource(title), nav) {
    Text(stringResource(R.string.main_loading), style = Fw.Secondary)
}

@Composable
internal fun FpsPage(nav: QuickMenuNav, performance: PerformanceQuickMenuState, generating: Boolean) = QuickMenuPageFrame(stringResource(R.string.fw_qm_fps_limit), nav) {
    val on = performance.fpsLimiterEnabled
    val target = performance.fpsLimiterTarget
    val steps = remember(performance.fpsLimiterMax) { fpsLimiterSteps(performance.fpsLimiterMax) }
    QuickMenuSwitchRow(
        title = stringResource(R.string.performance_hud_fps_limiter),
        checked = on,
        onChange = performance.onFpsLimiterEnabledChanged,
        subtitle = if (generating) stringResource(R.string.fw_qm_fps_limit_frame_gen) else null,
    )

    val label = stringResource(R.string.performance_hud_fps_limiter_target)
    QuickMenuLine(label) {
        // Over the steps, not the numbers: the last step is the screen's own rate, which need not be a multiple of five.
        QuickMenuSlider(
            label = label,
            value = fpsLimiterCurrentIndex(steps, target).toFloat(),
            range = 0f..steps.lastIndex.toFloat(),
            step = 1f,
            onChange = { performance.onFpsLimiterChanged(steps[it.roundToInt()]) },
            valueLabel = "$target",
            modifier = Modifier.weight(1f),
            enabled = on,
        )
    }
}

/** The backend LSFG starts on next: the player's choice, or what the game has. */
internal fun pickedBackend(context: Context, container: Container?) =
    FrameGeneration.backend(context) ?: container?.let(LsfgVkManager::backend) ?: LsfgVkManager.BACKEND_NATIVE

@Composable
internal fun MultiplierChoice(lsfg: LsfgQuickMenuState, modifier: Modifier = Modifier) {
    val multipliers = listOf(0, 2, 3, 4)
    FwSegmented(
        options = multipliers.map { if (it == 0) stringResource(R.string.fw_off) else "$it×" },
        selected = multipliers.indexOf(lsfg.multiplier).coerceAtLeast(0),
        onSelect = { lsfg.onMultiplierChanged(multipliers[it]) },
        modifier = modifier,
    )
}

@Composable
internal fun FrameGenPage(nav: QuickMenuNav, lsfg: LsfgQuickMenuState, container: Container?, live: LiveStats, refused: FrameGenEngine?, onRefused: (FrameGenEngine?) -> Unit) = QuickMenuPageFrame(stringResource(R.string.fw_frame_generation), nav) {
    val context = LocalContext.current
    var engine by remember { mutableStateOf(FrameGeneration.engine(context)) }

    if (container != null) {
        FrameGenEnginePicker(
            engine = engine,
            container = container,
            onRefused = onRefused,
            onPicked = { picked ->
                LsfgQuickMenuHelper.applyEngine(context, container, picked)
                engine = picked
                lsfg.onBackendApplied()
            },
        )

        FrameGenNote(
            engine = engine,
            waits = engine != LsfgVkManager.engine(container),
            stopped = live.frameGenStopped,
            refused = refused,
        )
    }

    QuickMenuLine(stringResource(R.string.fw_qm_frames), note = live.onScreen?.let { stringResource(R.string.fw_qm_on_screen, it) }) {
        MultiplierChoice(lsfg, Modifier.weight(1f))
    }

    if (lsfg.multiplier >= 2 && engine == FrameGenEngine.LSFG) {
        MotionLine(lsfg)

        QuickMenuExpander(stringResource(R.string.fw_qm_advanced)) { LsfgAdvanced(lsfg, container) }
    }
}

/** One card per engine. LSFG is only offered with a Lossless.dll. */
@Composable
private fun FrameGenEnginePicker(engine: FrameGenEngine, container: Container, onRefused: (FrameGenEngine?) -> Unit, onPicked: (FrameGenEngine) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engines = remember { FrameGenEngine.entries.filter { it != FrameGenEngine.LSFG || FrameGeneration.hasDll(context) } }
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        engines.forEach { option ->
            FwPickCard(
                title = option.label,
                selected = engine == option,
                onClick = {
                    // Until the start has written the config, a change here could be overwritten by it.
                    if (option != engine && PluviaApp.xEnvironment != null) {
                        scope.launch {
                            // Like the start: LSFG on Adreno isn't asked about.
                            val asks = option != FrameGenEngine.LSFG || LsfgVkManager.isOtherGpu(container)
                            val works = !asks || withContext(Dispatchers.IO) { LosslessScaling.supportsFrameGeneration(context, option.id) }
                            onRefused(option.takeUnless { works })
                            if (works) onPicked(option) else FrameGenReport.note("refused engine=\"${option.fullName}\" reason=unsupported")
                        }
                    }
                },
                modifier = Modifier.weight(1f).height(64.dp),
                line = stringResource(if (option == FrameGenEngine.LSFG) R.string.fw_qm_your_copy else R.string.fw_qm_free),
                tall = true,
                titleSize = 15.sp,
            )
        }
    }
}

@Composable
private fun FrameGenNote(engine: FrameGenEngine, waits: Boolean, stopped: Boolean, refused: FrameGenEngine?) {
    val note = refused?.let { stringResource(R.string.fw_frame_gen_refused, it.label) } ?: when {
        waits -> stringResource(R.string.fw_frame_gen_next_start)
        stopped -> stringResource(R.string.fw_frame_gen_stopped)
        engine == FrameGenEngine.WFG -> stringResource(R.string.fw_frame_gen_wfg_floor, FrameGenEngine.WFG_FLOOR_FPS)
        else -> return
    }
    Text(note, style = Fw.Secondary.copy(fontSize = 12.sp, lineHeight = 16.sp))
}

@Composable
private fun MotionLine(lsfg: LsfgQuickMenuState) {
    val label = stringResource(R.string.fw_qm_motion)
    QuickMenuLine(label) {
        Column(Modifier.weight(1f)) {
            QuickMenuSlider(
                label = label,
                value = lsfg.flowScale,
                range = 0.25f..1f,
                step = 0.05f,
                onChange = { lsfg.onFlowScaleChanged((it * 20).roundToInt() / 20f) },
                valueLabel = String.format(Locale.US, "%.2f", lsfg.flowScale),
            )
            // The slider keeps 56 dp at its end for the number.
            Row(Modifier.fillMaxWidth().padding(end = 56.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.fw_qm_motion_stable), style = Fw.Data)
                Text(stringResource(R.string.fw_qm_motion_smooth), style = Fw.Data)
            }
        }
    }
}

@Composable
private fun LsfgAdvanced(lsfg: LsfgQuickMenuState, container: Container?) {
    val context = LocalContext.current
    var backend by remember { mutableStateOf(pickedBackend(context, container)) }
    var presentMode by remember { mutableStateOf(container?.let(LsfgQuickMenuHelper::presentMode) ?: "mailbox") }
    val runsLegacy = container != null && LsfgVkManager.runsLegacy(container)
    val backendWaits = (backend == LsfgVkManager.BACKEND_LEGACY) != runsLegacy
    // Only the layer reads these. Adreno loads it on native too, and there they can be set ahead of a switch.
    val layerControls = runsLegacy || (LsfgVkManager.layerLoaded && container != null && !LsfgVkManager.isOtherGpu(container))

    if (layerControls) {
        QuickMenuSwitchRow(
            title = stringResource(R.string.lsfg_performance_mode),
            checked = lsfg.performanceMode,
            onChange = lsfg.onPerformanceModeChanged,
            subtitle = stringResource(R.string.fw_qm_performance_mode_line),
        )

        val presentModes = listOf("mailbox" to "Mailbox", "fifo" to "FIFO")
        TitledChoice(
            title = stringResource(R.string.lsfg_present_mode),
            line = stringResource(R.string.lsfg_present_mode_desc),
            options = presentModes.map { (_, name) -> name },
            selected = presentModes.indexOfFirst { (value) -> value == presentMode },
        ) { index ->
            if (PluviaApp.xEnvironment != null) {
                LsfgQuickMenuHelper.applyMode(container, presentMode = presentModes[index].first)
                presentMode = LsfgVkManager.presentMode(container)
            }
        }
    }

    val backends = listOf(LsfgVkManager.BACKEND_NATIVE to R.string.lsfg_backend_native, LsfgVkManager.BACKEND_LEGACY to R.string.lsfg_backend_legacy)
    TitledChoice(
        title = stringResource(R.string.lsfg_backend),
        line = stringResource(if (backendWaits) R.string.fw_frame_gen_next_start else R.string.lsfg_backend_desc),
        options = backends.map { (_, name) -> stringResource(name) },
        selected = backends.indexOfFirst { (value) -> value == backend },
    ) { index ->
        // Until the start has written the config, a change here could be overwritten by it.
        if (container != null && PluviaApp.xEnvironment != null) {
            val picked = backends[index].first
            LsfgQuickMenuHelper.applyBackend(context, container, picked)
            backend = picked
            lsfg.onBackendApplied()
        }
    }
}

@Composable
private fun TitledChoice(title: String, line: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(title, style = Fw.Heading.copy(fontSize = 14.sp, lineHeight = 18.sp))
    Text(line, style = Fw.Secondary.copy(fontSize = 12.sp, lineHeight = 16.sp))
    FwSegmented(options, selected, onSelect)
}

/** Settings.lua only updates on the next launch, so the addon is told as well. */
internal fun setSpellwheel(context: Context, on: Boolean) {
    TouchSettings.set(context, TouchOption.WHEEL, on)
    TouchSession.wheel(on)
}

private val UiModeIcons = mapOf(UiMode.AUTO to FwIcons.Auto, UiMode.TOUCH to FwIcons.Touch, UiMode.PAD to FwIcons.Controller, UiMode.DESKTOP to FwIcons.Desktop)

/** ForeverGo touch session: UI mode, Spellwheel and the Controller-mode overlay buttons. The session ticker picks the mode up. */
@Composable
internal fun ControlsPage(nav: QuickMenuNav) = QuickMenuPageFrame(stringResource(R.string.fw_controls), nav) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(TouchSettings.uiMode(context)) }
    val values = remember { mutableStateMapOf<TouchOption, Boolean>().apply { listOf(TouchOption.WHEEL, TouchOption.PAD_KEYBOARD).forEach { put(it, TouchSettings.bool(context, it)) } } }
    var voice by remember { mutableStateOf(voiceOn(context, pad = true)) }
    fun set(option: TouchOption, on: Boolean) {
        if (option == TouchOption.WHEEL) setSpellwheel(context, on) else TouchSettings.set(context, option, on)
        values[option] = on
        TouchSession.refresh()
    }

    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        UiMode.entries.forEach { choice ->
            FwPickCard(
                title = stringResource(UiModeLabels.getValue(choice)),
                selected = mode == choice,
                onClick = { TouchSettings.setUiMode(context, choice); mode = choice; TouchSession.refresh() },
                modifier = Modifier.weight(1f).height(76.dp),
                icon = UiModeIcons.getValue(choice),
                tall = true,
                titleSize = 12.sp,
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        QuickMenuSwitchRow(stringResource(R.string.fw_touch_wheel), values[TouchOption.WHEEL] == true, { set(TouchOption.WHEEL, it) }, icon = FwIcons.Spellwheel)

        if (mode == UiMode.PAD || (mode == UiMode.AUTO && TouchSession.mode == SessionMode.PAD)) {
            QuickMenuSwitchRow(stringResource(R.string.fw_qm_pad_keyboard), values[TouchOption.PAD_KEYBOARD] == true, { set(TouchOption.PAD_KEYBOARD, it) }, icon = FwIcons.Keyboard)

            QuickMenuSwitchRow(stringResource(R.string.fw_qm_pad_voice), voice, { voice = it; setVoice(context, it, pad = true) }, icon = FwIcons.Mic)
        }
    }
}

private enum class PerformanceHudPreset(val labelResId: Int) {
    FPS_ONLY(R.string.fw_qm_stats_fps),
    ESSENTIAL(R.string.fw_qm_stats_basic),
    BATTERY(R.string.fw_battery),
    FULL(R.string.fw_qm_stats_full),
}

private fun applyPerformanceHudPreset(
    currentConfig: PerformanceHudConfig,
    preset: PerformanceHudPreset,
): PerformanceHudConfig {
    return when (preset) {
        PerformanceHudPreset.FPS_ONLY -> currentConfig.copy(
            showFrameRate = true,
            showCpuUsage = false,
            showGpuUsage = false,
            showRamUsage = false,
            showBatteryLevel = false,
            showPowerDraw = false,
            showBatteryRuntime = false,
            showBatteryTemperature = false,
            showClockTime = false,
            showCpuTemperature = false,
            showGpuTemperature = false,
            showFrameRateGraph = false,
            showCpuUsageGraph = false,
            showGpuUsageGraph = false,
        )

        PerformanceHudPreset.ESSENTIAL -> currentConfig.copy(
            showFrameRate = true,
            showCpuUsage = true,
            showGpuUsage = true,
            showRamUsage = true,
            showBatteryLevel = false,
            showPowerDraw = false,
            showBatteryRuntime = false,
            showBatteryTemperature = false,
            showClockTime = false,
            showCpuTemperature = false,
            showGpuTemperature = false,
            showFrameRateGraph = false,
            showCpuUsageGraph = false,
            showGpuUsageGraph = false,
        )

        PerformanceHudPreset.BATTERY -> currentConfig.copy(
            showFrameRate = true,
            showCpuUsage = true,
            showGpuUsage = true,
            showRamUsage = true,
            showBatteryLevel = true,
            showPowerDraw = false,
            showBatteryRuntime = true,
            showBatteryTemperature = true,
            showClockTime = false,
            showCpuTemperature = false,
            showGpuTemperature = false,
            showFrameRateGraph = true,
            showCpuUsageGraph = false,
            showGpuUsageGraph = false,
        )

        PerformanceHudPreset.FULL -> currentConfig.copy(
            showFrameRate = true,
            showCpuUsage = true,
            showGpuUsage = true,
            showRamUsage = true,
            showBatteryLevel = true,
            showPowerDraw = true,
            showBatteryRuntime = true,
            showBatteryTemperature = true,
            showClockTime = true,
            showCpuTemperature = true,
            showGpuTemperature = true,
            showFrameRateGraph = true,
            showCpuUsageGraph = true,
            showGpuUsageGraph = true,
        )
    }
}

/** [programs] is null until the list is read. */
@Composable
internal fun MorePage(nav: QuickMenuNav, performance: PerformanceQuickMenuState, programs: Int?, onToggleStats: () -> Unit) = QuickMenuPageFrame(stringResource(R.string.fw_touch_more), nav) {
    val context = LocalContext.current
    val config = performance.hudConfig
    QuickMenuLine(stringResource(R.string.fw_qm_stats), labelWidth = 48.dp) {
        FwSegmented(
            options = PerformanceHudPreset.entries.map { stringResource(it.labelResId) },
            selected = PerformanceHudPreset.entries.indexOfFirst { applyPerformanceHudPreset(config, it) == config },
            onSelect = {
                performance.onHudConfigChanged(applyPerformanceHudPreset(config, PerformanceHudPreset.entries[it]))
                if (!performance.hudEnabled) onToggleStats()
            },
            modifier = Modifier.weight(1f),
        )
        QuickMenuIconButton(FwIcons.Tune, stringResource(R.string.fw_qm_stats_tune), { nav.open(QuickMenuPage.STATS) }, nav.opener(QuickMenuPage.STATS), filled = true)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FwNavRow(
            title = stringResource(R.string.fw_qm_report_problem),
            onClick = {
                nav.close()
                kotlin.concurrent.thread { runCatching { DebugReport.reportIssue(context) }.onFailure { Timber.w(it, "Report issue failed") } }
            },
            icon = FwIcons.Report,
        )

        FwNavRow(stringResource(R.string.fw_qm_programs), { nav.open(QuickMenuPage.PROGRAMS) }, nav.opener(QuickMenuPage.PROGRAMS), value = programs?.toString(), icon = FwIcons.Chip)

        var startsOnOpen by remember { mutableStateOf(WoWLauncherState.startsOnOpen(context)) }
        QuickMenuSwitchRow(
            title = stringResource(R.string.fw_qm_start_with_app),
            checked = startsOnOpen,
            onChange = {
                startsOnOpen = it
                WoWLauncherState.setStartsOnOpen(context, it)
            },
            icon = FwIcons.Auto,
        )
    }
}

private class HudMetric(val label: Int, val shown: (PerformanceHudConfig) -> Boolean, val show: PerformanceHudConfig.(Boolean) -> PerformanceHudConfig)

private val HudMetrics = listOf(
    HudMetric(R.string.performance_hud_frame_rate, { it.showFrameRate }) { copy(showFrameRate = it) },
    HudMetric(R.string.performance_hud_frame_rate_graph, { it.showFrameRateGraph }) { copy(showFrameRateGraph = it) },
    HudMetric(R.string.performance_hud_cpu_usage, { it.showCpuUsage }) { copy(showCpuUsage = it) },
    HudMetric(R.string.performance_hud_cpu_usage_graph, { it.showCpuUsageGraph }) { copy(showCpuUsageGraph = it) },
    HudMetric(R.string.performance_hud_gpu_usage, { it.showGpuUsage }) { copy(showGpuUsage = it) },
    HudMetric(R.string.performance_hud_gpu_usage_graph, { it.showGpuUsageGraph }) { copy(showGpuUsageGraph = it) },
    HudMetric(R.string.performance_hud_ram_usage, { it.showRamUsage }) { copy(showRamUsage = it) },
    HudMetric(R.string.performance_hud_battery_level, { it.showBatteryLevel }) { copy(showBatteryLevel = it) },
    HudMetric(R.string.performance_hud_power_draw, { it.showPowerDraw }) { copy(showPowerDraw = it) },
    HudMetric(R.string.performance_hud_runtime_left, { it.showBatteryRuntime }) { copy(showBatteryRuntime = it) },
    HudMetric(R.string.performance_hud_battery_temperature, { it.showBatteryTemperature }) { copy(showBatteryTemperature = it) },
    HudMetric(R.string.performance_hud_clock_time, { it.showClockTime }) { copy(showClockTime = it) },
    HudMetric(R.string.performance_hud_cpu_temperature, { it.showCpuTemperature }) { copy(showCpuTemperature = it) },
    HudMetric(R.string.performance_hud_gpu_temperature, { it.showGpuTemperature }) { copy(showGpuTemperature = it) },
)

@Composable
internal fun StatsPage(nav: QuickMenuNav, performance: PerformanceQuickMenuState) = QuickMenuPageFrame(stringResource(R.string.fw_qm_stats), nav) {
    val config = performance.hudConfig
    val change = performance.onHudConfigChanged
    val sizes = listOf(PerformanceHudSize.SMALL to R.string.performance_hud_size_small, PerformanceHudSize.MEDIUM to R.string.performance_hud_size_medium, PerformanceHudSize.LARGE to R.string.performance_hud_size_large)
    QuickMenuLine(stringResource(R.string.performance_hud_size)) {
        FwSegmented(sizes.map { (_, name) -> stringResource(name) }, sizes.indexOfFirst { (size) -> size == config.size }, { change(config.copy(size = sizes[it].first)) }, Modifier.weight(1f))
    }

    ShareSlider(stringResource(R.string.performance_hud_background_opacity), config.backgroundOpacity) { change(config.copy(backgroundOpacity = it)) }

    ShareSlider(stringResource(R.string.performance_hud_color_intensity), config.colorIntensity) { change(config.copy(colorIntensity = it)) }

    QuickMenuSwitchRow(stringResource(R.string.performance_hud_text_outline), config.showTextOutline, { change(config.copy(showTextOutline = it)) })

    Text(stringResource(R.string.performance_hud_metrics), style = Fw.Secondary, modifier = Modifier.semantics { heading() })

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HudMetrics.forEach { metric -> QuickMenuSwitchRow(stringResource(metric.label), metric.shown(config), { change(metric.show(config, it)) }) }
    }
}

/** 0 to 1, shown as a percentage. */
@Composable
private fun ShareSlider(label: String, value: Float, onChange: (Float) -> Unit) = QuickMenuLine(label) {
    QuickMenuSlider(label, value, 0f..1f, 0.05f, onChange, stringResource(R.string.performance_hud_percentage_value, (value * 100f).roundToInt()), Modifier.weight(1f))
}

@Composable
internal fun ProgramsPage(nav: QuickMenuNav, processes: List<ProcessInfo>, isLoading: Boolean, onEnd: (ProcessInfo) -> Unit) = QuickMenuPageFrame(stringResource(R.string.fw_qm_programs), nav) {
    if (isLoading) Text(stringResource(R.string.main_loading), style = Fw.Secondary)
    if (!isLoading && processes.isEmpty()) Text(stringResource(R.string.tools_wine_processes_empty), style = Fw.Secondary)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        processes.forEach { process ->
            key(process.pid) {
                val name = process.name + if (process.wow64Process) " *32" else ""
                val end = stringResource(R.string.fw_qm_end_program, name)
                FwSettingRow(name, subtitle = process.formattedMemoryUsage, card = true) {
                    FwButton(stringResource(R.string.fw_qm_end), { onEnd(process) }, Modifier.semantics { contentDescription = end }, FwButtonKind.Danger)
                }
            }
        }
    }
}
