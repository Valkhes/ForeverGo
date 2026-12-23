package app.gamenative.ui.component

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.ui.util.ScreenEffectsConfig
import app.gamenative.ui.util.applyScreenEffectsConfig
import app.gamenative.ui.util.loadScreenEffectsConfig
import app.gamenative.ui.util.persistScreenEffectsConfig
import app.gamenative.utils.BrightnessManager
import app.gamenative.wow.ui.components.ArtImage
import app.gamenative.wow.ui.components.ForeverArt
import app.gamenative.wow.ui.components.FwGroup
import app.gamenative.wow.ui.components.FwIconButton
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwSegmented
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.components.FwSwitchRow
import app.gamenative.wow.ui.components.ShrinkText
import app.gamenative.wow.ui.components.fwCard
import app.gamenative.wow.ui.components.fwFocus
import app.gamenative.wow.ui.theme.Fw
import com.winlator.container.Container
import com.winlator.renderer.GLRenderer
import com.winlator.renderer.VulkanRenderer
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val SCREEN_EFFECT_PERCENT_STEP = 5f
private const val SCREEN_EFFECT_GAMMA_STEP = 0.1f

private fun scalingModeLabelRes(mode: Int): Int = when (mode) {
    ScreenEffectsConfig.SCALING_MODE_NEAREST -> R.string.screen_effects_scaling_mode_nearest
    ScreenEffectsConfig.SCALING_MODE_LINEAR -> R.string.screen_effects_scaling_mode_linear
    ScreenEffectsConfig.SCALING_MODE_FILL -> R.string.screen_effects_scaling_mode_fill
    ScreenEffectsConfig.SCALING_MODE_STRETCH -> R.string.screen_effects_scaling_mode_stretch
    ScreenEffectsConfig.SCALING_MODE_FSR -> R.string.screen_effects_scaling_mode_fsr
    ScreenEffectsConfig.SCALING_MODE_FSR_ASPECT -> R.string.screen_effects_scaling_mode_fsr_aspect
    ScreenEffectsConfig.SCALING_MODE_DLS -> R.string.screen_effects_scaling_mode_dls
    else -> R.string.fw_off
}

private val GL_UPSCALING_MODES = listOf(
    ScreenEffectsConfig.SCALING_MODE_NONE,
    ScreenEffectsConfig.SCALING_MODE_FSR,
    ScreenEffectsConfig.SCALING_MODE_FSR_ASPECT,
)
internal val VULKAN_UPSCALING_MODES = GL_UPSCALING_MODES + ScreenEffectsConfig.SCALING_MODE_DLS
private val BASIC_MODES = listOf(
    ScreenEffectsConfig.SCALING_MODE_NEAREST,
    ScreenEffectsConfig.SCALING_MODE_LINEAR,
    ScreenEffectsConfig.SCALING_MODE_FILL,
    ScreenEffectsConfig.SCALING_MODE_STRETCH,
)

/** The modes whose shader reads the sharpness level. */
private val SHARPENING_MODES = VULKAN_UPSCALING_MODES - ScreenEffectsConfig.SCALING_MODE_NONE

