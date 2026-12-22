package app.gamenative.wow.ui

import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.Image
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.produceState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.interaction.MutableInteractionSource

import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.GraphicsPreset
import app.gamenative.wow.FrameGeneration
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.debug.DebugReport
import app.gamenative.wow.product.RenderSize
import app.gamenative.wow.product.WowProduct
import app.gamenative.wow.GameGraphicsPresets
import app.gamenative.wow.product.RenderSizes
import app.gamenative.wow.touch.TouchSettings
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.product.DeviceMemory
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.fwFocus
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwNavRow
import app.gamenative.wow.ui.components.FwSlider
import app.gamenative.wow.ui.components.FwSwitch
import app.gamenative.wow.ui.components.LocalTips
import app.gamenative.wow.showsNotSnapdragonNotice
import app.gamenative.wow.ui.components.FwPickCard
import app.gamenative.wow.ui.components.FwSegmented
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.ui.screen.wow.fitScreenSizeToWindow

/** Settings, Graphics. Two columns where there is room for them. */
@Composable
internal fun GraphicsPane(launcher: LauncherController, onOpen: (SettingsPage) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        var presets by remember { mutableIntStateOf(0) }
        val forever = launcher.files.product != WowProduct.RETAIL
        if (forever) PresetCards(launcher, onApplied = { presets++ })

        ResolutionCard(launcher.gpu)

        if (forever) RenderScaleCard(launcher, presets)

        val context = LocalContext.current
        var saver by remember { mutableStateOf(TouchSettings.batterySaver(context)) }
        val left = @Composable {
            FrameGenerationCard(onOpen = { onOpen(SettingsPage.FRAME_GEN) })

            DriverCard(onOpen = { onOpen(SettingsPage.DRIVER) })
        }
        if (hasTwoColumns()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { left() }

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { BatteryCards(saver, onSaver = { saver = it }) }
            }
        } else {
            left()

            BatteryCards(saver, onSaver = { saver = it })
        }

        if (saver) IdleAfterCard()
    }
}

@Composable
internal fun hasTwoColumns() = LocalConfiguration.current.screenWidthDp >= 720

/** Cards side by side where there is room, the ones of a row at the same height. */
@Composable
internal fun CardGrid(cards: List<@Composable () -> Unit>, modifier: Modifier = Modifier) {
    val columns = if (hasTwoColumns()) 2 else 1
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cards.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { card -> Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { card() } }
                if (row.size < columns) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** A row that is one switch, so a controller stops on it once and a screen reader reads its title. */
@Composable
private fun SwitchCard(title: String, tip: String, icon: ImageVector, on: Boolean, onChange: (Boolean) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val row = Modifier
        .fwFocus(interaction, Fw.RowShape, lift = false)
        .toggleable(value = on, role = Role.Switch, interactionSource = interaction, indication = null, onValueChange = onChange)
    FwSettingRow(title, row, tip = tip, icon = icon, card = true) {
        FwSwitch(on, onChange, Modifier.focusProperties { canFocus = false }.clearAndSetSemantics {})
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

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GraphicsPreset.entries.forEach { preset ->
            val tag = when {
                LocalTips.current -> presetTip(preset)
                preset == recommended -> stringResource(R.string.fw_preset_best)
                else -> null
            }
            PresetCard(preset, tag, selected = preset == picked, onClick = { apply(preset) }, modifier = Modifier.weight(1f).fillMaxHeight())
        }
    }

    if (presetOverridden(launcher.gameFolder()) == true) WarningLine(stringResource(R.string.fw_preset_overridden))
    if (failed) WarningLine(stringResource(R.string.fw_preset_failed))
}

@Composable
internal fun WarningLine(text: String) = Text(text, style = Fw.Secondary.copy(color = Fw.Warn))

@Composable
private fun presetTip(preset: GraphicsPreset): String = stringResource(
    when (preset) {
        GraphicsPreset.MINIMUM -> R.string.fw_preset_fast_tip
        GraphicsPreset.LOW -> R.string.fw_preset_balanced_tip
        GraphicsPreset.MEDIUM -> R.string.fw_preset_detailed_tip
    },
)

private val GraphicsPreset.scene: Int
    get() = when (this) {
        GraphicsPreset.MINIMUM -> R.drawable.fw_scene_fast
        GraphicsPreset.LOW -> R.drawable.fw_scene_balanced
        GraphicsPreset.MEDIUM -> R.drawable.fw_scene_detailed
    }

private val PresetShape = RoundedCornerShape(14.dp)

/** The tag at the end of the line, or under the name where a card is too narrow for both. Not a FlowRow: its intrinsic height leaves the second line out. */
@Composable
private fun NameAndTag(name: @Composable () -> Unit, tag: @Composable () -> Unit, modifier: Modifier) {
    Layout(contents = listOf(name, tag), modifier = modifier) { (names, tags), constraints ->
        val texts = names + tags
        val beside = texts.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } + 4.dp.roundToPx() <= constraints.maxWidth
        val lines = texts.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        val height = if (beside) lines.maxOf { it.height } else lines.sumOf { it.height }
        layout(constraints.maxWidth, height) {
            val first = lines.first()
            first.placeRelative(0, if (beside) (height - first.height) / 2 else 0)
            lines.getOrNull(1)?.let { if (beside) it.placeRelative(constraints.maxWidth - it.width, (height - it.height) / 2) else it.placeRelative(0, first.height) }
        }
    }
}

