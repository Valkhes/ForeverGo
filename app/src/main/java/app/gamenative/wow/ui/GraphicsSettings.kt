package app.gamenative.wow.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.ui.screen.wow.fitScreenSizeToWindow
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.FrameGeneration
import app.gamenative.wow.GameGraphicsPresets
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.GraphicsPreset
import app.gamenative.wow.debug.DebugReport
import app.gamenative.wow.product.DeviceMemory
import app.gamenative.wow.product.RenderSize
import app.gamenative.wow.product.RenderSizes
import app.gamenative.wow.product.WowProduct
import app.gamenative.wow.showsNotSnapdragonNotice
import app.gamenative.wow.touch.TouchSettings
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwChoiceRow
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwGroup
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwNavRow
import app.gamenative.wow.ui.components.FwPickCard
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.components.FwSlider
import app.gamenative.wow.ui.components.FwSwitch
import app.gamenative.wow.ui.components.FwSwitchRow
import app.gamenative.wow.ui.theme.Fw
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings, Graphics. Two columns where there is room for them. */
@Composable
internal fun GraphicsPane(launcher: LauncherController, onOpen: (SettingsPage) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        var presets by remember { mutableIntStateOf(0) }
        val forever = launcher.files.product != WowProduct.RETAIL
        if (forever) PresetCards(launcher, onApplied = { presets++ })

        FwGroup {
            ResolutionRow(launcher.gpu)

            if (forever) RenderScaleRow(launcher, presets)
        }

        val context = LocalContext.current
        var saver by remember { mutableStateOf(TouchSettings.batterySaver(context)) }
        SettingsPair(
            {
                FwGroup {
                    FrameGenerationRow(onOpen = { onOpen(SettingsPage.FRAME_GEN) })

                    DriverRow(onOpen = { onOpen(SettingsPage.DRIVER) })
                }
            },
            { FwGroup { BatteryRows(saver, onSaver = { saver = it }) } },
        )

        if (saver) IdleAfterCard()
    }
}

@Composable
internal fun hasTwoColumns() = LocalTwoColumns.current

