package app.gamenative.wow.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gamenative.R
import app.gamenative.ui.screen.wow.ADRENO_8XX_DRIVER
import app.gamenative.ui.screen.wow.DEFAULT_DRIVER
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.DriverKind
import app.gamenative.wow.DriverOrigin
import app.gamenative.wow.GAMENATIVE_WRAPPER
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.GraphicsPlan
import app.gamenative.wow.GraphicsWrapper
import app.gamenative.wow.TurnipCatalog
import app.gamenative.wow.releaseDate
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.theme.Fw
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Why Automatic stays on the System driver for this profile, when a known Turnip problem is the reason. */
@StringRes
internal fun driverCaution(gpu: GpuProfile): Int? = when (gpu) {
    GpuProfile.QUEST -> R.string.fw_selector_quest_caution
    GpuProfile.ADRENO_722 -> R.string.fw_selector_722_caution
    GpuProfile.ADRENO_85X -> R.string.fw_selector_85x_caution
    else -> null
}

@Composable
internal fun wrapperTitle(id: String): String =
    stringResource(if (id.equals(GAMENATIVE_WRAPPER, true)) R.string.fw_wrapper_gamenative else R.string.fw_wrapper_standard)

/** A readable name for the drivers the app knows. Anything else keeps its installed ID. */
@Composable
internal fun driverTitle(name: String): String = when (name) {
    GraphicsDrivers.SYSTEM -> stringResource(R.string.fw_graphics_driver_system)
    GraphicsDrivers.PANVK -> stringResource(R.string.fw_panvk_experimental, name)
    DEFAULT_DRIVER -> stringResource(R.string.fw_selector_turnip_default)
    ADRENO_8XX_DRIVER -> stringResource(R.string.fw_selector_turnip_v32)
    TurnipCatalog.PREVIOUS_NAME -> stringResource(R.string.fw_selector_turnip_v32_original)
    GraphicsDrivers.V32_FGFIX -> stringResource(R.string.fw_selector_turnip_v32_fgfix)
    else -> name
}

@Composable
internal fun driverNote(name: String): String = stringResource(
    when (name) {
        GraphicsDrivers.SYSTEM -> R.string.fw_selector_system_note
        GraphicsDrivers.PANVK -> R.string.fw_selector_panvk_note
        DEFAULT_DRIVER -> R.string.fw_selector_turnip_default_note
        ADRENO_8XX_DRIVER -> R.string.fw_selector_v32_note
        TurnipCatalog.PREVIOUS_NAME -> R.string.fw_turnip_previous
        GraphicsDrivers.V32_FGFIX -> R.string.fw_selector_fgfix_note
        "Turnip Gen8 V38" -> R.string.fw_selector_v38_note
        "Turnip Gen8 V41" -> R.string.fw_selector_v41_note
        "Turnip v27.0.0-R1" -> R.string.fw_selector_r1_note
        "Turnip v27.0.0-R4" -> R.string.fw_selector_r4_note
        "Rutabaga-26.10.10" -> R.string.fw_selector_rutabaga_note
        else -> R.string.fw_selector_imported_note
    },
)

@Composable
internal fun originLabel(origin: DriverOrigin): String = stringResource(
    when (origin) {
        DriverOrigin.BUNDLED -> R.string.fw_selector_bundled
        DriverOrigin.DOWNLOADED -> R.string.fw_selector_downloaded
        DriverOrigin.IMPORTED -> R.string.fw_selector_imported
        DriverOrigin.SYSTEM -> R.string.fw_selector_system
    },
)

/** Who published a catalog build and, where it's known, when. */
@Composable
internal fun buildDetails(build: TurnipCatalog.Build): List<String> {
    val date = releaseDate(build.name)?.let {
        stringResource(R.string.fw_selector_released, it.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
    }
    return listOfNotNull(stringResource(R.string.fw_turnip_source, build.source), date)
}

/** What Play will use, next to what Automatic would pick. */
@Composable
internal fun NextLaunchSection(gpu: GpuProfile, next: GraphicsPlan, automatic: GraphicsPlan, wrapper: GraphicsWrapper, driver: String?) {
    FwSection(stringResource(R.string.fw_selector_next_launch)) {
        Column {
            NextLaunchRow(
                stringResource(R.string.fw_selector_wrapper), wrapperTitle(next.wrapper), wrapperTitle(automatic.wrapper),
                manual = wrapper != GraphicsWrapper.AUTO, gpu = gpu,
            )
            NextLaunchRow(
                stringResource(R.string.fw_selector_driver), driverTitle(next.driver), driverTitle(automatic.driver),
                manual = driver != null, gpu = gpu,
            )
        }
        if (next.kind == DriverKind.PANVK) {
            Text(stringResource(R.string.fw_selector_panvk_fallback), style = Fw.Secondary.copy(color = Fw.Warn))
        }
    }
}

@Composable
private fun NextLaunchRow(title: String, value: String, recommended: String, manual: Boolean, gpu: GpuProfile) {
    FwSettingRow(
        title = title,
        subtitle = if (manual) stringResource(R.string.fw_selector_your_choice, recommended)
            else stringResource(R.string.fw_selector_automatic_for, gpu.label.ifBlank { gpu.edition }),
    ) {
        Text(value, style = Fw.Text, textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 260.dp))
    }
}

@Composable
internal fun DriverChoice(
    title: String,
    details: List<String>,
    note: String?,
    selected: Boolean,
    onSelect: () -> Unit,
    action: @Composable RowScope.() -> Unit = {},
) {
    FwRow(selected = selected, onClick = onSelect) {
        DriverText(title, details, note, Modifier.weight(1f))
        action()
        if (selected) Text(stringResource(R.string.fw_selected), style = Fw.Data.copy(color = Fw.Brass))
    }
}

/** An installable or unusable driver: the same text as a choice, but nothing to select. */
@Composable
internal fun DriverEntry(title: String, details: List<String>, note: String?, action: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DriverText(title, details, note, Modifier.weight(1f))
        action()
    }
}

@Composable
private fun DriverText(title: String, details: List<String>, note: String?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = Fw.Text)
        if (note != null) Text(note, style = Fw.Secondary)
        if (details.isNotEmpty()) Text(details.joinToString(" · "), style = Fw.Data.copy(color = Fw.Ash))
    }
}
