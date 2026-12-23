package app.gamenative.wow.ui

import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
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
import app.gamenative.wow.ui.components.FwGroup
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwNavRow
import app.gamenative.wow.ui.components.FwPickCard
import app.gamenative.wow.ui.components.FwProgress
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.components.FwSwitchRow
import app.gamenative.wow.ui.components.fwCard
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
    /** Space on the volume the game is on. */
    val free: Long,
    val total: Long,
)

/** Reads folders, so never on the main thread. Counting the [sizes] takes seconds, the rest doesn't. */
private fun readStorage(context: Context, gamePath: String, sizes: Boolean): StorageOverview {
    val shared = InstallScanner.storageRoots(context)
    val app = InstallScanner.appRoots(context)
    fun inApp(folder: File) = app.any { folder.canonicalFile.startsWith(it.canonicalFile) }
    fun label(folder: File): Int {
        val internal = folder.canonicalFile.startsWith(shared.first().canonicalFile)
        if (inApp(folder)) return if (internal) R.string.fw_storage_app else R.string.fw_storage_app_sd
        return if (internal) R.string.fw_storage_shared else R.string.fw_storage_shared_sd
    }
    fun size(folder: File) = if (sizes) runCatching { GameTransfer.sizeOf(folder) }.getOrNull() else null

    val places = (shared + app).map { File(it, GameVersion.FOREVER.defaultFolder) }
    GameTransfer.removeLeftovers(GameTransfer.ledger(context))
    val current = File(gamePath)
    return StorageOverview(
        label = label(current),
        bytes = size(current),
        places = places.map { StoragePlace(it, label(it), inApp(it), GameTransfer.isTaken(it), it.parentFile!!.usableSpace) },
        copies = InstallScanner.scan(shared + app)
            .filter { File(it.root).canonicalFile != current.canonicalFile }
            .map { File(it.root).let { folder -> StorageCopy(it, label(folder), inApp(folder), size(folder)) } },
        sharedAccess = StorageUtils.hasStoragePermission(context, shared.first().path),
        free = current.usableSpace,
        total = current.totalSpace,
    )
}

/** Settings, Storage: where the game is, and on its two pages copying it to another storage and switching between copies. */
@Composable
internal fun StorageSection(launcher: LauncherController, page: SettingsPage?, onOpen: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val transfer by GameTransferController.state.collectAsState()
    val download by InstallController.state.collectAsState()
    val running = transfer as? TransferState.Running
    val gamePath = launcher.gamePath
    var resumes by remember { mutableIntStateOf(0) }
    var overview by remember(gamePath, running != null, launcher.isDeletingCopy) { mutableStateOf<StorageOverview?>(null) }
    var reading by remember { mutableStateOf(true) }
    var pickedFolder by remember { mutableStateOf<File?>(null) }
    // File access can change in Android's settings, and files in a file manager, while the app is in the background.
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose {}
    }
    LaunchedEffect(gamePath, resumes, running != null, launcher.isDeletingCopy) {
        if (resumes == 0 || launcher.isDeletingCopy) return@LaunchedEffect
        reading = true
        if (overview == null) overview = withContext(Dispatchers.IO) { readStorage(context, gamePath, sizes = false) }
        overview = withContext(Dispatchers.IO) { readStorage(context, gamePath, sizes = true) }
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

    if (page == SettingsPage.STORAGE_COPY) SettingsPageHeader(stringResource(R.string.fw_storage_copy_title), onBack)
    if (page == SettingsPage.STORAGE_COPIES) SettingsPageHeader(stringResource(R.string.fw_set_copies), onBack)
    if (running != null) {
        TransferProgress(running)
        return
    }
    when (page) {
        SettingsPage.STORAGE_COPY -> CopySection(launcher, overview, reading, transfer, blocked, resumes, pickedFolder) { pickedFolder = it }
        SettingsPage.STORAGE_COPIES -> OtherCopiesSection(launcher, overview, blocked)
        else -> {
            TransferOutcome(transfer)

            UsageCard(launcher, overview, reading)

            if (!launcher.filesMissing) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsHeading(stringResource(R.string.fw_set_location), stringResource(R.string.fw_set_location_tip))

                    LocationCards(overview) {
                        pickedFolder = it
                        onOpen(SettingsPage.STORAGE_COPY)
                    }
                }
            }

            val copies = overview?.copies.orEmpty()
            FwGroup {
                if (!launcher.filesMissing) FwNavRow(stringResource(R.string.fw_storage_copy_title), { onOpen(SettingsPage.STORAGE_COPY) }, tip = stringResource(R.string.fw_set_copy_tip), icon = FwIcons.Paste)

                FwNavRow(
                    stringResource(R.string.fw_set_copies),
                    { onOpen(SettingsPage.STORAGE_COPIES) },
                    value = copies.takeIf { it.isNotEmpty() }?.let { list ->
                        listOfNotNull("${list.size}", list.mapNotNull { it.bytes }.takeIf { it.isNotEmpty() }?.let { InstallProgress.bytesText(it.sum()) }).joinToString(" · ")
                    },
                    tip = stringResource(R.string.fw_set_copies_tip),
                    icon = FwIcons.Files,
                )
            }
        }
    }
}

