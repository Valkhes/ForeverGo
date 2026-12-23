package app.gamenative.wow.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.gamenative.PluviaApp
import app.gamenative.R
import app.gamenative.ui.screen.wow.GamePath
import app.gamenative.utils.StorageUtils
import app.gamenative.wow.install.FullDownloader
import app.gamenative.wow.install.GameData
import app.gamenative.wow.install.InstallController
import app.gamenative.wow.install.InstallRequest
import app.gamenative.wow.install.InstallUiState
import app.gamenative.wow.product.GameInstall
import app.gamenative.wow.product.InstallScanner
import app.gamenative.wow.ui.components.DownloadPaused
import app.gamenative.wow.ui.components.DownloadReadout
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwGroup
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.components.FwTopBar
import app.gamenative.wow.ui.components.keepFocus
import app.gamenative.wow.ui.components.rememberDownloadSpeed
import app.gamenative.wow.ui.theme.Fw
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GameFilesScreen(
    launcher: LauncherController,
    @Suppress("UNUSED_PARAMETER") onBack: () -> Unit,
    onInstall: () -> Unit,
    onOpenOvernight: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val install by InstallController.state.collectAsState()
    var scanning by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<GameInstall>?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val path = StorageUtils.getPathFromTreeUri(context, uri) ?: return@rememberLauncherForActivityResult
        val root = GamePath.findGameRoot(File(path))
        if (root == null) {
            launcher.errorMessage = context.getString(R.string.fw_no_install_in_folder_pick, launcher.version.displayName, path)
        } else {
            launcher.useGameRoot(root.absolutePath)
        }
    }

    LaunchedEffect(launcher.gamePath) {
        if (!launcher.isClearingData) withContext(Dispatchers.IO) { runCatching { GameData.finishClearing(File(launcher.gamePath)) } }
    }

    val group = remember { FocusRequester() }
    val scan: () -> Unit = {
        scanning = true
        scope.launch {
            found = withContext(Dispatchers.IO) { InstallScanner.scan(InstallScanner.storageRoots(context) + InstallScanner.appRoots(context)) }
            scanning = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        FwTopBar(stringResource(R.string.fw_files)) {
            val meta = listOfNotNull(launcher.files.product?.displayName, launcher.versionStatus?.localVersion?.takeIf { it.isNotBlank() })
            Text(meta.joinToString(" · "), style = Fw.Data, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 21.dp, vertical = 12.dp).keepFocus(group),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (launcher.canConvertToLaunch) LaunchVersionCard(launcher)

            FwGroup {
                CurrentInstallRow(launcher)

                InstallOrRepairRow(launcher, install, onInstall)

                FindExistingRow(scanning, onSearch = scan, onChoose = { picker.launch(null) })
            }

            found?.let { FoundInstalls(launcher, it) }

            if (!launcher.filesMissing) {
                FwGroup {
                    FullDownloadRow(launcher, install, onOpenOvernight)

                    ClearGameDataRow(launcher, install)
                }
            }
        }
    }
}

/**
 * One row: what it is, its [actions] at the end, and [more] under both. Where the actions would leave the text less than half the
 * row, they go under it.
 */
@Composable
private fun FilesRow(
    title: String,
    icon: ImageVector,
    subtitle: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    more: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Layout(
            contents = listOf(
                { FwSettingRow(title, subtitle = subtitle, icon = icon) },
                { if (actions != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions) },
            ),
        ) { (texts, ends), constraints ->
            val room = constraints.maxWidth
            val edge = 14.dp.roundToPx()
            val end = ends.firstOrNull()?.measure(Constraints(maxWidth = room - 2 * edge))
            val taken = if (end == null) 0 else end.width + edge
            val beside = taken <= room / 2
            val text = texts.first().measure(Constraints.fixedWidth(if (beside) room - taken else room))
            val height = if (beside) maxOf(text.height, end?.height ?: 0) else text.height + (end?.height ?: 0)
            layout(room, height) {
                text.placeRelative(0, if (beside) (height - text.height) / 2 else 0)
                end?.placeRelative(room - edge - end.width, if (beside) (height - end.height) / 2 else text.height)
            }
        }

        more?.let { Column(Modifier.fillMaxWidth().padding(start = TextStart, end = 14.dp, top = 2.dp, bottom = 5.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = it) }
    }
}

/** Where the texts of a row with an icon start. */
private val TextStart = 46.dp

