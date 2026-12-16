package app.gamenative.wow.ui

import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.gamenative.PluviaApp
import app.gamenative.R
import app.gamenative.utils.StorageUtils
import app.gamenative.wow.install.GameTransfer
import app.gamenative.wow.install.GameTransferController
import app.gamenative.wow.install.InstallController
import app.gamenative.wow.install.InstallProgress
import app.gamenative.wow.install.InstallUiState
import app.gamenative.wow.install.TransferState
import app.gamenative.wow.product.GameInstall
import app.gamenative.wow.product.GameVersion
import app.gamenative.wow.product.InstallScanner
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwProgress
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.components.FwSwitch
import app.gamenative.wow.ui.theme.Fw
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where a copy can go: one folder per kind of storage on each volume. [free] is 0 when the storage can't tell. */
private data class StoragePlace(val folder: File, @StringRes val label: Int, val inApp: Boolean, val taken: Boolean, val free: Long)

private data class StorageCopy(val install: GameInstall, @StringRes val label: Int, val inApp: Boolean, val bytes: Long?)

private data class StorageOverview(
    @StringRes val label: Int,
    val bytes: Long?,
    val places: List<StoragePlace>,
    val copies: List<StorageCopy>,
    val sharedAccess: Boolean,
)

/** Reads folders and counts sizes, so never on the main thread. */
private fun readStorage(context: Context, gamePath: String): StorageOverview {
    val shared = InstallScanner.storageRoots(context)
    val app = InstallScanner.appRoots(context)
    fun inApp(folder: File) = app.any { folder.canonicalFile.startsWith(it.canonicalFile) }
    fun label(folder: File): Int {
        val internal = folder.canonicalFile.startsWith(shared.first().canonicalFile)
        if (inApp(folder)) return if (internal) R.string.fw_storage_app else R.string.fw_storage_app_sd
        return if (internal) R.string.fw_storage_shared else R.string.fw_storage_shared_sd
    }
    fun size(folder: File) = runCatching { GameTransfer.sizeOf(folder) }.getOrNull()

    val places = (shared + app).map { File(it, GameVersion.FOREVER.defaultFolder) }
    // What an interrupted copy or deletion left behind.
    places.forEach { runCatching { GameTransfer.removeLeftover(GameTransfer.copyingFolder(it)) { GameTransferController.isRunning } } }
    val current = File(gamePath)
    return StorageOverview(
        label = label(current),
        bytes = size(current),
        places = places.map { StoragePlace(it, label(it), inApp(it), GameTransfer.isTaken(it), it.parentFile!!.usableSpace) },
        copies = InstallScanner.scan(shared + app)
            .filter { File(it.root).canonicalFile != current.canonicalFile }
            .map { File(it.root).let { folder -> StorageCopy(it, label(folder), inApp(folder), size(folder)) } },
        sharedAccess = StorageUtils.hasStoragePermission(context, shared.first().path),
    )
}

/** Settings, Storage: where the game is, copying it to another storage and switching between copies. */
@Composable
internal fun StorageSection(launcher: LauncherController) {
    val context = LocalContext.current
    val transfer by GameTransferController.state.collectAsState()
    val download by InstallController.state.collectAsState()
    val running = transfer as? TransferState.Running
    val gamePath = launcher.gamePath
    var resumes by remember { mutableIntStateOf(0) }
    var overview by remember(gamePath, running != null, launcher.isDeletingCopy) { mutableStateOf<StorageOverview?>(null) }
    var reading by remember { mutableStateOf(true) }
    // File access can change in Android's settings, and files in a file manager, while the app is in the background.
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose {}
    }
    LaunchedEffect(gamePath, resumes, running != null, launcher.isDeletingCopy) {
        if (resumes == 0 || launcher.isDeletingCopy) return@LaunchedEffect
        reading = true
        overview = withContext(Dispatchers.IO) { readStorage(context, gamePath) }
        reading = false
    }
    DisposableEffect(Unit) {
        onDispose {
            // Read once. An outcome the launcher hasn't switched to yet stays.
            val seen = GameTransferController.state.value
            if (seen is TransferState.Failed || (seen as? TransferState.Done)?.claimed == true) GameTransferController.reset()
        }
    }
    val blocked = when {
        PluviaApp.xEnvironment != null -> R.string.fw_storage_blocked_game
        download is InstallUiState.Running || download is InstallUiState.Paused -> R.string.fw_storage_blocked_download
        launcher.isDeletingCopy -> R.string.fw_storage_deleting
        launcher.busy -> R.string.fw_storage_blocked_busy
        else -> null
    }

    FwSection(stringResource(R.string.fw_storage_your_game)) {
        if (launcher.filesMissing) {
            Text(stringResource(R.string.fw_no_game_files_at_1_s, gamePath), style = Fw.Text)
        } else {
            overview?.let { Text(stringResource(it.label), style = Fw.Heading) }
            Text(gamePath, style = Fw.Data)
            SizeText(overview == null, overview?.bytes)
        }
    }

    if (running != null) {
        TransferProgress(running)
        return
    }
    if (!launcher.filesMissing) CopySection(launcher, overview, reading, transfer, blocked, resumes)
    OtherCopiesSection(launcher, overview, blocked)
}