@Composable
private fun PresetCard(preset: GraphicsPreset, tag: String?, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val ink = if (selected) Fw.BrassInk else Fw.Bone
    val fill = if (selected) Fw.Brass else Fw.Dialog
    Column(
        modifier
            .fwFocus(interaction, PresetShape, lift = false)
            .clip(PresetShape)
            .background(fill)
            .selectable(selected = selected, role = Role.RadioButton, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(2.dp),
    ) {
        Image(
            painterResource(preset.scene),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
        )

        Row(
            Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selected) Icon(FwIcons.Check, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
            NameAndTag(
                name = { Text(presetTitle(preset), style = Fw.Heading.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight(700), color = ink)) },
                tag = { tag?.let { Text(it, style = Fw.Heading.copy(fontSize = 12.sp, lineHeight = 16.sp, color = ink)) } },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** The game's screen size, from the device profile or picked here. */
@Composable
private fun ResolutionCard(gpu: GpuProfile) {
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
    ChoiceCard(stringResource(R.string.fw_resolution), remember(gpu, current) { fitScreenSizeToWindow(context, gpu.screenSize, current) }, labels, sizes.indexOf(current)) {
        current = sizes[it]
        RenderSizes.save(context, current)
        NextPlay.pending = true
    }
}

/** A title with its choices beside it. */
@Composable
internal fun ChoiceCard(title: String, tip: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    FwSettingRow(title, tip = tip, card = true) { FwSegmented(options, selected, onSelect, Modifier.weight(if (hasTwoColumns()) 2.7f else 2.2f), track = false) }
}

/** Reads the game's own value again after every change, so a preset or a pick inside the game shows too. */
@Composable
private fun RenderScaleCard(launcher: LauncherController, presets: Int) {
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

    ChoiceCard(stringResource(R.string.fw_render_scale), stringResource(R.string.fw_render_scale_tip), percents.map { "$it%" }, percents.indexOf(current)) {
        val picked = choices[percents[it]] ?: return@ChoiceCard
        launcher.applyRenderScale(picked) { result ->
            failed = result == GameGraphicsPresets.Result.FAILED
            if (!failed) NextPlay.pending = true
            changes++
        }
    }

    if (failed) WarningLine(stringResource(R.string.fw_preset_failed))
}

/** The row opens the page, the switch is a second stop beside it. */
@Composable
private fun FrameGenerationCard(onOpen: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(FrameGeneration.isEnabled(context)) }
    val label = stringResource(R.string.fw_frame_generation)
    Row(Modifier.background(Fw.Dialog, Fw.RowShape).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        FwSettingRow(
            title = stringResource(R.string.fw_qm_tab_lsfg),
            modifier = Modifier.weight(1f),
            onClick = onOpen,
            tip = stringResource(R.string.fw_frame_gen_card_tip),
            icon = FwIcons.FrameGen,
            card = true,
        ) {
            Text(FrameGeneration.engine(context).label, style = Fw.Data.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight(600)))
        }

        FwSwitch(enabled, {
            enabled = it
            FrameGeneration.setEnabled(context, it)
            NextPlay.pending = true
        }, Modifier.semantics { contentDescription = label })
    }

    if (enabled && !FrameGeneration.isArmed(context)) WarningLine(stringResource(R.string.fw_frame_gen_lsfg_line))
}

@Composable
private fun DriverCard(onOpen: () -> Unit) {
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
private fun BatteryCards(saver: Boolean, onSaver: (Boolean) -> Unit) {
    val context = LocalContext.current
    var thermal by remember { mutableStateOf(TouchSettings.thermalProtection(context)) }

    SwitchCard(stringResource(R.string.fw_cool_down), stringResource(R.string.fw_cool_down_tip), FwIcons.CoolDown, thermal) {
        thermal = it
        TouchSettings.setThermalProtection(context, it)
    }

    SwitchCard(stringResource(R.string.fw_idle_saver), stringResource(R.string.fw_idle_saver_tip), FwIcons.IdleSaver, saver) {
        onSaver(it)
        TouchSettings.setBatterySaver(context, it)
    }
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
            Row(Modifier.height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { engines(Modifier.weight(1f).fillMaxHeight()) }
        } else {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) { engines(Modifier.fillMaxWidth()) }
        }
        if (engine != FrameGenEngine.LSFG) return@Column

        Column(Modifier.fillMaxWidth().background(Fw.Dialog, Fw.RowShape).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