@Composable
private fun CurrentInstallRow(launcher: LauncherController) {
    val files = launcher.files
    val version = launcher.versionStatus
    val updating = launcher.isUpdating && !launcher.isConverting
    val error = launcher.errorMessage
    val programMissing = !launcher.filesMissing && !files.exeExists
    FilesRow(
        stringResource(R.string.fw_current_install),
        FwIcons.Files,
        if (launcher.filesMissing) stringResource(R.string.fw_no_game_files_at_1_s, launcher.gamePath) else "${files.product?.displayName ?: stringResource(R.string.fw_unknown_product)} · ${launcher.gamePath}",
        actions = version?.takeIf { !launcher.filesMissing }?.let {
            {
                if (it.isOutdated) Text("${it.localVersion} → ${it.remoteVersion}", style = Fw.Data.copy(color = Fw.Accent))
                else Text(stringResource(R.string.fw_set_up_to_date), style = Fw.Data.copy(color = Fw.Ok))
            }
        },
        more = if (!programMissing && error == null && !updating) null else {
            {
                if (programMissing) Text(stringResource(R.string.fw_the_game_program_downloads_when_you_press), style = Fw.Data)
                error?.let { Text(it, style = Fw.Secondary.copy(color = Fw.Warn)) }
                if (updating) Text(launcher.updateStatusText, style = Fw.Secondary.copy(color = Fw.Bone))
            }
        },
    )
}

@Composable
private fun LaunchVersionCard(launcher: LauncherController) {
    FwGroup {
        FilesRow(
            stringResource(R.string.fw_launch_version),
            FwIcons.Auto,
            stringResource(R.string.fw_wow_forever_has_launched_switch_this_beta),
            actions = if (launcher.isConverting) null else {
                { FwButton(stringResource(R.string.fw_switch_to_launch_version), launcher::convertToLaunch, enabled = !launcher.busy, small = true) }
            },
            more = if (!launcher.isConverting) null else {
                { DownloadReadout(stringResource(R.string.fw_downloading_wow_forever), launcher.convertProgress, launcher.convertSpeed) }
            },
        )
    }
}

@Composable
private fun InstallOrRepairRow(launcher: LauncherController, install: InstallUiState, onInstall: () -> Unit) {
    val name = launcher.version.displayName
    FilesRow(
        stringResource(R.string.fw_install_or_repair),
        FwIcons.Wrench,
        stringResource(R.string.fw_game_files_repair_description, name),
        actions = {
            FwButton(
                if (launcher.filesMissing) stringResource(R.string.fw_install_1_s_2, name) else stringResource(R.string.fw_check_and_repair),
                onInstall,
                kind = if (launcher.filesMissing) FwButtonKind.Primary else FwButtonKind.Ghost,
                enabled = !launcher.busy && install.fullRequest == null,
                small = true,
            )
        },
    )
}

@Composable
private fun FindExistingRow(scanning: Boolean, onSearch: () -> Unit, onChoose: () -> Unit) {
    FilesRow(stringResource(R.string.fw_find_an_existing_copy), FwIcons.Search, actions = {
        FwButton(
            if (scanning) stringResource(R.string.fw_searching) else stringResource(R.string.fw_search_this_device),
            onSearch,
            kind = FwButtonKind.Ghost,
            enabled = !scanning,
            small = true,
        )

        FwButton(stringResource(R.string.fw_choose_folder), onChoose, kind = FwButtonKind.Ghost, small = true)
    })
}

@Composable
private fun FoundInstalls(launcher: LauncherController, installs: List<GameInstall>) {
    if (installs.isEmpty()) return Text(stringResource(R.string.fw_no_installs_found_on_internal_storage_or), style = Fw.Secondary)

    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        installs.forEach { install ->
            val (root, product, version) = install
            val current = root == launcher.gamePath
            RadioCard(selected = current, onClick = { launcher.selectInstall(install) }, modifier = Modifier.fillMaxWidth()) {
                InstallTexts("${product.displayName} · $version", root, current)

                RadioDot(current)
            }
        }
    }
}

/** The full download behind [state], if that's what is running, paused or failed. */
internal val InstallUiState.fullRequest: InstallRequest?
    get() = when (this) {
        is InstallUiState.Running -> request
        is InstallUiState.Paused -> request
        is InstallUiState.Failed -> request
        else -> null
    }?.takeIf { it.full }