/** How much of the storage the game takes. */
@Composable
private fun UsageCard(launcher: LauncherController, overview: StorageOverview?, reading: Boolean) {
    Column(
        Modifier.fillMaxWidth().fwCard().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (launcher.filesMissing) return@Column Text(stringResource(R.string.fw_no_game_files_at_1_s, launcher.gamePath), style = Fw.Text)

        val bytes = overview?.bytes
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(FwIcons.Storage, contentDescription = null, tint = Fw.Ash, modifier = Modifier.size(20.dp))

            val size = if (bytes != null) InstallProgress.bytesText(bytes) else if (reading) stringResource(R.string.fw_storage_counting) else ""
            Text(size, style = if (bytes != null) Fw.Title.copy(lineHeight = 28.sp) else Fw.RowTitle.copy(lineHeight = 28.sp), maxLines = 1)

            Text(stringResource(R.string.fw_home_franchise), style = Fw.Data, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)

            if (overview != null && overview.free > 0) Text(stringResource(R.string.fw_free_space, overview.free / 1e9), style = Fw.Data)
        }

        UsageBar(bytes ?: 0, overview?.free ?: 0, overview?.total ?: 0)
    }
}

/** The game, everything else and free space, side by side. The text above says the same, so it's only a drawing. */
@Composable
private fun UsageBar(game: Long, free: Long, total: Long) {
    val other = (total - free - game).coerceAtLeast(0)
    Row(Modifier.fillMaxWidth().height(10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (game > 0 && total > 0) Box(Modifier.weight(game.toFloat()).fillMaxHeight().background(Fw.Brass, RoundedCornerShape(5.dp, 2.dp, 2.dp, 5.dp)))

        if (other > 0) Box(Modifier.weight(other.toFloat()).fillMaxHeight().background(Fw.Control))

        Box(Modifier.weight(free.coerceAtLeast(1).toFloat()).fillMaxHeight().border(1.dp, Fw.Control, RoundedCornerShape(2.dp, 5.dp, 5.dp, 2.dp)))
    }
}

/** Every storage the game can be on, with the one it's on picked. Another one opens the copy page: tapping never moves the game. */
@Composable
private fun LocationCards(overview: StorageOverview?, onCopyTo: (File) -> Unit) {
    val columns = if (isNarrowSettings()) 1 else 2
    // Room for the phone's own two, so the rows below don't jump once they're read.
    if (overview == null) return Spacer(Modifier.height(if (columns == 1) 132.dp else 60.dp))

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        overview.places.chunked(columns).forEach { places ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                places.forEach { (folder, label, inApp, taken) ->
                    val here = label == overview.label
                    val inTheWay = taken && !here
                    FwPickCard(
                        title = stringResource(label),
                        selected = here,
                        onClick = { if (!here) onCopyTo(folder) },
                        enabled = !inTheWay,
                        modifier = Modifier.weight(1f).fillMaxHeight().semantics { role = Role.Button },
                        icon = if (inApp) FwIcons.Phone else FwIcons.Files,
                        line = stringResource(if (inTheWay) R.string.fw_storage_taken else if (inApp) R.string.fw_set_location_app else R.string.fw_set_location_shared),
                        tall = true,
                    )
                }
                if (places.size < columns) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** How the last copy ended, until it's been seen. */
@Composable
private fun TransferOutcome(transfer: TransferState) {
    when (transfer) {
        is TransferState.Failed -> Text(transfer.message, style = Fw.Text.copy(color = Fw.Warn))
        is TransferState.Done -> {
            Text(stringResource(R.string.fw_storage_done, transfer.install.root), style = Fw.Text.copy(color = Fw.Ok))
            transfer.oldCopy?.let { Text(stringResource(R.string.fw_storage_old_copy_left, it.path), style = Fw.Text.copy(color = Fw.Warn)) }
        }
        else -> Unit
    }
}

@Composable
private fun TransferProgress(running: TransferState.Running) {
    val context = LocalContext.current
    var stopping by remember { mutableStateOf(false) }
    val (destination, progress) = running
    val status = when {
        stopping -> stringResource(R.string.fw_storage_stopping)
        progress == null -> stringResource(R.string.fw_storage_preparing)
        progress.phase == InstallProgress.Phase.FINALIZING -> stringResource(R.string.fw_storage_checking)
        progress.phase == InstallProgress.Phase.DONE -> stringResource(R.string.fw_storage_deleting_old)
        else -> progress.sizeText(context)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsHeading(stringResource(R.string.fw_storage_copying))

        Column(Modifier.fillMaxWidth().fwCard().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text(status, style = Fw.RowTitle)
                Text(destination.path, style = Fw.Data)
            }

            FwProgress(progress?.takeIf { it.phase == InstallProgress.Phase.DOWNLOADING }?.fraction)
        }
    }

    Text(stringResource(R.string.fw_storage_copying_note), style = Fw.Secondary)

    // Once the old copy is being deleted, there's nothing left to cancel.
    if (progress?.phase == InstallProgress.Phase.DONE) return
    FwButton(stringResource(R.string.fw_cancel), {
        stopping = true
        GameTransferController.cancel(context)
    }, kind = FwButtonKind.Ghost, enabled = !stopping)
}

@Composable
private fun CopySection(
    launcher: LauncherController,
    overview: StorageOverview?,
    reading: Boolean,
    transfer: TransferState,
    @StringRes blocked: Int?,
    resumes: Int,
    pickedFolder: File?,
    onPick: (File) -> Unit,
) {
    val context = LocalContext.current
    var deleteOld by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    // Android 13+ hides the progress notification unless the app may post notifications. The copy starts either way.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val free = overview?.places.orEmpty().filter { !it.taken }
    val picked = free.firstOrNull { it.folder == pickedFolder } ?: free.firstOrNull()
    val allowed = remember(resumes, picked, launcher.gamePath) {
        listOfNotNull(launcher.gamePath, picked?.folder?.path).all { StorageUtils.hasStoragePermission(context, it) }
    }

    if (launcher.filesMissing) return Text(stringResource(R.string.fw_no_game_files_at_1_s, launcher.gamePath), style = Fw.Text)

    TransferOutcome(transfer)

    Text(stringResource(R.string.fw_storage_copy_explanation), style = Fw.Secondary)

    FwGroup { FwSettingRow(stringResource(R.string.fw_storage_your_game), subtitle = launcher.gamePath, icon = FwIcons.Storage) }

    overview?.let { (_, bytes, places) ->
        CardGrid(places.map { place -> { PlaceCard(place, place == picked, bytes) { onPick(place.folder) } } }, Modifier.selectableGroup())
    }

    FwGroup {
        FwSwitchRow(
            title = stringResource(R.string.fw_storage_delete_old),
            checked = deleteOld,
            onCheckedChange = { deleteOld = it },
            enabled = blocked == null,
            subtitle = stringResource(R.string.fw_storage_delete_old_detail),
            icon = FwIcons.Delete,
        )
    }

    if (blocked != null) WarningLine(stringResource(blocked))

    if (allowed) {
        FwButton(stringResource(R.string.fw_storage_copy_button), { confirming = true }, enabled = blocked == null && !reading && picked != null)
    } else {
        Text(stringResource(R.string.fw_storage_needs_access), style = Fw.Secondary)

        FwButton(stringResource(R.string.fw_allow_file_access), launcher::openStorageSettings, enabled = blocked == null)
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
    val (folder, label, inApp, taken, free) = place
    FwRow(
        selected = selected,
        onClick = { if (!taken) onClick() },
        modifier = if (taken) Modifier.alpha(0.4f).semantics { disabled() } else Modifier,
        role = Role.RadioButton,
    ) {
        Icon(if (inApp) FwIcons.Phone else FwIcons.Files, contentDescription = null, tint = if (selected) Fw.Sky else Fw.Symbol, modifier = Modifier.size(22.dp))

        Column(Modifier.weight(1f)) {
            Text(stringResource(label), style = Fw.RowTitle)
            Text(folder.path, style = Fw.Data)
            when {
                taken -> Text(stringResource(R.string.fw_storage_taken), style = Fw.Data)
                free > 0 -> Text(
                    stringResource(R.string.fw_free_space, free / 1e9),
                    style = Fw.Data.copy(color = if (free > (gameBytes ?: 0)) Fw.Ok else Fw.Warn),
                )
            }
        }

        RowCheck(selected)
    }
}

@Composable
private fun OtherCopiesSection(launcher: LauncherController, overview: StorageOverview?, @StringRes blocked: Int?) {
    var deleting by remember { mutableStateOf<GameInstall?>(null) }
    launcher.errorMessage?.let { WarningLine(it) }

    val copies = overview?.copies.orEmpty()
    if (overview != null && copies.isEmpty()) Text(stringResource(R.string.fw_storage_no_other_copies), style = Fw.Secondary)
    if (copies.isNotEmpty() && blocked != null) WarningLine(stringResource(blocked))

    if (copies.isNotEmpty()) FwGroup {
        copies.forEach { (install, label, inApp, bytes) ->
            FwSettingRow(
                title = stringResource(label),
                subtitle = listOfNotNull(install.root, bytes?.let { InstallProgress.bytesText(it) }).joinToString("\n"),
                icon = if (inApp) FwIcons.Phone else FwIcons.Files,
            ) {
                FwButton(stringResource(R.string.fw_storage_use_copy), {
                    GameTransferController.reset()
                    launcher.selectInstall(install)
                }, kind = FwButtonKind.Ghost, enabled = blocked == null, small = true)

                if (inApp) FwButton(stringResource(R.string.fw_storage_delete), { deleting = install }, kind = FwButtonKind.Danger, enabled = blocked == null, small = true)
            }
        }
    }

    if (overview?.sharedAccess == false) {
        Text(stringResource(R.string.fw_find_game_permission), style = Fw.Secondary)

        FwButton(stringResource(R.string.fw_allow_file_access), launcher::openStorageSettings, kind = FwButtonKind.Ghost)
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
