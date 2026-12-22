package app.gamenative.wow.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.components.fwFocus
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
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
            WarningLine(stringResource(R.string.fw_selector_panvk_fallback))
        }
    }
}

@Composable
private fun NextLaunchRow(title: String, value: String, recommended: String, manual: Boolean, gpu: GpuProfile) {
    FwSettingRow(
        title = title,
        subtitle = if (manual) stringResource(R.string.fw_selector_your_choice, recommended)
            else stringResource(R.string.fw_selector_automatic_for, gpu.label.ifBlank { gpu.edition }),
        card = true,
    ) {
        Text(value, style = Fw.Text, textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 260.dp))
    }
}

/** A driver that can be picked. Remove stands beside the card, so a controller reaches both. */
@Composable
internal fun DriverChoice(title: String, line: String, selected: Boolean, onSelect: () -> Unit, onRemove: (() -> Unit)? = null) {
    val interaction = remember { MutableInteractionSource() }
    val pick = Modifier
        .fwFocus(interaction, Fw.RowShape, lift = false)
        .selectable(selected = selected, role = Role.RadioButton, interactionSource = interaction, indication = null, onClick = onSelect)
    DriverCard(title, line, pick, selected = selected, onRemove = onRemove)
}

/** A driver to download: the whole card asks first. */
@Composable
internal fun DriverDownload(title: String, line: String, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val open = Modifier
        .fwFocus(interaction, Fw.RowShape, lift = false)
        .clickable(enabled = enabled, role = Role.Button, interactionSource = interaction, indication = null, onClick = onClick)
    DriverCard(title, line, open, icon = FwIcons.Download, iconColor = if (enabled) Color(0xFF8FD6EE) else Fw.Disabled)
}

/** An installed driver this device can't run: it can only be removed. */
@Composable
internal fun UnusableDriver(title: String, line: String, onRemove: () -> Unit) = DriverCard(title, line, lineColor = Fw.Warn, onRemove = onRemove)

@Composable
private fun DriverCard(
    title: String,
    line: String,
    activate: Modifier = Modifier,
    selected: Boolean = false,
    lineColor: Color = Fw.Ash,
    icon: ImageVector? = null,
    iconColor: Color = Fw.Bone,
    onRemove: (() -> Unit)? = null,
) {
    val ink = if (selected) Fw.BrassInk else Fw.Bone
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .heightIn(min = 52.dp)
                .background(if (selected) Fw.Brass else Fw.Dialog, Fw.RowShape)
                .then(activate)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (selected) Icon(FwIcons.Check, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = Fw.Heading.copy(fontSize = 14.sp, lineHeight = 18.sp, color = ink))
                Text(line, style = Fw.Secondary.copy(fontSize = 12.sp, lineHeight = 16.sp, color = if (selected) ink else lineColor))
            }
            icon?.let { Icon(it, contentDescription = stringResource(R.string.fw_turnip_download), tint = iconColor, modifier = Modifier.size(22.dp)) }
        }

        onRemove?.let {
            val label = "${stringResource(R.string.fw_remove)}, $title"
            FwButton(stringResource(R.string.fw_remove), it, Modifier.semantics { contentDescription = label }, kind = FwButtonKind.Ghost)
        }
    }
}
