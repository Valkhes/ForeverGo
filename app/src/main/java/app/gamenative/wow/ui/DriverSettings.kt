package app.gamenative.wow.ui

import android.content.Context
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import kotlinx.coroutines.sync.withLock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.selection.selectableGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester

import app.gamenative.R
import app.gamenative.wow.DriverKind
import app.gamenative.wow.canUsePanVk
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.DriverDevice
import app.gamenative.wow.DriverOrigin
import app.gamenative.wow.driverOrigin
import app.gamenative.wow.TurnipCatalog
import app.gamenative.wow.GraphicsTuning
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.GraphicsWrapper
import app.gamenative.wow.WrapperSettings
import app.gamenative.wow.resolveGraphics
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwSettingRow

/**
 * The drivers on disk, read in one go. Not a data class: every read counts as a change, also when only a receipt or an
 * unusable driver differs.
 */
private class InstalledDrivers(val usable: List<GraphicsDrivers.Driver>, val unusable: List<GraphicsDrivers.Driver>, val receipts: Map<String, String>)

@Volatile
private var cachedInstalledDrivers: Pair<String, InstalledDrivers>? = null

private fun readInstalledDrivers(context: Context, gpu: GpuProfile): InstalledDrivers {
    val dir = GraphicsDrivers.driversDir(context)
    val usable = GraphicsDrivers.list(context, gpu)
    val unusable = GraphicsDrivers.unusable(dir, gpu)
    val receipts = (usable + unusable).filter { it.added }
        .mapNotNull { d -> TurnipCatalog.installed(dir, d.name)?.let { d.name to it } }.toMap()
    return InstalledDrivers(usable, unusable, receipts)
}