/** Cards side by side where there is room, the ones of a row at the same height. */
@Composable
internal fun CardGrid(cards: List<@Composable () -> Unit>, modifier: Modifier = Modifier) {
    val columns = if (hasTwoColumns()) 2 else 1
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        cards.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { card -> Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { card() } }
                if (row.size < columns) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun presetTitle(preset: GraphicsPreset): String = stringResource(
    when (preset) {
        GraphicsPreset.MINIMUM -> R.string.fw_preset_fast
        GraphicsPreset.LOW -> R.string.fw_preset_balanced
        GraphicsPreset.MEDIUM -> R.string.fw_preset_detailed
    },
)

@Composable
private fun presetDescription(preset: GraphicsPreset): String = stringResource(
    when (preset) {
        GraphicsPreset.MINIMUM -> R.string.fw_preset_minimum_desc
        GraphicsPreset.LOW -> R.string.fw_preset_low_desc
        GraphicsPreset.MEDIUM -> R.string.fw_preset_medium_desc
    },
)

/** [GameGraphicsPresets.overriddenByAddon]; null until the files are read, so the dialog opens at its final height. */
@Composable
internal fun presetOverridden(gameFolder: File?): Boolean? =
    produceState<Boolean?>(null, gameFolder) { value = withContext(Dispatchers.IO) { GameGraphicsPresets.overriddenByAddon(gameFolder) } }.value

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GraphicsPresetDialog(
    gpu: GpuProfile,
    confirmLabel: String,
    dismissLabel: String,
    onApply: (GraphicsPreset) -> Unit,
    onDismiss: () -> Unit,
    /** The dismiss button's own action; closing the dialog any other way is always [onDismiss]. */
    onSkip: () -> Unit = onDismiss,
    message: String? = null,
    /** Says so in place of [message]; a short screen has no room for both. */
    overridden: Boolean = false,
) {
    val context = LocalContext.current
    val recommended = remember(gpu) { GameGraphicsPresets.recommended(gpu, DeviceMemory.totalBytes(context)) }
    var selected by remember(recommended) { mutableStateOf(recommended) }
    val selectedRow = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) {
        // Only a small screen or a large font scrolls. Before the first layout there is nothing to scroll yet.
        withFrameNanos {}
        selectedRow.bringIntoView()
    }
    FwDialog(
        title = stringResource(R.string.fw_preset_dialog_title),
        message = message.takeUnless { overridden },
        confirm = confirmLabel,
        onConfirm = { onApply(selected) },
        onDismiss = onDismiss,
        dismiss = dismissLabel,
        onDismissButton = onSkip,
        wide = true,
    ) {
        if (overridden) Text(stringResource(R.string.fw_preset_overridden), style = Fw.Secondary.copy(color = Fw.Warn))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            GraphicsPreset.entries.forEach { preset ->
                val shown = if (preset == selected) Modifier.bringIntoViewRequester(selectedRow) else Modifier
                FwRow(selected = preset == selected, onClick = { selected = preset }, modifier = shown, compact = true) {
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(presetTitle(preset), style = Fw.Text.copy(fontWeight = FontWeight(500), lineHeight = 18.sp), modifier = Modifier.alignByBaseline())
                            if (preset == recommended) {
                                Text(stringResource(R.string.fw_preset_recommended), style = Fw.Data.copy(fontSize = 11.sp), modifier = Modifier.alignByBaseline())
                            }
                        }
                        Text(presetDescription(preset), style = Fw.Secondary.copy(fontSize = 12.sp, lineHeight = 16.sp))
                    }
                    // Always takes its place, so selecting a row moves nothing.
                    val check = if (preset == selected) Fw.Brass else Color.Transparent
                    Icon(Icons.Filled.Check, contentDescription = null, tint = check, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun PresetCards(launcher: LauncherController, onApplied: () -> Unit) {
    val context = LocalContext.current
    val gpu = launcher.gpu
    val recommended = remember(gpu) { GameGraphicsPresets.recommended(gpu, DeviceMemory.totalBytes(context)) }
    var picked by remember { mutableStateOf(GameGraphicsPresets.lastApplied(context)) }
    var applying by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    fun apply(preset: GraphicsPreset) {
        // The picked one again would undo what the player changed in the game since.
        if (applying || (preset == picked && !failed)) return
        applying = true
        launcher.applyGraphicsPreset(preset) {
            applying = false
            failed = it == GameGraphicsPresets.Result.FAILED
            picked = GameGraphicsPresets.lastApplied(context)
            if (!failed) NextPlay.pending = true
            onApplied()
        }
    }

    // The label is nearer to its cards than the cards are to the rest.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsHeading(stringResource(R.string.fw_preset_dialog_title))

        BoxWithConstraints {
            val stacked = maxWidth < PresetsStackBelow
            val tight = !stacked && maxWidth < TwoColumnsFrom
            val cards = @Composable { modifier: Modifier ->
                GraphicsPreset.entries.forEach { preset ->
                    val line = if (preset == recommended) stringResource(R.string.fw_preset_best) else presetLine(preset)
                    FwPickCard(presetTitle(preset), preset == picked, { apply(preset) }, modifier, icon = preset.icon, line = line, tall = true, tight = tight)
                }
            }
            if (stacked) {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) { cards(Modifier.fillMaxWidth()) }
            } else {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { cards(Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }

    if (presetOverridden(launcher.gameFolder()) == true) WarningLine(stringResource(R.string.fw_preset_overridden))
    if (failed) WarningLine(stringResource(R.string.fw_preset_failed))
}

@Composable
internal fun WarningLine(text: String) = Text(text, style = Fw.Secondary.copy(color = Fw.Warn))

private val PresetsStackBelow = 420.dp

/** The recommended one says that instead. */
@Composable
private fun presetLine(preset: GraphicsPreset): String = stringResource(
    when (preset) {
        GraphicsPreset.MINIMUM -> R.string.fw_preset_fast_line
        GraphicsPreset.LOW -> R.string.fw_preset_balanced_line
        GraphicsPreset.MEDIUM -> R.string.fw_preset_detailed_line
    },
)

private val GraphicsPreset.icon: ImageVector
    get() = when (this) {
        GraphicsPreset.MINIMUM -> FwIcons.Fast
        GraphicsPreset.LOW -> FwIcons.Tune
        GraphicsPreset.MEDIUM -> FwIcons.Detailed
    }

/** The game's screen size, from the device profile or picked here. */
@Composable
private fun ResolutionRow(gpu: GpuProfile) {
    val context = LocalContext.current
    var current by remember { mutableStateOf(RenderSizes.selected) }
    val sizes = RenderSize.entries
    val labels = sizes.map {
        when (it) {
            RenderSize.AUTO -> stringResource(R.string.fw_qm_ui_mode_auto)
            RenderSize.NATIVE -> stringResource(R.string.fw_resolution_native)
            else -> it.key
        }
    }
    val pick = { index: Int ->
        current = sizes[index]
        RenderSizes.save(context, current)
        NextPlay.pending = true
    }
    FwChoiceRow(stringResource(R.string.fw_resolution), labels, sizes.indexOf(current), pick, tip = remember(gpu, current) { fitScreenSizeToWindow(context, gpu.screenSize, current) }, icon = FwIcons.Resolution)
}

/** [FwChoiceRow] in the argument order of the driver page. */
@Composable
internal fun ChoiceCard(title: String, tip: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) = FwChoiceRow(title, options, selected, onSelect, tip = tip)

/** Reads the game's own value again after every change, so a preset or a pick inside the game shows too. */
@Composable
private fun RenderScaleRow(launcher: LauncherController, presets: Int) {
    val context = LocalContext.current
    val root = launcher.gamePath.takeIf { it.isNotBlank() }?.let(::File) ?: return
    val product = launcher.files.product ?: return
    var changes by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val scale by produceState<Float?>(null, root, product, presets, changes) { value = withContext(Dispatchers.IO) { GameGraphicsPresets.renderScale(context, root, product) } }
    val choices = GameGraphicsPresets.RENDER_SCALES.associateBy { (it * 100).roundToInt() }
    val current = scale?.takeUnless(Float::isNaN)?.let { (it * 100).roundToInt() }
    // A scale set in the game, like 80%, has its own segment for as long as it is the value. A tap on that one writes nothing.
    val percents = (choices.keys + setOfNotNull(current)).sorted()

    val pick = pick@{ index: Int ->
        val picked = choices[percents[index]] ?: return@pick
        launcher.applyRenderScale(picked) { result ->
            failed = result == GameGraphicsPresets.Result.FAILED
            if (!failed) NextPlay.pending = true
            changes++
        }
    }
    Column {
        FwChoiceRow(stringResource(R.string.fw_render_scale), percents.map { "$it%" }, percents.indexOf(current), pick, tip = stringResource(R.string.fw_render_scale_tip), icon = FwIcons.RenderScale)

        if (failed) RowWarning(stringResource(R.string.fw_preset_failed))
    }
}

/** A [WarningLine] under a row of a group. */
@Composable
private fun RowWarning(text: String) = Box(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)) { WarningLine(text) }

/** The row opens the page, the switch is a second stop beside it. */
@Composable
private fun FrameGenerationRow(onOpen: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(FrameGeneration.isEnabled(context)) }
    val label = stringResource(R.string.fw_frame_generation)
    Column(verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FwNavRow(stringResource(R.string.fw_qm_tab_lsfg), onOpen, Modifier.weight(1f), FrameGeneration.engine(context).label, stringResource(R.string.fw_frame_gen_card_tip), FwIcons.FrameGen)

            Box(Modifier.size(1.dp, 22.dp).background(Fw.Line))

            FwSwitch(enabled, {
                enabled = it
                FrameGeneration.setEnabled(context, it)
                NextPlay.pending = true
            }, Modifier.padding(start = 8.dp, end = 10.dp).semantics { contentDescription = label })
        }

        if (enabled && !FrameGeneration.isArmed(context)) RowWarning(stringResource(R.string.fw_frame_gen_lsfg_line))
    }
}

@Composable
private fun DriverRow(onOpen: () -> Unit) {
    val driver = GraphicsDrivers.chosen(LocalContext.current)
    FwNavRow(
        title = stringResource(R.string.fw_selector_driver),
        onClick = onOpen,
        value = if (driver == null) stringResource(R.string.fw_wrapper_automatic) else driverTitle(driver),
        tip = stringResource(R.string.fw_driver_tip),
        icon = FwIcons.Chip,
    )
}

/** Both act at once, also in a running game. */
@Composable
private fun BatteryRows(saver: Boolean, onSaver: (Boolean) -> Unit) {
    val context = LocalContext.current
    var thermal by remember { mutableStateOf(TouchSettings.thermalProtection(context)) }

    FwSwitchRow(stringResource(R.string.fw_cool_down), thermal, {
        thermal = it
        TouchSettings.setThermalProtection(context, it)
    }, tip = stringResource(R.string.fw_cool_down_tip), icon = FwIcons.CoolDown)

    FwSwitchRow(stringResource(R.string.fw_idle_saver), saver, {
        onSaver(it)
        TouchSettings.setBatterySaver(context, it)
    }, tip = stringResource(R.string.fw_idle_saver_tip), icon = FwIcons.IdleSaver)
}

/** As wide as the page: the slider has 20 steps. */
@Composable
private fun IdleAfterCard() {
    val context = LocalContext.current
    var seconds by remember { mutableIntStateOf(TouchSettings.idleSeconds(context)) }
    // Merged, so the slider is read with its title.
    FwSettingRow(title = stringResource(R.string.fw_battery_idle_after), modifier = Modifier.semantics(mergeDescendants = true) {}, card = true) {
        FwSlider(
            value = seconds.toFloat(),
            range = TouchSettings.IDLE_SECONDS_STEP.toFloat()..TouchSettings.IDLE_SECONDS_MAX.toFloat(),
            step = TouchSettings.IDLE_SECONDS_STEP.toFloat(),
            onChange = { raw ->
                val next = (raw / TouchSettings.IDLE_SECONDS_STEP).roundToInt() * TouchSettings.IDLE_SECONDS_STEP
                if (next == seconds) return@FwSlider
                seconds = next
                TouchSettings.setIdleSeconds(context, next)
            },
            valueLabel = stringResource(R.string.fw_battery_seconds, seconds),
            modifier = Modifier.weight(1.4f),
        )
    }
}

/** Settings, Graphics, Frame generation: on or off, the engine, and for LSFG the player's own Lossless.dll. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FrameGenerationPage(launcher: LauncherController, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var hasDll by remember { mutableStateOf(FrameGeneration.hasDll(context)) }
    var enabled by remember { mutableStateOf(FrameGeneration.isEnabled(context)) }
    var engine by remember { mutableStateOf(FrameGeneration.engine(context)) }
    var message by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
                    ?.let { FrameGeneration.import(context, it) } ?: FrameGeneration.ImportResult.FAILED
            }
            message = when (result) {
                FrameGeneration.ImportResult.OK -> null
                FrameGeneration.ImportResult.NOT_A_DLL -> context.getString(R.string.fw_lossless_invalid)
                FrameGeneration.ImportResult.NO_SHADERS -> context.getString(R.string.fw_lossless_no_shaders)
                FrameGeneration.ImportResult.FAILED -> context.getString(R.string.fw_lossless_read_failed)
            }
            hasDll = FrameGeneration.hasDll(context)
            enabled = FrameGeneration.isEnabled(context)
            if (result == FrameGeneration.ImportResult.OK) NextPlay.pending = true
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val title = stringResource(R.string.fw_frame_generation)
        SettingsPageHeader(title, onBack) {
            FwSwitch(enabled, {
                enabled = it
                FrameGeneration.setEnabled(context, it)
                NextPlay.pending = true
            }, Modifier.semantics { contentDescription = title })
        }

        if (showsNotSnapdragonNotice(launcher.gpu, "${DebugReport.soc} ${android.os.Build.HARDWARE}")) {
            WarningLine(stringResource(R.string.fw_frame_generation_not_snapdragon))
        }

        val engines = @Composable { modifier: Modifier ->
            FrameGenEngine.entries.forEach { option ->
                FwPickCard(
                    title = option.label,
                    selected = engine == option,
                    onClick = {
                        FrameGeneration.setEngine(context, option)
                        engine = option
                        NextPlay.pending = true
                    },
                    modifier = modifier,
                    line = stringResource(if (option == FrameGenEngine.LSFG) R.string.fw_frame_gen_lsfg_line else R.string.fw_frame_gen_free_line),
                )
            }
        }
        if (hasTwoColumns()) {
            Row(Modifier.height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { engines(Modifier.weight(1f).fillMaxHeight()) }
        } else {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) { engines(Modifier.fillMaxWidth()) }
        }
        if (engine != FrameGenEngine.LSFG) return@Column

        Column(Modifier.fillMaxWidth().background(Fw.Dialog, Fw.RowShape).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.fw_frame_gen_lsfg_help), style = Fw.Secondary)

            if (hasDll) {
                val usable = remember(hasDll, message) { FrameGeneration.hasShaders(context) }
                if (usable) {
                    Text(stringResource(R.string.fw_lossless_dll_added_a_change_applies_the), style = Fw.Data.copy(color = Fw.Bone))
                } else {
                    WarningLine(stringResource(R.string.fw_frame_generation_missing_shaders))
                }
            }

            message?.let { WarningLine(it) }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FwButton(stringResource(if (hasDll) R.string.fw_choose_another_file else R.string.fw_choose_lossless_dll), { picker.launch(arrayOf("*/*")) }, kind = FwButtonKind.Ghost)

                if (hasDll) {
                    FwButton(stringResource(R.string.fw_remove), {
                        FrameGeneration.remove(context)
                        hasDll = false
                        enabled = FrameGeneration.isEnabled(context)
                        NextPlay.pending = true
                    }, kind = FwButtonKind.Ghost)
                }
            }
        }
    }
}
