package app.gamenative.wow.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.DriverKind
import app.gamenative.wow.GAMENATIVE_WRAPPER
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.GraphicsOption
import app.gamenative.wow.GraphicsTuning
import app.gamenative.wow.GraphicsWrapper
import app.gamenative.wow.resolveGraphics
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwSegmented
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.theme.Fw
import com.winlator.core.envvars.EnvVars

/**
 * Settings, Graphics, Driver, Fine tuning: what the next launch will use, and overrides for this driver and wrapper.
 * It reads the same plan as the launch, and lists only the options that plan accepts. [beside] is the card before its own.
 */
@Composable
internal fun AdvancedGraphicsSection(gpu: GpuProfile, driver: String?, wrapper: GraphicsWrapper, beside: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    val saved = GraphicsTuning.load(context)
    val plan = remember(gpu, driver, wrapper, saved) { resolveGraphics(context, gpu, driver, wrapper) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CardGrid(listOfNotNull(beside, @Composable {
            FwSettingRow(title = stringResource(R.string.fw_fine_tuning), onClick = { open = !open }, icon = FwIcons.Tune, card = true) {
                Text(
                    if (plan.overrides.isEmpty()) stringResource(R.string.fw_wrapper_automatic) else stringResource(R.string.fw_fine_tuning_changed, plan.overrides.size),
                    style = Fw.Data.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight(600)),
                )
                Icon(FwIcons.Next, contentDescription = null, tint = Fw.Bone, modifier = Modifier.size(18.dp).rotate(if (open) 90f else 0f))
            }
        }))
        if (open) {
            val driverName = if (plan.driver == GraphicsDrivers.SYSTEM) driverTitle(plan.driver) else plan.driver
            val wrapperName = stringResource(if (plan.wrapper == GAMENATIVE_WRAPPER) R.string.fw_wrapper_gamenative else R.string.fw_wrapper_standard)
            val flags = remember(plan) { EnvVars(plan.env).get("TU_DEBUG") }
            Text(stringResource(R.string.fw_tuning_gpu, gpu.label), style = Fw.Data)
            Text(stringResource(R.string.fw_tuning_driver, driverName, wrapperName), style = Fw.Data)
            Text(stringResource(R.string.fw_tuning_dxvk, plan.dxvk), style = Fw.Data)
            if (flags.isNotEmpty()) Text(stringResource(R.string.fw_tuning_flags, flags), style = Fw.Data)
            if (plan.kind == DriverKind.PANVK) Text(stringResource(R.string.fw_tuning_panvk), style = Fw.Secondary)
            Text(stringResource(R.string.fw_tuning_explanation), style = Fw.Secondary)
            GraphicsOption.entries.forEach { option ->
                val values = plan.choices[option].orEmpty()
                if (values.isNotEmpty()) {
                    val choices = listOf<String?>(null) + values
                    TuningRow(
                        title = option.title,
                        detail = option.detail,
                        labels = choices.map { stringResource(valueLabel(option, it)) },
                        selected = choices.indexOf(plan.overrides[option]),
                        onSelect = {
                            GraphicsTuning.choose(context, option, choices[it])
                            NextPlay.pending = true
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TuningRow(@StringRes title: Int, @StringRes detail: Int, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Fw.Dialog, Fw.RowShape).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(title), style = Fw.Heading.copy(fontSize = 14.sp, lineHeight = 18.sp))
        Text(stringResource(detail), style = Fw.Secondary)
        FwSegmented(options = labels, selected = selected, onSelect = onSelect, modifier = Modifier.fillMaxWidth(), track = false)
    }
}

private val GraphicsOption.title: Int
    get() = when (this) {
        GraphicsOption.RENDER -> R.string.fw_tuning_render
        GraphicsOption.LRZ -> R.string.fw_tuning_lrz
        GraphicsOption.UBWC -> R.string.fw_tuning_ubwc
        GraphicsOption.BCN -> R.string.fw_tuning_bcn
        GraphicsOption.TEXTURE_CACHE -> R.string.fw_tuning_texture_cache
        GraphicsOption.MEMORY -> R.string.fw_tuning_memory
        GraphicsOption.SHADER_CACHE -> R.string.fw_tuning_shader_cache
        GraphicsOption.SHADER_HUD -> R.string.fw_tuning_shader_hud
        GraphicsOption.DXVK -> R.string.fw_tuning_dxvk_choice
    }

private val GraphicsOption.detail: Int
    get() = when (this) {
        GraphicsOption.RENDER -> R.string.fw_tuning_render_detail
        GraphicsOption.LRZ -> R.string.fw_tuning_lrz_detail
        GraphicsOption.UBWC -> R.string.fw_tuning_ubwc_detail
        GraphicsOption.BCN -> R.string.fw_tuning_bcn_detail
        GraphicsOption.TEXTURE_CACHE -> R.string.fw_tuning_texture_cache_detail
        GraphicsOption.MEMORY -> R.string.fw_tuning_memory_detail
        GraphicsOption.SHADER_CACHE -> R.string.fw_tuning_shader_cache_detail
        GraphicsOption.SHADER_HUD -> R.string.fw_tuning_shader_hud_detail
        GraphicsOption.DXVK -> R.string.fw_tuning_dxvk_choice_detail
    }

@StringRes
private fun valueLabel(option: GraphicsOption, value: String?): Int = when (value) {
    null -> if (option == GraphicsOption.SHADER_HUD) R.string.fw_off else R.string.fw_wrapper_automatic
    "on" -> R.string.fw_on
    "sysmem" -> R.string.fw_tuning_sysmem
    "gmem" -> R.string.fw_tuning_gmem
    "full" -> R.string.fw_tuning_always
    "standard" -> R.string.fw_wrapper_standard
    "patched" -> R.string.fw_tuning_dxvk_patched
    "1024" -> R.string.fw_tuning_memory_1024
    "1536" -> R.string.fw_tuning_memory_1536
    "2048" -> R.string.fw_tuning_memory_2048
    "3072" -> R.string.fw_tuning_memory_3072
    "4096" -> R.string.fw_tuning_memory_4096
    else -> R.string.fw_off
}
