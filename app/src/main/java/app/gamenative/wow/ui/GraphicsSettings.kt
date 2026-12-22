package app.gamenative.wow.ui

import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight

import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.product.WowProduct
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.FrameGeneration
import app.gamenative.wow.GameGraphicsPresets
import app.gamenative.wow.GraphicsPreset
import app.gamenative.wow.showsNotSnapdragonNotice
import app.gamenative.wow.debug.DebugReport
import app.gamenative.wow.product.RenderSize
import app.gamenative.wow.product.DeviceMemory
import app.gamenative.wow.product.RenderSizes
import app.gamenative.wow.touch.TouchSettings
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwSlider
import app.gamenative.wow.ui.components.FwSwitch
import app.gamenative.wow.ui.components.FwSegmented
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.ui.screen.wow.fitScreenSizeToWindow

/** Settings, Graphics. */
@Composable
internal fun GraphicsPane(launcher: LauncherController, onOpen: (SettingsPage) -> Unit) {
    if (launcher.files.product != WowProduct.RETAIL) GamePresetSection(launcher)
    WrapperAndDriverSection(launcher)
    ResolutionSection(launcher)
    FrameGenerationSection(launcher.gpu)
    BatterySaverSection()
}

/** Settings, Graphics, Frame generation. */
@Composable
internal fun FrameGenerationPage(launcher: LauncherController, onBack: () -> Unit) {
    SettingsPageHeader(stringResource(R.string.fw_frame_generation), onBack)
    FrameGenerationSection(launcher.gpu)
}

