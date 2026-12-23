package app.gamenative.wow.ui

import java.io.File
import timber.log.Timber
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.annotation.StringRes
import androidx.compose.ui.Alignment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.produceState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import app.gamenative.R
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import android.graphics.Bitmap
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.GraphicsTuning
import app.gamenative.wow.WrapperSettings
import app.gamenative.wow.debug.DebugLog
import app.gamenative.wow.debug.DebugMark
import app.gamenative.wow.debug.DebugSessions
import app.gamenative.wow.debug.DebugReport
import app.gamenative.wow.debug.DeviceTestReport
import app.gamenative.wow.ui.components.FwChip
import app.gamenative.wow.ui.components.fwFocus
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwButtonKind

/** Settings, Fix a problem: tests, resets, and recording a problem for a report to the maintainers. */
@Composable
internal fun HelpPane(launcher: LauncherController, onOpenControllerTest: () -> Unit, onOpen: (SettingsPage) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var logging by remember { mutableStateOf(DebugLog.isEnabled(context)) }
    var deleting by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    var marks by remember { mutableStateOf(emptyList<File>()) }
    var building by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val backup = newestBackup(launcher)
    LaunchedEffect(Unit) { marks = withContext(Dispatchers.IO) { DebugMark.pictures(context) } }
    fun report(use: suspend (File) -> Unit) {
        building = true
        failed = false
        scope.launch {
            failed = runCatching { use(withContext(Dispatchers.IO) { launcher.debugReport() }) }.onFailure { Timber.w(it, "Report failed") }.isFailure
            building = false
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        report { zip -> withContext(Dispatchers.IO) { DebugReport.save(context, zip, uri) } }
    }

    val tiles = listOf<@Composable (Modifier) -> Unit>(
        { FixTile(stringResource(R.string.fw_set_test_controller), stringResource(R.string.fw_set_test_controller_hint), FwIcons.Controller, onOpenControllerTest, it) },
        {
            val hint = if (backup == null) stringResource(R.string.fw_set_no_backup) else if (backup.isEmpty()) "" else stringResource(R.string.fw_set_restore_layout_hint, backup)
            FixTile(stringResource(R.string.fw_set_restore_layout), hint, FwIcons.Layout, { onOpen(SettingsPage.BACKUPS) }, it)
        },
        {
            val hint = if (reset) R.string.fw_set_reset_graphics_done else R.string.fw_set_reset_graphics_hint
            FixTile(stringResource(R.string.fw_set_reset_graphics), stringResource(hint), FwIcons.Stats, { resetting = true }, it)
        },
        {
            val hint = if (logging) R.string.fw_set_record_on else R.string.fw_set_record_hint
            FixTile(
                stringResource(R.string.fw_set_record),
                stringResource(hint),
                FwIcons.Record,
                {
                    logging = !logging
                    DebugLog.setEnabled(context, logging)
                    deleting = !logging
                },
                it,
                on = logging,
            )
        },
        {
            val title = if (building) R.string.fw_preparing_report else R.string.fw_set_share
            val hint = if (failed) R.string.fw_couldn_t_put_the_report_together_try else R.string.fw_set_share_hint
            FixTile(stringResource(title), stringResource(hint), FwIcons.Share, { report { zip -> DebugReport.share(context, zip) } }, it, enabled = !building, failed = failed)
        },
        { FixTile(stringResource(R.string.fw_set_device_report), stringResource(R.string.fw_set_device_report_hint), FwIcons.Phone, { onOpen(SettingsPage.DEVICE_REPORT) }, it) },
    )
    val columns = if (isNarrowSettings()) 2 else 3
    val rows = tiles.size / columns
    // The tiles fill the screen, unless there are pictures to show under them.
    val height = if (marks.isEmpty()) (LocalConfiguration.current.screenHeightDp.dp - 32.dp - 10.dp * (rows - 1)) / rows else 100.dp
    tiles.chunked(columns).forEach { row ->
        Row(Modifier.heightIn(min = height.coerceAtLeast(100.dp)).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
        }
    }

    FwButton(stringResource(R.string.fw_save), {
        runCatching { picker.launch(DebugReport.fileName()) }.onFailure { failed = true }
    }, kind = FwButtonKind.Ghost, enabled = !building)

    if (marks.isNotEmpty()) MarkedPictures(marks)

    SettingsNote(stringResource(R.string.fw_debug_report_contents))

    if (resetting) {
        FwDialog(
            title = stringResource(R.string.fw_set_reset_graphics_title),
            message = stringResource(R.string.fw_selector_reset_note),
            confirm = stringResource(R.string.fw_set_reset),
            onConfirm = {
                resetting = false
                WrapperSettings.reset(context, launcher.gpu)
                GraphicsTuning.reset(context)
                NextPlay.pending = true
                reset = true
            },
            onDismiss = { resetting = false },
            destructive = true,
        )
    }

    if (!deleting) return
    FwDialog(
        title = stringResource(R.string.fw_debug_delete_title),
        message = stringResource(R.string.fw_debug_delete_text),
        confirm = stringResource(R.string.fw_storage_delete),
        onConfirm = {
            deleting = false
            scope.launch {
                withContext(Dispatchers.IO) { DebugSessions.clear(context) }
                marks = emptyList()
            }
        },
        onDismiss = { deleting = false },
        dismiss = stringResource(R.string.fw_debug_keep),
        destructive = true,
    )
}

/** One way to fix a problem. [on] makes it a switch; null makes it a button. */
@Composable
private fun FixTile(
    title: String,
    hint: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier,
    on: Boolean? = null,
    enabled: Boolean = true,
    failed: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val ink = if (on == true) Fw.BrassInk else Fw.Bone
    val activate = if (on == null) {
        Modifier.clickable(enabled = enabled, interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
    } else {
        Modifier.toggleable(on, interaction, indication = null, enabled = enabled, role = Role.Switch) { onClick() }
    }
    val hintColor = if (failed) Fw.Warn else if (on == true) Fw.BrassInk else Fw.Ash
    Column(
        modifier
            .alpha(if (enabled) 1f else 0.6f)
            .fwFocus(interaction, Fw.RowShape, lift = false)
            .background(if (on == true) Fw.Brass else Fw.Dialog, Fw.RowShape)
            .then(activate)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(28.dp))

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = Fw.Heading.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight(700), color = ink), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)

            Text(
                hint,
                style = Fw.Secondary.copy(fontSize = 12.sp, lineHeight = 18.sp, color = hintColor),
                modifier = if (failed) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The pictures of the marked problems. They stay on the phone, for the player to show what went wrong. */
@Composable
private fun MarkedPictures(marks: List<File>) {
    Text(stringResource(R.string.fw_debug_pictures), style = Fw.Secondary)

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        marks.forEachIndexed { index, mark ->
            val picture by produceState<Bitmap?>(null, mark) { value = withContext(Dispatchers.IO) { DebugMark.preview(mark) } }
            Column(Modifier.width(168.dp)) {
                picture?.let { Image(it.asImageBitmap(), contentDescription = null, Modifier.fillMaxWidth().height(78.dp), contentScale = ContentScale.Crop) }

                Text(stringResource(R.string.fw_debug_picture, index + 1), style = Fw.Secondary)
            }
        }
    }
}

internal fun copyText(context: Context, text: String): Boolean {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
    clipboard.setPrimaryClip(ClipData.newPlainText("ForeverGo report", text))
    return true
}

/** An answer in the device test report. [report] is what the copied text says, in English for the maintainers. */
private class TestAnswer(@StringRes val label: Int, val report: String)

private val TEST_RESULTS = listOf(
    TestAnswer(R.string.fw_device_test_works, "Works"),
    TestAnswer(R.string.fw_device_test_partly, "Partly"),
    TestAnswer(R.string.fw_device_test_fails, "Doesn't work"),
)

private val TEST_HEAT = listOf(
    TestAnswer(R.string.fw_device_test_cool, "Cool"),
    TestAnswer(R.string.fw_device_test_warm, "Warm"),
    TestAnswer(R.string.fw_device_test_hot, "Hot"),
)

/** Fix a problem, Device report: the player's answers, the exact text to copy and two ways to copy it, then the full diagnostics. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeviceTestPage(onClose: () -> Unit, gpuEdition: String? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    var heat by rememberSaveable { mutableStateOf<String?>(null) }
    var notes by rememberSaveable { mutableStateOf("") }
    var copied by remember { mutableStateOf<Int?>(null) }
    val report by produceState<DeviceTestReport?>(null) { value = withContext(Dispatchers.IO) { DeviceTestReport.of(context) } }
    val text = remember(report, result, heat, notes) { report?.forDiscord(result, heat, notes) }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SettingsBackButton(onClose)
            Text(
                stringResource(R.string.fw_set_device_report),
                style = Fw.Title.copy(fontSize = 18.sp),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("${stringResource(R.string.fw_settings)} › ${stringResource(R.string.fw_set_fix)}", style = Fw.Data, modifier = Modifier.padding(end = 12.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Fw.Rule))
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.fw_device_test_hint), style = Fw.Secondary)
            TestAnswerRow(R.string.fw_device_test_result, TEST_RESULTS, result) { result = it }
            TestAnswerRow(R.string.fw_device_test_heat, TEST_HEAT, heat) { heat = it }
            OutlinedTextField(
                notes,
                { notes = it.take(DeviceTestReport.NOTES_LIMIT) },
                Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.fw_device_test_notes)) },
                textStyle = Fw.Text,
                maxLines = 4,
            )
            CopiedText(R.string.fw_device_test_preview, text ?: stringResource(R.string.fw_preparing_report))
            CopiedText(R.string.fw_device_test_prompt, DeviceTestReport.ASSISTANT_PROMPT)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FwButton(stringResource(R.string.fw_device_test_copy), {
                    if (copyText(context, text.orEmpty())) copied = R.string.fw_device_test_copied
                }, enabled = text != null)
                FwButton(stringResource(R.string.fw_device_test_copy_ai), {
                    if (copyText(context, DeviceTestReport.ASSISTANT_PROMPT + "\n\n" + text)) copied = R.string.fw_device_test_copied_ai
                }, kind = FwButtonKind.Ghost, enabled = text != null)
                FwButton(stringResource(R.string.fw_copy_diagnostics), {
                    scope.launch { if (copyText(context, withContext(Dispatchers.IO) { DebugReport.diagnostics(context) })) copied = R.string.fw_diagnostics_copied }
                }, kind = FwButtonKind.Ghost)
            }
            copied?.let { message ->
                Text(
                    stringResource(message),
                    style = Fw.Secondary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (gpuEdition != null) FwSection(stringResource(R.string.fw_device)) { Text(stringResource(R.string.fw_gpu_profile, gpuEdition), style = Fw.Data) }
        }
    }
}

/** One question of the device test report. Picking the chosen answer again takes it back. */
@Composable
private fun TestAnswerRow(@StringRes label: Int, answers: List<TestAnswer>, picked: String?, onPick: (String?) -> Unit) {
    val question = stringResource(label)
    FwSection(question) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            answers.forEach { answer ->
                val name = stringResource(answer.label)
                val on = answer.report == picked
                FwChip(
                    name,
                    on,
                    { onPick(if (on) null else answer.report) },
                    Modifier.semantics {
                        selected = on
                        contentDescription = "$question, $name"
                    },
                )
            }
        }
    }
}

/** A text as it will be copied. It takes focus, so a controller can scroll to it. */
@Composable
private fun CopiedText(@StringRes label: Int, text: String) {
    val interaction = remember { MutableInteractionSource() }
    FwSection(stringResource(label)) {
        Text(
            text,
            style = Fw.Data,
            modifier = Modifier
                .fillMaxWidth()
                .fwFocus(interaction, Fw.CardShape, lift = false)
                .background(Fw.Stone, Fw.CardShape)
                .border(1.dp, Fw.Rule, Fw.CardShape)
                .focusable(interactionSource = interaction)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}
