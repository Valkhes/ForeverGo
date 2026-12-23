package app.gamenative.wow.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.gamenative.R
import app.gamenative.ui.screen.wow.ADRENO_8XX_DRIVER
import app.gamenative.ui.screen.wow.DEFAULT_DRIVER
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.DriverKind
import app.gamenative.wow.GAMENATIVE_WRAPPER
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.GraphicsPlan
import app.gamenative.wow.GraphicsWrapper
import app.gamenative.wow.TurnipCatalog
import app.gamenative.wow.releaseDate
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwGroup
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwPickCard
import app.gamenative.wow.ui.components.FwProgress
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
    GraphicsDrivers.SYSTEM -> stringResource(R.string.fw_driver_phone)
    GraphicsDrivers.PANVK -> stringResource(R.string.fw_panvk_experimental, name)
    DEFAULT_DRIVER -> stringResource(R.string.fw_driver_turnip)
    ADRENO_8XX_DRIVER -> stringResource(R.string.fw_driver_v32)
    TurnipCatalog.PREVIOUS_NAME -> stringResource(R.string.fw_driver_v32_first)
    GraphicsDrivers.V32_FGFIX -> stringResource(R.string.fw_driver_v32_patched)
    "Turnip Gen8 V38" -> stringResource(R.string.fw_driver_v38)
    "Turnip Gen8 V41" -> stringResource(R.string.fw_driver_v41)
    else -> name
}

@Composable
internal fun driverNote(name: String): String = stringResource(
    when (name) {
        GraphicsDrivers.SYSTEM -> R.string.fw_driver_note_phone
        GraphicsDrivers.PANVK -> R.string.fw_selector_panvk_note
        DEFAULT_DRIVER -> R.string.fw_driver_note_tuned
        ADRENO_8XX_DRIVER -> R.string.fw_driver_note_tuned
        TurnipCatalog.PREVIOUS_NAME -> R.string.fw_driver_note_first
        GraphicsDrivers.V32_FGFIX -> R.string.fw_driver_note_patched
        "Turnip Gen8 V38" -> R.string.fw_driver_note_newer
        "Turnip Gen8 V41" -> R.string.fw_driver_note_newest
        "Turnip v27.0.0-R1" -> R.string.fw_driver_note_newer
        "Turnip v27.0.0-R4" -> R.string.fw_driver_note_newest
        "Rutabaga-26.10.10" -> R.string.fw_selector_rutabaga_note
        else -> R.string.fw_driver_note_added
    },
)

/** When a catalog build came out, where that's known. */
@Composable
internal fun releaseLine(build: TurnipCatalog.Build): String? =
    releaseDate(build.name)?.let { stringResource(R.string.fw_selector_released, it.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))) }

/** What Play will use, next to what Automatic would pick. */
@Composable
internal fun NextLaunchSection(gpu: GpuProfile, next: GraphicsPlan, automatic: GraphicsPlan, wrapper: GraphicsWrapper, driver: String?) {
    FwSection(stringResource(R.string.fw_selector_next_launch)) {
        FwGroup {
            NextLaunchRow(
                stringResource(R.string.fw_selector_wrapper), wrapperTitle(next.wrapper), wrapperTitle(automatic.wrapper),
                manual = wrapper != GraphicsWrapper.AUTO, gpu = gpu, icon = FwIcons.Addons,
            )

            NextLaunchRow(
                stringResource(R.string.fw_selector_driver), driverTitle(next.driver), driverTitle(automatic.driver),
                manual = driver != null, gpu = gpu, icon = FwIcons.Chip,
            )

            if (next.kind == DriverKind.PANVK) NoteRow(stringResource(R.string.fw_selector_panvk_fallback))
        }
    }
}

@Composable
private fun NextLaunchRow(title: String, value: String, recommended: String, manual: Boolean, gpu: GpuProfile, icon: ImageVector) {
    val subtitle = if (manual) stringResource(R.string.fw_selector_your_choice, recommended) else stringResource(R.string.fw_selector_automatic_for, gpu.label.ifBlank { gpu.edition })
    FwSettingRow(title, subtitle = subtitle, icon = icon, value = value)
}

/** A driver that can be picked. Remove stands beside the card, so a controller reaches both. */
@Composable
internal fun DriverChoice(title: String, line: String, selected: Boolean, onSelect: () -> Unit, onRemove: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FwPickCard(title, selected, onSelect, Modifier.weight(1f).fillMaxHeight(), icon = FwIcons.Chip, line = line)

        onRemove?.let { RemoveButton(title, it) }
    }
}

/** A driver to download: the whole card asks first. */
@Composable
internal fun DriverDownload(title: String, line: String, enabled: Boolean, loading: Boolean, onClick: () -> Unit) {
    // Dimmed while another one loads, but not the one that does.
    FwSettingRow(title, subtitle = line, icon = FwIcons.Chip, card = true, enabled = enabled || loading, onClick = onClick.takeIf { enabled }) {
        if (loading) {
            FwProgress(null, Modifier.width(56.dp))
        } else {
            Icon(FwIcons.Download, contentDescription = stringResource(R.string.fw_turnip_download), tint = Fw.Sky, modifier = Modifier.size(22.dp))
        }
    }
}

/** An installed driver this device can't run: it can only be removed. */
@Composable
internal fun UnusableDriver(title: String, line: String, onRemove: () -> Unit) = FwSettingRow(title, subtitle = line, icon = FwIcons.Chip, card = true) { RemoveButton(title, onRemove) }

@Composable
private fun RemoveButton(driver: String, onClick: () -> Unit) {
    val label = "${stringResource(R.string.fw_remove)}, $driver"
    FwButton(stringResource(R.string.fw_remove), onClick, Modifier.semantics { contentDescription = label }, kind = FwButtonKind.Danger, small = true)
}