@Composable
private fun presetTitle(preset: GraphicsPreset): String = stringResource(
    when (preset) {
        GraphicsPreset.MINIMUM -> R.string.fw_preset_minimum
        GraphicsPreset.LOW -> R.string.fw_preset_low
        GraphicsPreset.MEDIUM -> R.string.fw_preset_medium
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

/** Reads the game's own value again after every change, so a preset or a pick inside the game shows too; any other scale selects none. */
@Composable
private fun RenderScaleRow(launcher: LauncherController, changes: Int, onDone: (GameGraphicsPresets.Result) -> Unit) {
    val context = LocalContext.current
    val root = launcher.gamePath.takeIf { it.isNotBlank() }?.let(::File) ?: return
    val product = launcher.files.product ?: return
    val scale by produceState<Float?>(null, root, product, changes) { value = withContext(Dispatchers.IO) { GameGraphicsPresets.renderScale(context, root, product) } }

    Text(stringResource(R.string.fw_render_scale), style = Fw.Text.copy(fontWeight = FontWeight(500)))
    FwSegmented(
        options = GameGraphicsPresets.RENDER_SCALES.map { "${(it * 100).roundToInt()}%" },
        selected = GameGraphicsPresets.RENDER_SCALES.indexOf(scale),
        onSelect = { launcher.applyRenderScale(GameGraphicsPresets.RENDER_SCALES[it], onDone) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun GamePresetSection(launcher: LauncherController) {
    val context = LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    var appliedPreset by remember { mutableStateOf(GameGraphicsPresets.lastApplied(context)) }
    var result by remember { mutableStateOf<GameGraphicsPresets.Result?>(null) }
    var changes by remember { mutableIntStateOf(0) }
    var appliedText by remember { mutableIntStateOf(R.string.fw_preset_applied) }

    FwSection(stringResource(R.string.fw_preset_section)) {
        FwSettingRow(
            title = stringResource(R.string.fw_preset_dialog_title),
            subtitle = stringResource(R.string.fw_preset_settings_subtitle),
            onClick = { showDialog = true },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                appliedPreset?.let { Text(presetTitle(it), style = Fw.Data.copy(color = Fw.Bone)) }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Fw.Ash)
            }
        }

        RenderScaleRow(launcher, changes) {
            result = it
            appliedText = R.string.fw_render_scale_applied
            changes++
        }

        when (result) {
            null -> Unit
            GameGraphicsPresets.Result.FAILED -> Text(stringResource(R.string.fw_preset_failed), style = Fw.Secondary.copy(color = Fw.Warn))
            else -> Text(stringResource(appliedText), style = Fw.Secondary.copy(color = Fw.Brass))
        }
    }

    val overridden = if (showDialog) presetOverridden(launcher.gameFolder()) else null
    if (overridden != null) {
        GraphicsPresetDialog(
            gpu = launcher.gpu,
            confirmLabel = stringResource(R.string.fw_preset_apply),
            dismissLabel = stringResource(R.string.fw_cancel),
            onApply = { preset ->
                showDialog = false
                launcher.applyGraphicsPreset(preset) {
                    result = it
                    appliedText = R.string.fw_preset_applied
                    changes++
                    appliedPreset = GameGraphicsPresets.lastApplied(context)
                }
            },
            onDismiss = { showDialog = false },
            overridden = overridden,
        )
    }
}

/** Settings, Resolution: the game's screen size, from the device profile or picked here. */
@Composable
private fun ResolutionSection(launcher: LauncherController) {
    val context = LocalContext.current
    var current by remember { mutableStateOf(RenderSizes.selected) }
    FwSection(stringResource(R.string.fw_resolution)) {
        Text(stringResource(R.string.fw_the_size_the_game_runs_at_higher), style = Fw.Secondary)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RenderSize.entries.forEach { r ->
                val result = remember(r) { fitScreenSizeToWindow(context, launcher.gpu.screenSize, r) }
                FwRow(selected = r == current, onClick = {
                    RenderSizes.save(context, r)
                    current = r
                }) {
                    Text(if (r == RenderSize.AUTO) stringResource(R.string.fw_automatic_for_this_device) else r.label, style = Fw.Text, modifier = Modifier.weight(1f))
                    Text(result, style = Fw.Data.copy(color = Fw.Ash))
                    if (r == current) Text(stringResource(R.string.fw_selected), style = Fw.Data.copy(color = Fw.Brass))
                }
            }
        }
    }
}

/** Settings, Frame generation: on or off, the engine, and for LSFG the player's own Lossless.dll. */
@Composable
private fun FrameGenerationSection(gpu: GpuProfile) {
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
        }
    }
    FwSection(stringResource(R.string.fw_frame_generation)) {
        FwSegmented(listOf(stringResource(R.string.fw_on), stringResource(R.string.fw_off)), if (enabled) 0 else 1, {
            enabled = it == 0
            FrameGeneration.setEnabled(context, enabled)
        }, Modifier.fillMaxWidth())

        if (showsNotSnapdragonNotice(gpu, "${DebugReport.soc} ${android.os.Build.HARDWARE}")) {
            Text(stringResource(R.string.fw_frame_generation_not_snapdragon), style = Fw.Secondary.copy(color = Fw.Warn))
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FrameGenEngine.entries.forEach { option ->
                FwRow(selected = engine == option, compact = true, onClick = {
                    FrameGeneration.setEngine(context, option)
                    engine = option
                }) {
                    Column(Modifier.weight(1f)) {
                        Text(option.label, style = Fw.Text)
                        Text(stringResource(if (option == FrameGenEngine.LSFG) R.string.fw_frame_gen_lsfg_line else R.string.fw_frame_gen_free_line), style = Fw.Secondary)
                    }
                    if (engine == option) Text(stringResource(R.string.fw_selected), style = Fw.Data.copy(color = Fw.Brass))
                }
            }
        }
        if (engine != FrameGenEngine.LSFG) return@FwSection

        Text(stringResource(R.string.fw_frame_generation_explanation), style = Fw.Secondary)
        if (hasDll) {
            val usable = remember(hasDll, message) { FrameGeneration.hasShaders(context) }
            if (usable) {
                Text(stringResource(R.string.fw_lossless_dll_added_a_change_applies_the), style = Fw.Data)
            } else {
                Text(stringResource(R.string.fw_frame_generation_missing_shaders), style = Fw.Secondary.copy(color = Fw.Warn))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FwButton(stringResource(R.string.fw_choose_another_file), { picker.launch(arrayOf("*/*")) }, kind = FwButtonKind.Ghost)
                FwButton(stringResource(R.string.fw_remove), {
                    FrameGeneration.remove(context)
                    hasDll = false
                    enabled = FrameGeneration.isEnabled(context)
                }, kind = FwButtonKind.Ghost)
            }
        } else {
            FwButton(stringResource(R.string.fw_choose_lossless_dll), { picker.launch(arrayOf("*/*")) }, kind = FwButtonKind.Ghost)
        }
        message?.let { Text(it, style = Fw.Secondary.copy(color = Fw.Warn)) }
    }
}

@Composable
private fun BatterySaverSection() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(TouchSettings.batterySaver(context)) }
    var seconds by remember { mutableStateOf(TouchSettings.idleSeconds(context)) }
    var thermal by remember { mutableStateOf(TouchSettings.thermalProtection(context)) }
    fun change(next: Boolean) {
        on = next
        TouchSettings.setBatterySaver(context, next)
    }
    fun changeThermal(next: Boolean) {
        thermal = next
        TouchSettings.setThermalProtection(context, next)
    }
    FwSection(stringResource(R.string.fw_battery)) {
        Text(stringResource(R.string.fw_battery_saver_hint), style = Fw.Secondary)
        FwSettingRow(title = stringResource(R.string.fw_battery_saver), onClick = { change(!on) }) {
            FwSwitch(on, { change(it) }, enabled = true)
        }
        FwSettingRow(title = stringResource(R.string.fw_battery_idle_after), modifier = if (on) Modifier else Modifier.alpha(0.4f)) {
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
                modifier = Modifier.width(200.dp),
            )
        }
        FwSettingRow(
            title = stringResource(R.string.fw_thermal_protection),
            subtitle = stringResource(R.string.fw_thermal_protection_hint),
            onClick = { changeThermal(!thermal) },
        ) {
            FwSwitch(thermal, { changeThermal(it) }, enabled = true)
        }
    }
}
