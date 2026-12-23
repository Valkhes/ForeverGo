package app.gamenative.wow.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.gamenative.R
import app.gamenative.wow.GraphicsTuning
import app.gamenative.wow.WrapperSettings
import app.gamenative.wow.debug.DebugLog
import app.gamenative.wow.debug.DebugMark
import app.gamenative.wow.debug.DebugReport
import app.gamenative.wow.debug.DebugSessions
import app.gamenative.wow.debug.DeviceTestReport
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwChevron
import app.gamenative.wow.ui.components.FwChip
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwField
import app.gamenative.wow.ui.components.FwGroup
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.components.FwSwitchRow
import app.gamenative.wow.ui.components.fwCard
import app.gamenative.wow.ui.components.fwFocus
import app.gamenative.wow.ui.theme.Fw
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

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

    SettingsPair(
        {
            FwGroup {
                FwNavRowWithHint(stringResource(R.string.fw_set_test_controller), stringResource(R.string.fw_set_test_controller_hint), FwIcons.Controller, onOpenControllerTest)

                val restoreHint = if (backup == null) stringResource(R.string.fw_set_no_backup) else if (backup.isEmpty()) " " else stringResource(R.string.fw_set_restore_layout_hint, backup)
                FwNavRowWithHint(stringResource(R.string.fw_set_restore_layout), restoreHint, FwIcons.Layout, { onOpen(SettingsPage.BACKUPS) })

                val resetHint = if (reset) R.string.fw_set_reset_graphics_done else R.string.fw_set_reset_graphics_hint
                FwSettingRow(stringResource(R.string.fw_set_reset_graphics), subtitle = stringResource(resetHint), onClick = { resetting = true }, icon = FwIcons.FixStick)
            }
        },
        {
            FwGroup {
                FwSwitchRow(
                    title = stringResource(R.string.fw_set_record),
                    checked = logging,
                    onCheckedChange = {
                        logging = it
                        DebugLog.setEnabled(context, it)
                        deleting = !it
                    },
                    subtitle = stringResource(if (logging) R.string.fw_set_record_on else R.string.fw_set_record_hint),
                    icon = FwIcons.Record,
                )

                ReportRow(
                    building = building,
                    failed = failed,
                    onShare = { report { zip -> DebugReport.share(context, zip) } },
                    onSave = { runCatching { picker.launch(DebugReport.fileName()) }.onFailure { failed = true } },
                )

                FwNavRowWithHint(stringResource(R.string.fw_set_device_report), stringResource(R.string.fw_set_device_report_hint), FwIcons.Phone, { onOpen(SettingsPage.DEVICE_REPORT) })
            }
        },
    )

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

/** A row that opens something, with a line that always says what for. */
@Composable
private fun FwNavRowWithHint(title: String, hint: String, icon: ImageVector, onClick: () -> Unit) =
    FwSettingRow(title, subtitle = hint, onClick = onClick, icon = icon) { FwChevron() }

/** The row shares the report, the button beside it saves the same one as a file. */
@Composable
private fun ReportRow(building: Boolean, failed: Boolean, onShare: () -> Unit, onSave: () -> Unit) = Column(verticalArrangement = Arrangement.Center) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FwSettingRow(
            title = stringResource(if (building) R.string.fw_preparing_report else R.string.fw_set_share),
            modifier = Modifier.weight(1f),
            subtitle = stringResource(R.string.fw_set_share_hint),
            enabled = !building,
            onClick = onShare,
            icon = FwIcons.Share,
        )

        FwButton(stringResource(R.string.fw_save), onSave, Modifier.padding(start = 6.dp, end = 14.dp), kind = FwButtonKind.Ghost, enabled = !building, small = true)
    }

    if (failed) GroupWarning(stringResource(R.string.fw_couldn_t_put_the_report_together_try))
}

/** The pictures of the marked problems. They stay on the phone, for the player to show what went wrong. */
@Composable
private fun MarkedPictures(marks: List<File>) {
    SettingsHeading(stringResource(R.string.fw_debug_pictures))

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        marks.forEachIndexed { index, mark ->
            val picture by produceState<Bitmap?>(null, mark) { value = withContext(Dispatchers.IO) { DebugMark.preview(mark) } }
            Column(Modifier.width(168.dp)) {
                picture?.let { Image(it.asImageBitmap(), contentDescription = null, Modifier.fillMaxWidth().height(78.dp).clip(Fw.CardShape), contentScale = ContentScale.Crop) }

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
        SettingsPageHeader(stringResource(R.string.fw_set_device_report), onClose)

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 21.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.fw_device_test_hint), style = Fw.Secondary)

            SettingsPair(
                { TestAnswerRow(R.string.fw_device_test_result, TEST_RESULTS, result) { result = it } },
                { TestAnswerRow(R.string.fw_device_test_heat, TEST_HEAT, heat) { heat = it } },
            )

            FwField(notes, { notes = it.take(DeviceTestReport.NOTES_LIMIT) }, stringResource(R.string.fw_device_test_notes), Modifier.fillMaxWidth(), maxLines = 4)

            CopiedText(R.string.fw_device_test_preview, text ?: stringResource(R.string.fw_preparing_report))
            CopiedText(R.string.fw_device_test_prompt, DeviceTestReport.ASSISTANT_PROMPT)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FwButton(stringResource(R.string.fw_device_test_copy), {
                    if (copyText(context, text.orEmpty())) copied = R.string.fw_device_test_copied
                }, enabled = text != null, small = true)
                FwButton(stringResource(R.string.fw_device_test_copy_ai), {
                    if (copyText(context, DeviceTestReport.ASSISTANT_PROMPT + "\n\n" + text)) copied = R.string.fw_device_test_copied_ai
                }, kind = FwButtonKind.Ghost, enabled = text != null, small = true)
                FwButton(stringResource(R.string.fw_copy_diagnostics), {
                    scope.launch { if (copyText(context, withContext(Dispatchers.IO) { DebugReport.diagnostics(context) })) copied = R.string.fw_diagnostics_copied }
                }, kind = FwButtonKind.Ghost, small = true)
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
                .fwCard()
                .focusable(interactionSource = interaction)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}