/** Clear game data: starts the world data over when it's damaged, without deleting the folder by hand. */
@Composable
private fun ClearGameDataRow(launcher: LauncherController, state: InstallUiState) {
    var confirming by remember { mutableStateOf(false) }
    val downloading = state.fullRequest != null || state is InstallUiState.Running || state is InstallUiState.Paused
    val gameOpen = PluviaApp.xEnvironment != null
    val status = when {
        launcher.isClearingData -> R.string.fw_clearing_game_data
        gameOpen -> R.string.fw_close_the_game_to_clear_its_data
        downloading -> R.string.fw_finish_or_cancel_the_download_to_clear
        else -> null
    }

    FilesRow(
        stringResource(R.string.fw_clear_game_data),
        FwIcons.Delete,
        stringResource(R.string.fw_clear_data_description),
        actions = {
            FwButton(
                stringResource(R.string.fw_clear_data),
                { confirming = true },
                kind = FwButtonKind.Danger,
                enabled = !launcher.busy && !downloading && !gameOpen,
                small = true,
            )
        },
        more = status?.let { { Text(stringResource(it), style = Fw.Data.copy(color = Fw.Bone)) } },
    )

    if (confirming) {
        FwDialog(
            title = stringResource(R.string.fw_clear_game_data_2),
            message = stringResource(R.string.fw_clear_data_confirmation, launcher.gamePath),
            confirm = stringResource(R.string.fw_clear_data),
            onConfirm = {
                confirming = false
                launcher.clearGameData()
            },
            onDismiss = { confirming = false },
            destructive = true,
        )
    }
}

/** Download all game data: everything the game would otherwise stream, with Overnight mode for long runs. */
@Composable
private fun FullDownloadRow(launcher: LauncherController, state: InstallUiState, onOpenOvernight: () -> Unit) {
    val context = LocalContext.current
    val product = launcher.files.product ?: return
    val root = File(launcher.gamePath)
    val complete = remember(launcher.gamePath, state, launcher.isClearingData) { FullDownloader.isComplete(root, product) }
    val otherDownload = state.fullRequest == null && (state is InstallUiState.Running || state is InstallUiState.Paused)
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(state) {
        if ((state as? InstallUiState.Done)?.full == true) InstallController.reset()
    }

    val running = (state as? InstallUiState.Running)?.takeIf { it.request.full }
    val paused = (state as? InstallUiState.Paused)?.takeIf { it.request.full }
    val failed = (state as? InstallUiState.Failed)?.takeIf { it.request.full }
    val speed = rememberDownloadSpeed((state as? InstallUiState.Running)?.progress, windowMs = 15_000)
    val idle = running == null && paused == null && failed == null
    val main = when {
        running != null -> R.string.fw_pause
        paused != null -> R.string.fw_resume
        failed != null -> R.string.fw_try_again
        else -> R.string.fw_download_everything
    }

    FilesRow(
        stringResource(R.string.fw_download_all_game_data),
        FwIcons.Download,
        when {
            running != null -> stringResource(R.string.fw_you_can_leave_the_app_or_keep)
            failed != null -> stringResource(R.string.fw_everything_downloaded_so_far_is_kept_and)
            paused != null -> null
            complete -> stringResource(R.string.fw_all_game_data_is_on_this_device)
            else -> stringResource(R.string.fw_full_download_explanation) + " " + stringResource(R.string.fw_on_a_slow_connection_this_can_take)
        },
        actions = if (idle && complete) null else {
            {
                if (running != null) FwButton(stringResource(R.string.fw_overnight_mode), onOpenOvernight, kind = FwButtonKind.Ghost, small = true)
                if (paused != null || failed != null) FwButton(stringResource(R.string.fw_cancel_2), { InstallController.cancel(context) }, kind = FwButtonKind.Ghost, small = true)

                // One button for every state, so a controller stays on it from Download to Pause to Resume.
                FwButton(
                    stringResource(main),
                    {
                        when {
                            running != null -> InstallController.pause(context)
                            !idle -> InstallController.resume(context)
                            else -> {
                                if (Build.VERSION.SDK_INT >= 33) notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                InstallController.start(context, InstallRequest(root, product, full = true))
                            }
                        }
                    },
                    kind = if (running != null || launcher.canConvertToLaunch) FwButtonKind.Ghost else FwButtonKind.Primary,
                    enabled = !idle || (!launcher.busy && !otherDownload),
                    small = true,
                )
            }
        },
        more = if (idle) null else {
            {
                running?.let { DownloadReadout(stringResource(R.string.fw_downloading_all_game_data), it.progress, speed) }
                paused?.let { DownloadPaused(it) }
                failed?.let { Text(stringResource(R.string.fw_the_download_stopped_1_s_2, it.message), style = Fw.Secondary.copy(color = Fw.Warn)) }
            }
        },
    )
}