@Composable
private fun DisplayBrightnessRow() {
    val context = LocalContext.current
    val activity = remember(context) { BrightnessManager.findActivity(context) }
    // Without an Activity there is no window brightness target to control.
    if (activity == null) return
    var displayBrightness by remember(activity) {
        mutableFloatStateOf(BrightnessManager.readDisplayBrightness(activity))
    }

    DisposableEffect(activity) {
        val contentResolver = activity.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                displayBrightness = BrightnessManager.readDisplayBrightness(activity)
            }
        }

        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
            false,
            observer,
        )
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE),
            false,
            observer,
        )

        onDispose {
            contentResolver.unregisterContentObserver(observer)
        }
    }

    fun setDisplayBrightness(value: Float) {
        val next = BrightnessManager.snapDisplayBrightness(value)
        displayBrightness = next
        BrightnessManager.applyDisplayBrightness(activity, next)
    }

    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(FwIcons.Brightness, contentDescription = null, tint = Fw.Ash, modifier = Modifier.size(20.dp))
        QuickMenuSlider(
            label = stringResource(R.string.display_brightness),
            value = displayBrightness,
            range = BrightnessManager.DISPLAY_BRIGHTNESS_MIN..BrightnessManager.DISPLAY_BRIGHTNESS_MAX,
            step = BrightnessManager.DISPLAY_BRIGHTNESS_STEP,
            onChange = ::setDisplayBrightness,
            valueLabel = stringResource(R.string.performance_hud_percentage_value, (displayBrightness * 100f).roundToInt()),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun GLPicturePage(nav: QuickMenuNav, renderer: GLRenderer, container: Container?) {
    var config by remember(renderer, container) { mutableStateOf(loadScreenEffectsConfig(container)) }
    LaunchedEffect(config) { applyScreenEffectsConfig(renderer, config) }
    SavePicture(config, container)
    PicturePage(nav, config, { config = it }, GL_UPSCALING_MODES, hasNatural = false)
}

@Composable
internal fun VulkanPicturePage(nav: QuickMenuNav, renderer: VulkanRenderer, container: Container?) {
    var config by remember(renderer, container) { mutableStateOf(loadScreenEffectsConfig(container)) }
    LaunchedEffect(config) { applyScreenEffectsConfig(renderer, config) }
    SavePicture(config, container)
    PicturePage(nav, config, { config = it }, VULKAN_UPSCALING_MODES, hasNatural = true)
}

/** The picture changes at once; the disk waits until the player stops changing it or leaves the page. */
@Composable
private fun SavePicture(config: ScreenEffectsConfig, container: Container?) {
    val shown by rememberUpdatedState(config)
    var saved by remember(container) { mutableStateOf(config) }
    fun save() {
        if (shown == saved) return
        saved = shown
        persistScreenEffectsConfig(container, shown)
        container?.saveData()
    }

    LaunchedEffect(config) {
        delay(300)
        save()
    }
    DisposableEffect(container) { onDispose(::save) }
}

@Composable
internal fun PicturePage(nav: QuickMenuNav, config: ScreenEffectsConfig, onChange: (ScreenEffectsConfig) -> Unit, upscalingModes: List<Int>, hasNatural: Boolean) = QuickMenuPageFrame(
    title = stringResource(R.string.fw_qm_picture),
    nav = nav,
    action = { FwIconButton(FwIcons.FixStick, stringResource(R.string.fw_qm_picture_reset), { onChange(ScreenEffectsConfig()) }) },
) {
    FwGroup {
        DisplayBrightnessRow()

        // One choice of eight, in two lines.
        Column(Modifier.padding(bottom = 4.dp)) {
            FwSettingRow(stringResource(R.string.fw_qm_scaling), icon = FwIcons.RenderScale)

            listOf(upscalingModes, BASIC_MODES).forEach { modes ->
                FwSegmented(modes.map { stringResource(scalingModeLabelRes(it)) }, modes.indexOf(config.scalingMode), { onChange(config.copy(scalingMode = modes[it])) }, Modifier.padding(horizontal = 14.dp), track = false)
            }
        }
    }

    Looks(config, onChange, hasNatural)

    QuickMenuExpander(stringResource(R.string.fw_qm_fine_tune)) { FineTune(config, onChange) }
}

/**
 * Vivid, Toon, CRT and NTSC go on top of each other and of any scaling. Natural is stored as a scaling mode, so it takes
 * the place of one.
 */
@Composable
private fun Looks(config: ScreenEffectsConfig, onChange: (ScreenEffectsConfig) -> Unit, hasNatural: Boolean) {
    val natural = config.scalingMode == ScreenEffectsConfig.SCALING_MODE_NATURAL
    val withoutNatural = if (natural) ScreenEffectsConfig.SCALING_MODE_NONE else config.scalingMode
    val cards = buildList<@Composable (Modifier) -> Unit> {
        add { modifier ->
            val none = !natural && !config.enableVivid && !config.enableToon && !config.enableCRT && !config.enableNTSC
            LookCard(R.string.fw_qm_look_none, none, { onChange(config.copy(scalingMode = withoutNatural, enableVivid = false, enableToon = false, enableCRT = false, enableNTSC = false)) }, modifier, combines = false)
        }
        add { LookCard(R.string.screen_effects_vivid, config.enableVivid, { onChange(config.copy(enableVivid = !config.enableVivid)) }, it, matrix = saturation(1.9f)) }
        if (hasNatural) add { LookCard(R.string.screen_effects_scaling_mode_natural, natural, { onChange(config.copy(scalingMode = if (natural) withoutNatural else ScreenEffectsConfig.SCALING_MODE_NATURAL)) }, it, matrix = WarmMatrix) }
        add { LookCard(R.string.fw_qm_look_toon, config.enableToon, { onChange(config.copy(enableToon = !config.enableToon)) }, it, matrix = saturation(1.7f).apply { timesAssign(contrast(1.5f)) }) }
        add { LookCard(R.string.screen_effects_crt, config.enableCRT, { onChange(config.copy(enableCRT = !config.enableCRT)) }, it, matrix = contrast(1.2f), scanLines = true) }
        add { LookCard(R.string.screen_effects_ntsc, config.enableNTSC, { onChange(config.copy(enableNTSC = !config.enableNTSC)) }, it, matrix = NtscMatrix, scanLines = true) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cards.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { it(Modifier.weight(1f)) }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

private fun saturation(amount: Float) = ColorMatrix().apply { setToSaturation(amount) }

private fun contrast(amount: Float) = ColorMatrix().apply {
    setToScale(amount, amount, amount, 1f)
    (0..2).forEach { this[it, 4] = (1 - amount) * 128 }
}

private val WarmMatrix = ColorMatrix().apply { setToScale(1.1f, 1f, 0.78f, 1f) }
private val NtscMatrix = saturation(1.5f).apply { timesAssign(ColorMatrix().apply { setToScale(1.1f, 0.88f, 1.08f, 1f) }) }

/** The key art in the look's colours. [combines] makes it a switch of its own instead of the one choice. */
@Composable
private fun LookCard(
    @StringRes label: Int,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    combines: Boolean = true,
    matrix: ColorMatrix? = null,
    scanLines: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val activate = if (combines) {
        Modifier.toggleable(value = on, interactionSource = interaction, indication = null, role = Role.Switch) { onClick() }
    } else {
        Modifier.selectable(selected = on, interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick)
    }
    Box(modifier.fwFocus(interaction, Fw.CardShape, lift = false).clip(Fw.CardShape).fwCard(on).then(activate)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(start = 1.dp, end = 1.dp, top = 1.dp).fillMaxWidth().height(42.dp).then(if (scanLines) Modifier.scanLines() else Modifier).clipToBounds()) {
                ArtImage(ForeverArt.KEY_ART.url, Modifier.fillMaxSize(), maxWidthPx = PREVIEW_WIDTH, colorFilter = matrix?.let(ColorFilter::colorMatrix))
            }

            ShrinkText(stringResource(label), Fw.Heading.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight(630)), Modifier.padding(horizontal = 4.dp, vertical = 5.dp))
        }

        if (on) Icon(FwIcons.Checked, contentDescription = null, tint = Fw.Sky, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(15.dp).background(Fw.Ground, CircleShape))
    }
}

/** The size the app's background has too, so the picture is there already. */
private const val PREVIEW_WIDTH = 640

private fun Modifier.scanLines() = drawWithContent {
    drawContent()
    val line = 1.dp.toPx()
    var y = line / 2
    while (y < size.height) {
        drawLine(Color.Black.copy(alpha = 0.45f), Offset(0f, y), Offset(size.width, y), line)
        y += 3 * line
    }
}

@Composable
private fun FineTune(config: ScreenEffectsConfig, onChange: (ScreenEffectsConfig) -> Unit) {
    if (config.scalingMode in SHARPENING_MODES) {
        val level = config.fsrSharpnessLevel
        FineTuneSlider(
            label = stringResource(R.string.screen_effects_fsr_sharpness),
            value = level.toFloat(),
            range = ScreenEffectsConfig.FSR_MIN_LEVEL.toFloat()..ScreenEffectsConfig.FSR_MAX_LEVEL.toFloat(),
            step = 1f,
            valueLabel = stringResource(R.string.screen_effects_fsr_sharpness_value, level),
        ) { onChange(config.copy(fsrSharpnessLevel = it.roundToInt())) }
    }

    FineTuneSlider(stringResource(R.string.screen_effects_brightness), config.brightness, -100f..100f, SCREEN_EFFECT_PERCENT_STEP, formatPercent(config.brightness)) { onChange(config.copy(brightness = it)) }

    FineTuneSlider(stringResource(R.string.screen_effects_contrast), config.contrast, -100f..100f, SCREEN_EFFECT_PERCENT_STEP, formatPercent(config.contrast)) { onChange(config.copy(contrast = it)) }

    FineTuneSlider(stringResource(R.string.screen_effects_gamma), config.gamma, 0.5f..2.5f, SCREEN_EFFECT_GAMMA_STEP, String.format("%.2fx", config.gamma)) { onChange(config.copy(gamma = it)) }

    FwSwitchRow(stringResource(R.string.screen_effects_fxaa), config.enableFXAA, { onChange(config.copy(enableFXAA = it)) }, subtitle = stringResource(R.string.fw_qm_fxaa_line))
}

@Composable
private fun FineTuneSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, step: Float, valueLabel: String, onChange: (Float) -> Unit) = QuickMenuLine(label) {
    QuickMenuSlider(label, value, range, step, onChange, valueLabel, Modifier.weight(1f))
}

private fun formatPercent(value: Float): String {
    val rounded = value.toInt()
    return if (rounded > 0) "+${rounded}%" else "${rounded}%"
}