@Composable
private fun SizeText(counting: Boolean, bytes: Long?) {
    if (counting) Text(stringResource(R.string.fw_storage_counting), style = Fw.Data) else if (bytes != null) Text(InstallProgress.bytesText(bytes), style = Fw.Data)
}

@Composable
private fun TransferProgress(running: TransferState.Running) {
    val context = LocalContext.current
    var stopping by remember { mutableStateOf(false) }
    val (destination, progress) = running
    FwSection(stringResource(R.string.fw_storage_copying)) {
        Text(destination.path, style = Fw.Data)
        FwProgress(progress?.takeIf { it.phase == InstallProgress.Phase.DOWNLOADING }?.fraction)
        val status = when {
            stopping -> stringResource(R.string.fw_storage_stopping)
            progress == null -> stringResource(R.string.fw_storage_preparing)
            progress.phase == InstallProgress.Phase.FINALIZING -> stringResource(R.string.fw_storage_checking)
            progress.phase == InstallProgress.Phase.DONE -> stringResource(R.string.fw_storage_deleting_old)
            else -> progress.sizeText
        }
        Text(status, style = Fw.Text)
        Text(stringResource(R.string.fw_storage_copying_note), style = Fw.Secondary)
        // Once the old copy is being deleted, there's nothing left to cancel.
        if (progress?.phase != InstallProgress.Phase.DONE) {
            FwButton(stringResource(R.string.fw_cancel), {
                stopping = true
                GameTransferController.cancel(context)
            }, kind = FwButtonKind.Ghost, enabled = !stopping)
        }
    }
}

@Composable
private fun CopySection(
    launcher: LauncherController,
    overview: StorageOverview?,
    reading: Boolean,
    transfer: TransferState,
    @StringRes blocked: Int?,
    resumes: Int,
) {
    val context = LocalContext.current
    var pickedFolder by remember { mutableStateOf<File?>(null) }
    var deleteOld by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    // Android 13+ hides the progress notification unless the app may post notifications. The copy starts either way.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val free = overview?.places.orEmpty().filter { !it.taken }
    val picked = free.firstOrNull { it.folder == pickedFolder } ?: free.firstOrNull()
    val allowed = remember(resumes, picked, launcher.gamePath) {
        listOfNotNull(launcher.gamePath, picked?.folder?.path).all { StorageUtils.hasStoragePermission(context, it) }
    }

    FwSection(stringResource(R.string.fw_storage_copy_title)) {
        when (transfer) {
            is TransferState.Failed -> Text(transfer.message, style = Fw.Text.copy(color = Fw.Warn))
            is TransferState.Done -> {
                Text(stringResource(R.string.fw_storage_done, transfer.install.root), style = Fw.Text.copy(color = Fw.Ok))
                transfer.oldCopy?.let { Text(stringResource(R.string.fw_storage_old_copy_left, it.path), style = Fw.Text.copy(color = Fw.Warn)) }
            }
            else -> Unit
        }
        Text(stringResource(R.string.fw_storage_copy_explanation), style = Fw.Secondary)
        overview?.places?.forEach { place -> PlaceCard(place, place == picked, overview.bytes) { pickedFolder = place.folder } }
        FwSettingRow(
            title = stringResource(R.string.fw_storage_delete_old),
            subtitle = stringResource(R.string.fw_storage_delete_old_detail),
            enabled = blocked == null,
            onClick = { deleteOld = !deleteOld },
        ) {
            FwSwitch(deleteOld, { deleteOld = it }, enabled = blocked == null)
        }
        if (blocked != null) Text(stringResource(blocked), style = Fw.Secondary.copy(color = Fw.Warn))
        if (allowed) {
            FwButton(stringResource(R.string.fw_storage_copy_button), { confirming = true }, enabled = blocked == null && !reading && picked != null)
        } else {
            Text(stringResource(R.string.fw_storage_needs_access), style = Fw.Text)
            FwButton(stringResource(R.string.fw_allow_file_access), launcher::openStorageSettings, enabled = blocked == null)
        }
    }

    if (!confirming || picked == null) return
    FwDialog(
        title = stringResource(R.string.fw_storage_confirm_title),
        message = stringResource(R.string.fw_storage_confirm_message, launcher.gamePath, picked.folder.path),
        confirm = stringResource(if (deleteOld) R.string.fw_storage_confirm_move else R.string.fw_storage_confirm_copy),
        onConfirm = {
            confirming = false
            if (Build.VERSION.SDK_INT >= 33) notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            if (!launcher.busy) GameTransferController.start(context, File(launcher.gamePath), picked.folder, deleteOld)
        },
        onDismiss = { confirming = false },
        destructive = deleteOld,
    ) {
        if (picked.inApp) Text(stringResource(R.string.fw_storage_confirm_app), style = Fw.Secondary)
        if (deleteOld) Text(stringResource(R.string.fw_storage_confirm_delete), style = Fw.Secondary.copy(color = Fw.Warn))
    }
}