/** Settings, Graphics, Driver. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DriverPage(launcher: LauncherController, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gpu = launcher.gpu
    val driversDir = remember { GraphicsDrivers.driversDir(context) }
    val cacheKey = remember(driversDir, gpu) { "${driversDir.path}|${gpu.label}|${gpu.driver}" }
    var wrapper by remember { mutableStateOf(WrapperSettings.chosen(context)) }
    var installed by remember(cacheKey) {
        mutableStateOf(cachedInstalledDrivers?.takeIf { it.first == cacheKey }?.second)
    }
    val drivers = installed?.usable.orEmpty()
    val unusable = installed?.unusable.orEmpty()
    // Installed catalog downloads, by driver ID.
    val receipts = installed?.receipts.orEmpty()
    val refreshLock = remember { Mutex() }
    var savedDriver by remember { mutableStateOf(GraphicsDrivers.chosen(context)) }
    val current = if (installed == null) savedDriver else savedDriver?.takeIf { name -> drivers.any { it.name == name } }
    // The same resolution a launch uses. Advanced options don't change the driver or wrapper.
    val automatic = remember(installed) { resolveGraphics(context, gpu, null, GraphicsWrapper.AUTO) }
    val next = remember(installed, current, wrapper) { resolveGraphics(context, gpu, current, wrapper) }
    var message by remember { mutableStateOf<String?>(null) }
    val pageSize = remember { DriverDevice.current().pageSize }
    val optional = remember(gpu, pageSize) { TurnipCatalog.options(gpu, pageSize) }
    var download by remember { mutableStateOf<TurnipCatalog.Build?>(null) }
    var installing by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<String?>(null) }
    var pendingDriver by rememberSaveable { mutableStateOf<String?>(null) }
    var askReset by remember { mutableStateOf(false) }
    val messageLine = remember { BringIntoViewRequester() }

    // Call after every import, download and removal. They can overlap, so the reads take turns: the last one to finish
    // also started last, and an older read can't replace a newer one.
    suspend fun refreshDrivers() = refreshLock.withLock {
        val loaded = withContext(Dispatchers.IO) { readInstalledDrivers(context, gpu) }
        cachedInstalledDrivers = cacheKey to loaded
        installed = loaded
        savedDriver = GraphicsDrivers.chosen(context)
    }

    LaunchedEffect(cacheKey) { refreshDrivers() }

    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        // Before the first layout there is nothing to scroll to yet.
        withFrameNanos {}
        messageLine.bringIntoView()
    }

    // An added driver runs as native code with the app's access, so picking one always asks first.
    // By name, so the warning also shows when the dialog comes back before the list is read again.
    fun isAdded(name: String?) = name != null && name !in GraphicsDrivers.BUILT_IN

    fun requestDriver(name: String?, confirmed: Boolean = false) {
        message = null
        if (!confirmed && isAdded(name)) return run { pendingDriver = name }
        if (WrapperSettings.chooseDriver(context, gpu, name, confirmed)) {
            savedDriver = name
            NextPlay.pending = true
        } else {
            pendingDriver = name
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val (result, name) = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
                    ?.let { GraphicsDrivers.import(context, it, gpu) } ?: (GraphicsDrivers.ImportResult.FAILED to null)
            }
            message = when (result) {
                GraphicsDrivers.ImportResult.OK -> null
                GraphicsDrivers.ImportResult.INCOMPATIBLE -> context.getString(R.string.fw_driver_incompatible)
                GraphicsDrivers.ImportResult.NEEDS_NEWER_ANDROID -> context.getString(R.string.fw_selector_needs_newer_android)
                GraphicsDrivers.ImportResult.WRONG_ARCHITECTURE -> context.getString(R.string.fw_selector_wrong_architecture)
                GraphicsDrivers.ImportResult.WRONG_PAGE_SIZE -> context.getString(R.string.fw_selector_wrong_page_size)
                GraphicsDrivers.ImportResult.NOT_A_DRIVER -> context.getString(R.string.fw_graphics_driver_invalid)
                GraphicsDrivers.ImportResult.NAME_TAKEN -> context.getString(R.string.fw_graphics_driver_name_taken, name.orEmpty())
                GraphicsDrivers.ImportResult.TOO_LARGE -> context.getString(R.string.fw_graphics_driver_too_large)
                GraphicsDrivers.ImportResult.FAILED -> context.getString(R.string.fw_graphics_driver_read_failed)
            }
            refreshDrivers()
            if (result == GraphicsDrivers.ImportResult.OK && name != null) {
                message = context.getString(R.string.fw_driver_added, name)
            }
        }
    }

    download?.let { build ->
        FwDialog(
            title = driverTitle(build.name),
            message = stringResource(R.string.fw_turnip_confirm, driverTitle(build.name), build.source),
            confirm = stringResource(R.string.fw_turnip_download),
            onConfirm = {
                download = null
                installing = build.name
                message = null
                scope.launch {
                    try {
                        val name = withContext(Dispatchers.IO) {
                            TurnipCatalog.download(driversDir, gpu, build, pageSize)
                        }
                        refreshDrivers()
                        message = if (name != null) context.getString(R.string.fw_driver_added, name)
                            else context.getString(R.string.fw_turnip_failed)
                    } finally {
                        installing = null
                    }
                }
            },
            onDismiss = { download = null },
        )
    }

    removing?.let { name ->
        FwDialog(
            title = stringResource(R.string.fw_selector_remove_title),
            message = if (name == savedDriver) stringResource(R.string.fw_selector_remove_current, driverTitle(name)) else driverTitle(name),
            confirm = stringResource(R.string.fw_remove),
            destructive = true,
            onConfirm = {
                removing = null
                message = null
                if (name == savedDriver) NextPlay.pending = true
                scope.launch {
                    withContext(Dispatchers.IO) { GraphicsDrivers.remove(context, name) }
                    refreshDrivers()
                }
            },
            onDismiss = { removing = null },
        )
    }

    pendingDriver?.let { name ->
        val experimental = WrapperSettings.needsWarning(gpu, name)
        val warnings = listOfNotNull(
            stringResource(R.string.fw_added_driver_warning).takeIf { isAdded(name) },
            stringResource(R.string.fw_experimental_driver_warning).takeIf { experimental },
        )
        FwDialog(
            title = stringResource(if (experimental) R.string.fw_experimental_driver_title else R.string.fw_added_driver_title, name),
            message = warnings.joinToString("\n\n"),
            confirm = stringResource(R.string.fw_enable_driver),
            onConfirm = {
                pendingDriver = null
                requestDriver(name, confirmed = true)
            },
            onDismiss = { pendingDriver = null },
        )
    }

    if (askReset) {
        FwDialog(
            title = stringResource(R.string.fw_selector_reset),
            message = stringResource(R.string.fw_selector_reset_note),
            confirm = stringResource(R.string.fw_driver_reset_all),
            destructive = true,
            onConfirm = {
                askReset = false
                WrapperSettings.reset(context, gpu)
                GraphicsTuning.reset(context)
                wrapper = GraphicsWrapper.AUTO
                savedDriver = null
                message = null
                NextPlay.pending = true
            },
            onDismiss = { askReset = false },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingsPageHeader(stringResource(R.string.fw_selector_driver), onBack) {
            // Always enabled: the advanced options can differ from Automatic while the wrapper and driver don't.
            FwButton(stringResource(R.string.fw_driver_reset_all), { askReset = true }, kind = FwButtonKind.Ghost)
        }

        // Otherwise the picked card already says what runs.
        if (next.driver != automatic.driver || next.wrapper != automatic.wrapper || next.kind == DriverKind.PANVK) {
            NextLaunchSection(gpu, next, automatic, wrapper, current)
        }

        if (canUsePanVk(gpu)) {
            WarningLine(stringResource(R.string.fw_mali_driver))
        } else if (gpu.isMali) {
            Text(stringResource(R.string.fw_mali_unsupported, gpu.label), style = Fw.Secondary)
        }
        driverCaution(gpu)?.let { WarningLine(stringResource(it)) }
        if (installed != null) {
            savedDriver?.takeIf { it != current }?.let { WarningLine(stringResource(R.string.fw_selector_missing, driverTitle(it))) }
        }

        val cards = buildList<@Composable () -> Unit> {
            add {
                DriverChoice(stringResource(R.string.fw_wrapper_automatic), driverTitle(automatic.driver), selected = current == null, onSelect = { requestDriver(null) })
            }
            drivers.forEach { d ->
                add {
                    val receipt = receipts[d.name]
                    val build = optional.firstOrNull { it.sha256 == receipt }
                    val origin = driverOrigin(d, receipt)
                    // A player's ZIP can carry a catalog name without being that build.
                    val note = if (origin == DriverOrigin.IMPORTED) stringResource(R.string.fw_selector_imported_note) else driverNote(build?.name ?: d.name)
                    // The phone's own driver and an added one say in their name or note where they came from.
                    val from = originLabel(origin).takeIf { origin == DriverOrigin.BUNDLED || origin == DriverOrigin.DOWNLOADED }
                    DriverChoice(
                        title = driverTitle(d.name),
                        line = (listOfNotNull(note, from) + build?.let { buildDetails(it) }.orEmpty()).joinToString(" · "),
                        selected = d.name == current,
                        onSelect = { requestDriver(d.name) },
                        onRemove = if (d.added) { { removing = d.name } } else null,
                    )
                }
            }
            val remaining = if (installed == null) emptyList() else optional.filterNot { it.sha256 in receipts.values }
            remaining.forEach { build ->
                add {
                    val line = if (installing == build.name) stringResource(R.string.fw_turnip_loading) else (listOf(driverNote(build.name)) + buildDetails(build)).joinToString(" · ")
                    DriverDownload(driverTitle(build.name), line, enabled = installing == null, onClick = { download = build })
                }
            }
            unusable.forEach { d ->
                add { UnusableDriver(driverTitle(d.name), stringResource(R.string.fw_selector_unusable), onRemove = { removing = d.name }) }
            }
        }
        CardGrid(cards, Modifier.selectableGroup())

        ChoiceCard(
            title = stringResource(R.string.fw_selector_wrapper),
            tip = stringResource(R.string.fw_wrapper_tip),
            options = GraphicsWrapper.entries.map { choice ->
                stringResource(
                    when (choice) {
                        GraphicsWrapper.AUTO -> R.string.fw_wrapper_automatic
                        GraphicsWrapper.STANDARD -> R.string.fw_wrapper_standard
                        GraphicsWrapper.GAMENATIVE -> R.string.fw_wrapper_gamenative
                    },
                )
            },
            selected = GraphicsWrapper.entries.indexOf(wrapper),
            onSelect = { index ->
                wrapper = GraphicsWrapper.entries[index]
                WrapperSettings.choose(context, wrapper)
                NextPlay.pending = true
            },
        )
        if (next.wrapper != automatic.wrapper) WarningLine(stringResource(R.string.fw_selector_wrapper_caution))

        // Above the button: below it, the last line of the page can be off the screen.
        message?.let { Text(it, style = Fw.Secondary.copy(color = Fw.Bone), modifier = Modifier.bringIntoViewRequester(messageLine).semantics { liveRegion = LiveRegionMode.Polite }) }

        AdvancedGraphicsSection(gpu, current, wrapper) {
            FwSettingRow(
                title = stringResource(R.string.fw_graphics_driver_add),
                onClick = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                enabled = installing == null,
                icon = FwIcons.Add,
                card = true,
            ) {
                Icon(FwIcons.Next, contentDescription = null, tint = Fw.Bone, modifier = Modifier.size(18.dp))
            }
        }
    }
}