@Composable
private fun PlaceCard(place: StoragePlace, selected: Boolean, gameBytes: Long?, onClick: () -> Unit) {
    val (folder, label, _, taken, free) = place
    RadioCard(selected, onClick, if (taken) Modifier.fillMaxWidth().alpha(0.5f) else Modifier.fillMaxWidth(), enabled = !taken) {
        RadioDot(selected)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(label), style = Fw.Heading.copy(fontSize = 14.sp))
            Text(folder.path, style = Fw.Data)
            when {
                taken -> Text(stringResource(R.string.fw_storage_taken), style = Fw.Data)
                free > 0 -> Text(
                    stringResource(R.string.fw_free_space, free / 1e9),
                    style = Fw.Data.copy(color = if (free > (gameBytes ?: 0)) Fw.Ok else Fw.Warn),
                )
            }
        }
    }
}

@Composable
private fun OtherCopiesSection(launcher: LauncherController, overview: StorageOverview?, @StringRes blocked: Int?) {
    var deleting by remember { mutableStateOf<GameInstall?>(null) }
    FwSection(stringResource(R.string.fw_storage_other_copies)) {
        launcher.errorMessage?.let { Text(it, style = Fw.Secondary.copy(color = Fw.Warn)) }
        val copies = overview?.copies.orEmpty()
        if (overview != null && copies.isEmpty()) Text(stringResource(R.string.fw_storage_no_other_copies), style = Fw.Secondary)
        if (copies.isNotEmpty() && blocked != null) Text(stringResource(blocked), style = Fw.Secondary.copy(color = Fw.Warn))
        copies.forEach { (install, label, inApp, bytes) ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(label), style = Fw.Heading.copy(fontSize = 14.sp))
                    Text(install.root, style = Fw.Data)
                    SizeText(false, bytes)
                }
                FwButton(stringResource(R.string.fw_storage_use_copy), {
                    GameTransferController.reset()
                    launcher.selectInstall(install)
                }, kind = FwButtonKind.Ghost, enabled = blocked == null)
                if (inApp) {
                    FwButton(stringResource(R.string.fw_storage_delete), { deleting = install }, kind = FwButtonKind.Danger, enabled = blocked == null)
                }
            }
        }
        if (overview?.sharedAccess == false) {
            Text(stringResource(R.string.fw_find_game_permission), style = Fw.Secondary)
            FwButton(stringResource(R.string.fw_allow_file_access), launcher::openStorageSettings, kind = FwButtonKind.Ghost)
        }
    }

    deleting?.let { install ->
        FwDialog(
            title = stringResource(R.string.fw_storage_delete_title),
            message = stringResource(R.string.fw_storage_delete_message, install.root),
            confirm = stringResource(R.string.fw_storage_delete),
            onConfirm = {
                deleting = null
                GameTransferController.reset()
                launcher.deleteCopy(install.root)
            },
            onDismiss = { deleting = null },
            destructive = true,
        )
    }
}
