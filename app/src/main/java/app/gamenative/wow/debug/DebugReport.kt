package app.gamenative.wow.debug

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import androidx.core.content.FileProvider
import android.os.SystemClock
import app.gamenative.BuildConfig
import app.gamenative.ui.screen.wow.CONTAINER_ID
import app.gamenative.ui.screen.wow.GamePath
import app.gamenative.utils.LsfgVkManager
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.FrameGeneration
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.GraphicsRecovery
import app.gamenative.wow.GraphicsTuning
import app.gamenative.wow.WrapperSettings
import app.gamenative.wow.product.InstallRegistry
import app.gamenative.wow.product.RenderSizes
import app.gamenative.wow.touch.BeaconState
import app.gamenative.wow.touch.TouchOption
import app.gamenative.wow.touch.TouchSession
import app.gamenative.wow.touch.TouchSettings
import app.gamenative.wow.ui.components.Links
import com.winlator.container.ContainerManager
import com.winlator.core.FileUtils
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

/**
 * Settings, Share debug report: one zip with a summary of the device and settings, Copy diagnostics, the app's logs,
 * the game's own logs and the controller test. The [Redactor] goes over everything first, but it can miss a
 * detail in a raw log, so the zip is only for the maintainers who ask for it, never for a public issue.
 */
object DebugReport {
    private const val MAX_FILE_BYTES = 1_000_000L
    private const val MAX_LOGCAT_CHARS = 3_000_000
    private const val NEWEST_LOGS = 8
    internal const val MAX_ZIP_BYTES = 9_500_000
    private const val ZIP_ENTRY_BYTES = 200
    internal const val JSON_VERSION = 1

    /**
     * The game's own logs that go in, under these names. Not the chat and combat logs, nor Voice.log, which name other people,
     * nor any file a player put there: its name alone can be a chat line.
     */
    private val GAME_LOGS = listOf(
        "Client.log", "Connection.log", "WowConnection.log", "gx.log", "Hotfix.log", "Tact.log", "Aurora.log", "BrowserLogin.log",
        "ComponentRequests.log", "threadpool.log", "Sound.log", "General.log", "taint.log", "FrameXML.log",
    )
    private val CRASH_LOG = Regex("""(?:pluvia_crash|stall)_[\d_-]+\.txt""")

    // GitHub refuses links over 8 KB, and one opened signed out is encoded a second time on its way through the sign-in page.
    internal const val MAX_ISSUE_URL = 5000

    /** The game's folder from the last launch, for the in-game Report issue (the quick menu has no launcher). */
    @Volatile var gameFolder: File? = null

    /** The game's folder, also before the first launch since the app started. */
    internal fun gameFolder(context: Context): File? =
        gameFolder ?: InstallRegistry(context).active()?.let { File(it.root, it.product.flavorDir) }

    /** For a text that is copied or put in a link: it can repeat a name that only the game's logs hold. */
    internal fun redactor(context: Context): Redactor {
        val game = gameFolder(context)
        val logs = game?.let(::gameLogs).orEmpty().mapNotNull { runCatching { tail(it.second) }.getOrNull() }
        return Redactor.of(context, game, logs)
    }

    /** One file of the report. The higher [rank], the sooner it's left out when the report gets too big. */
    private class Entry(val name: String, val bytes: ByteArray, val rank: Int)

    /**
     * Builds the zip in the cache folder. [summary] is "label: value" lines from the caller's state. The pictures of the marks stay
     * on the phone: chat, names and a login screen can be in them. It's kept under [MAX_ZIP_BYTES], which is what Discord takes.
     */
    fun build(context: Context, summary: List<String>, gameFolder: File?, secrets: Collection<String>): File {
        WineFlightRecorder.flushNow()
        SessionTelemetry.sampleNow("report")
        DebugMark.awaitSaved()
        DebugTimeline.flushNow()
        val dir = File(context.cacheDir, "debug_report").apply { FileUtils.delete(this); mkdirs() }
        val zip = File(dir, fileName())
        val external = context.getExternalFilesDir(null) ?: context.filesDir
        val files = LinkedHashMap<String, String>()
        val broken = StringBuilder()
        // A part that can't be read is named in the report and doesn't cost the rest of it.
        fun <T> part(name: String, otherwise: T, read: () -> T) = runCatching(read).getOrElse {
            Timber.w(it, "Report without $name")
            broken.append("$name: ${it.stackTraceToString()}\n")
            otherwise
        }
        fun put(name: String, read: () -> String) = part(name, "", read).let { if (it.isNotEmpty()) files[name] = it }
        fun putFile(name: String, file: File, clean: (String) -> String = { it }) {
            if (file.isFile) put(name) { clean(tail(file)) }
        }

        val sessions = part("sessions", emptyList()) { SessionReport.all(context, gameFolder) }
        // The last game is what a report is about. Without one it's this run of the app.
        val main = sessions.firstOrNull { it.session.game } ?: sessions.firstOrNull()
        val facts = part("phone", emptyMap()) { PhoneLog.facts(context) }
        val settings = part("settings", emptyMap()) { changedSettings(context) }
        val graphics = part("last graphics", null) { lastGraphics(context) }?.let { "Last graphics launch: $it" }
        val place = GamePlace.of(context, gameFolder?.parentFile ?: File(GamePath.load(context)))
        val frameGeneration = part("frame generation", JSONObject()) { frameGeneration(context) }
        val systemExtras = part("system", emptyList()) { listOf(
            "Game place: ${place ?: "unknown"}",
            "Frame generation settings: ${frameGeneration.keys().asSequence().joinToString { "$it ${frameGeneration[it]}" }}",
            "Memory page size: ${GameConfigSnapshot.memoryPageSize()}",
            "Vulkan hardware: ${GameConfigSnapshot.vulkanHardwareSummary(context)}",
            "Free storage: ${GameConfigSnapshot.storageSummary(context, gameFolder)}",
            "Shader caches: ${GameConfigSnapshot.shaderCacheSummary(context)}",
        ) }
        val configSection = part("config", null) { GameConfigSnapshot.configSection(gameFolder) }?.let { "\n$it\n" }.orEmpty()
        val known = summary + systemExtras + listOfNotNull(graphics, part("driver evidence", null) { DriverEvidence.summary(context) })
        files["summary.txt"] = part("overview", "") { main?.let { overview(it, settings) }.orEmpty() } + summaryText(known) +
            facts.map { (name, value) -> "Phone, $name: $value" }.joinToString("\n", "\n", "\n") + configSection + "\n" +
            part("launches", "") { LaunchHistory.report(context) } + "\n" + part("exits", "") { GraphicsRecovery.exitReport(context) }
        put("summary.json") {
            summaryJson(main, sessions, facts, settings, known).put("game", place?.json() ?: JSONObject.NULL).put("frameGeneration", frameGeneration).put("launches", launchesJson(context)).toString(1)
        }
        sessions.forEach { session ->
            val at = if (session === main) "" else "sessions/${session.session.dir.name}/"
            put("${at}timeline.log") { session.timeline() }
            for (stream in listOf(DebugStream.LOGCAT, DebugStream.WINE)) {
                put(at + stream.file) { SessionFiles.read(session.session.dir, stream).takeIf { it.isNotEmpty() }?.let { SessionReport(session.session, it, emptyList()).timeline() }.orEmpty() }
            }
            for (name in listOf(VulkanDump.PHONE, VulkanDump.GAME)) File(session.session.dir, name).takeIf { it.isFile }?.let { put(at + name) { it.readText() } }
            session.marks.forEach { putFile("${at}marks/${it.name}/${DebugMark.STATE}", File(it, DebugMark.STATE)) }
        }
        put("diagnostics.txt") { rawDiagnostics(context) }
        put("logcat.txt") { logcat() }
        putFile("app.log", File(DebugLog.dir(context), "app.log"))
        putFile("app.log.1", File(DebugLog.dir(context), "app.log.1"))
        putFile("telemetry.log", SessionTelemetry.file(context))
        putFile("telemetry.prev.log", SessionTelemetry.previousFile(context))
        val wineLogs = WineFlightRecorder.dir(context)
        putFile("wine_flight.log", File(wineLogs, WineFlightRecorder.FILE_CURRENT))
        putFile("wine_flight.prev.log", File(wineLogs, WineFlightRecorder.FILE_PREVIOUS))
        putFile("wine_debug.log", File(wineLogs, WineFlightRecorder.DEBUG_CURRENT))
        putFile("wine_debug.log.1", File(wineLogs, WineFlightRecorder.DEBUG_PREVIOUS))
        newest(File(external, "crash_logs"), 5) { CRASH_LOG.matches(it.name) }.forEach { putFile("crash_logs/${it.name}", it) }
        gameFolder?.let { game ->
            gameLogs(game).forEach { (name, file) -> putFile("game/Logs/$name", file, SessionReport::gameLog) }
            // A crash report's name is the player's to change; its number is the order, newest first.
            newest(File(game, "Errors"), 5) { it.extension.lowercase() == "txt" }.forEachIndexed { index, file -> putFile("game/Errors/${index + 1}.txt", file, SessionReport::gameLog) }
        }
        if (broken.isNotEmpty()) files["summary_missing.txt"] = broken.toString()

        // Only once everything is read: a name found in one file can be in any other.
        val redactor = Redactor.of(context, gameFolder, files.values, secrets)
        val entries = files.map { (name, text) -> Entry(name, redactor.clean(text).toByteArray(), rank(name)) }.toMutableList()
        entries.firstOrNull { it.name == "timeline.log" }?.let { timeline ->
            SessionReport.parts(String(timeline.bytes)).forEach { (name, text) -> entries += Entry("parts/$name.log", text.toByteArray(), rank("parts/")) }
        }
        fit(zip, entries)
        return zip
    }

    /** What to give up first in a report that's too big for Discord. 0 always stays. */
    private fun rank(name: String) = when {
        name.startsWith("summary") || name == "timeline.log" || name == "diagnostics.txt" -> 0
        name.startsWith("vulkan_") || name.startsWith("crash_logs") || name.startsWith("game/Errors") -> 1
        name.startsWith("marks/") -> 2
        name.startsWith("game/") || name.startsWith("wine_flight") || name.startsWith("telemetry") -> 3
        name == DebugStream.WINE.file || name == DebugStream.LOGCAT.file -> 4
        name.startsWith("sessions/") -> if (name.endsWith("timeline.log")) 5 else 8
        name.startsWith("parts/") -> 7
        else -> 6
    }

    internal fun packed(bytes: ByteArray) = java.io.ByteArrayOutputStream().also { out -> java.util.zip.DeflaterOutputStream(out).use { it.write(bytes) } }.size()

    private fun fit(zip: File, entries: List<Entry>, limit: Int = MAX_ZIP_BYTES) {
        val sizes = entries.associateWith { packed(it.bytes) + ZIP_ENTRY_BYTES }
        val kept = entries.toMutableList()
        val left = ArrayList<String>()
        while (kept.sumOf { sizes.getValue(it) } > limit) {
            val next = kept.filter { it.rank > 0 }.maxWithOrNull(compareBy({ it.rank }, { sizes.getValue(it) })) ?: break
            kept -= next
            left += next.name
        }
        val note = if (left.isEmpty()) "" else "\nLeft out to stay under ${limit / 1_000_000} MB: ${left.joinToString()}\n"
        ZipOutputStream(zip.outputStream().buffered()).use { out ->
            kept.forEach {
                out.putNextEntry(ZipEntry(it.name))
                out.write(it.bytes)
                if (it.name == "summary.txt") out.write(note.toByteArray())
                out.closeEntry()
            }
        }
    }

    /** The top of summary.txt: what happened, for someone who reads nothing else. */
    private fun overview(report: SessionReport, settings: Map<String, String>) = buildString {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US)
        fun at(wall: Long?) = wall?.let { " (${time.format(Date(it))})" }.orEmpty()
        report.game()?.let { (start, end, how) ->
            appendLine("Last game: ${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(start))}, ${time.format(Date(start))} to ${time.format(Date(end))}, ${(end - start) / 1000} s, $how")
            appendLine()
        }
        appendLine("What went wrong")
        report.findings.forEach { appendLine("- ${it.text}${at(it.at)}") }
        if (report.findings.isEmpty()) appendLine("- nothing the app noticed")
        appendLine()
        appendLine("Problems the player marked: ${report.marks.size}")
        report.lines.filter { it.part == "mark" && it.level == 'E' }.forEach { appendLine("- ${it.text}${at(it.time.wall)}") }
        appendLine()
        appendLine("Settings that differ from the default")
        settings.forEach { (name, value) -> appendLine("- $name = $value") }
        if (settings.isEmpty()) appendLine("- none")
        appendLine()
    }

    private fun changedSettings(context: Context): Map<String, String> = buildMap {
        TouchOption.entries.forEach { option ->
            val value: Any = if (option.default is Boolean) TouchSettings.bool(context, option) else TouchSettings.float(context, option)
            if (value != option.default) put(option.key, "$value")
        }
        TouchSettings.uiMode(context).key.takeIf { it != "auto" }?.let { put("uiMode", it) }
        WrapperSettings.chosen(context).name.takeIf { it != "AUTO" }?.let { put("wrapper", it) }
        GraphicsDrivers.chosen(context)?.let { put("driver", it) }
        GraphicsTuning.snapshot(context).takeIf { it.isNotEmpty() }?.let { put("graphicsTuning", it) }
        if (FrameGeneration.isArmed(context)) put("frameGeneration", "on")
        FrameGeneration.engine(context).takeIf { it != FrameGenEngine.LSFG }?.let { put("frameGenerationEngine", it.key) }
        put("resolution", RenderSizes.selected.label)
    }

    /** For the bots. Names stay, new ones are only added; [JSON_VERSION] goes up when one has to change its meaning. */
    private fun summaryJson(main: SessionReport?, sessions: List<SessionReport>, facts: Map<String, String>, settings: Map<String, String>, known: List<String>) = JSONObject()
        .put("version", JSON_VERSION)
        .put("app", JSONObject().put("name", BuildConfig.VERSION_NAME).put("code", BuildConfig.VERSION_CODE))
        .put("phone", JSONObject().put("manufacturer", Build.MANUFACTURER).put("model", Build.MODEL).put("soc", soc).put("api", Build.VERSION.SDK_INT).put("facts", JSONObject(facts)))
        .put("settings", JSONObject(settings))
        .put("details", JSONObject(known.filter { ": " in it }.associate { it.substringBefore(": ") to it.substringAfter(": ") }))
        .put("session", main?.let(::sessionJson) ?: JSONObject.NULL)
        .put("olderSessions", JSONArray(sessions.filter { it !== main }.map(::sessionJson)))

    /** What the player has set, whether or not it runs. The multiplier belongs to the game's container, and is 0 when the Quick Menu has it off. */
    private fun frameGeneration(context: Context): JSONObject {
        val multiplier = ContainerManager(context).getContainerById(CONTAINER_ID)?.let(LsfgVkManager::multiplier)
        return JSONObject().put("on", FrameGeneration.isEnabled(context)).put("engine", FrameGeneration.engine(context).fullName)
            .put("multiplier", multiplier ?: JSONObject.NULL).put("losslessDll", FrameGeneration.hasDll(context))
            .put("backend", FrameGeneration.backend(context) ?: LsfgVkManager.BACKEND_NATIVE)
    }

    /** Newest first. A change of place between two launches shows here. */
    private fun launchesJson(context: Context) = JSONArray(
        LaunchHistory.list(context).asReversed().map { launch ->
            JSONObject().put("at", launch.at).put("app", launch.app).put("place", launch.place ?: JSONObject.NULL).put("wrapper", launch.wrapper).put("driver", launch.planned)
                .put("dxvk", launch.dxvk).put("resolution", launch.resolution).put("frameGeneration", launch.frameGeneration).put("engine", launch.engine ?: JSONObject.NULL)
                .put("seconds", launch.seconds ?: JSONObject.NULL).put("ended", launch.ended ?: JSONObject.NULL)
        },
    )

    private fun sessionJson(report: SessionReport) = JSONObject()
        .put("id", report.session.dir.name)
        .put("startedAt", report.session.started.wall)
        .put("app", report.session.app)
        .put("game", report.session.game)
        .put("lines", report.lines.size)
        .put("lastGame", report.game()?.let { (start, end, how) -> JSONObject().put("startedAt", start).put("endedAt", end).put("ending", how) } ?: JSONObject.NULL)
        .put("findings", JSONArray(report.findings.map { JSONObject().put("id", it.id).put("text", it.text).put("at", it.at ?: JSONObject.NULL) }))
        .put("marks", JSONArray(report.marks.map { JSONObject().put("number", it.name.toIntOrNull() ?: 0).put("picture", File(it, DebugMark.PICTURE).isFile) }))

    // Keep the last launch choice available after a process crash, even if logcat has rolled over.
    internal fun recordGraphics(context: Context, summary: String) {
        context.getSharedPreferences("graphics_diagnostics", Context.MODE_PRIVATE)
            .edit().putString("last_launch", summary).apply()
    }

    /** What [recordGraphics] kept, not redacted yet, or null before the first launch. */
    private fun lastGraphics(context: Context): String? =
        context.getSharedPreferences("graphics_diagnostics", Context.MODE_PRIVATE).getString("last_launch", null)

    /** Copy diagnostics includes the last selected graphics configuration, even after a crash. */
    fun diagnostics(context: Context): String = redactor(context).clean(rawDiagnostics(context))

    private fun rawDiagnostics(context: Context): String {
        val graphics = lastGraphics(context)
        val touch = TouchOption.entries.associate { it.key to if (it.default is Boolean) TouchSettings.bool(context, it) else TouchSettings.float(context, it) }
        val extra = mapOf("uiMode" to TouchSettings.uiMode(context).key, "stickDeadzone" to TouchSettings.stickDeadzone(context), "session" to TouchSession.mode)
        val beaconAge = TouchSession.beaconAt.takeIf { it > 0 }?.let { SystemClock.uptimeMillis() - it }
        val details = diagnosticsText(
            "ForeverGo ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            touch + extra, InputRouting.recent(), TouchSession.beacon?.bits, beaconAge,
        )
        val evidence = "\n" + DriverEvidence.summary(context) + "\n\n" + GraphicsRecovery.exitReport(context)
        return if (graphics == null) details + evidence else details + "\nLast graphics launch\n" + graphics + evidence
    }

    /** Pure, unit tested. [input] is cut to its last [InputRouting.LOG_LINES]. */
    fun diagnosticsText(
        app: String,
        device: String,
        touch: Map<String, Any>,
        input: List<String>,
        beacon: Int?,
        beaconAgeMs: Long?,
    ) = buildString {
        appendLine(app)
        appendLine("Device: $device")
        appendLine()
        appendLine("Touch settings")
        touch.forEach { (key, value) -> appendLine("$key = $value") }
        appendLine()
        appendLine("Last beacon")
        appendLine(beacon?.let { "0x%06x, ${beaconAgeMs ?: "?"} ms ago: ${beaconFlags(BeaconState(it))}".format(it) } ?: "none")
        appendLine()
        appendLine("Input (last ${InputRouting.LOG_LINES})")
        input.takeLast(InputRouting.LOG_LINES).forEach { appendLine(it) }
    }

    private fun beaconFlags(b: BeaconState) = listOf(
        "session" to b.session, "window" to b.window, "uiHover" to b.uiHover, "typing" to b.typing, "edit" to b.edit, "padUi" to b.padUi,
        "combat" to b.combat, "lowHp" to b.lowHp, "noPad" to b.noPad, "cursorItem" to b.cursorItem, "alert" to b.alert,
        "interact" to b.interact, "hub" to b.hub, "dirty" to b.dirty,
    ).filter { it.second }.joinToString(" ") { it.first } + " kind=${b.kind} dock=%.2f".format(Locale.US, b.dockRight)

    fun fileName() = "ForeverGo-report-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.zip"

    /** Android's file app isn't in the share sheet, so the report also goes straight to a [target] the player picked there. */
    fun save(context: Context, zip: File, target: Uri) {
        val out = context.contentResolver.openOutputStream(target) ?: throw IOException("Can't write the report")
        out.use { zip.inputStream().use { input -> input.copyTo(it) } }
    }

    fun share(context: Context, zip: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zip)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/zip")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "ForeverGo debug report")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share debug report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Quick menu Report issue: GitHub's bug form opens with the device, the version and the short report filled in. */
    fun reportIssue(context: Context) {
        val device = "${Build.MANUFACTURER} ${Build.MODEL}"
        val report = DeviceTestReport.of(context)
        Links.open(context, issueUrl(BuildConfig.GITHUB_REPO, device, soc, Build.VERSION.RELEASE, LaunchHistory.appVersion, report))
    }

    /**
     * Pure. bug_report.yml's field ids take query values. The oldest launches are left out of [report] until the link fits.
     */
    internal fun issueUrl(repo: String, device: String, soc: String, android: String, version: String, report: DeviceTestReport): String {
        fun q(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        val form = "https://github.com/$repo/issues/new?template=bug_report.yml" +
            "&device=${q(device)}&soc=${q(soc)}&android=${q(android)}&version=${q(version)}"
        return (report.launches.size downTo 0).map { "$form&graphics=${q(report.text(launches = it))}" }
            .firstOrNull { it.length <= MAX_ISSUE_URL } ?: form
    }

    internal val soc: String
        get() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return Build.HARDWARE
            return "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}"
        }

    private fun summaryText(summary: List<String>) = buildString {
        appendLine("ForeverGo ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else "unknown"
        appendLine("Chip: $soc, hardware ${Build.HARDWARE}")
        summary.forEach { appendLine(it) }
        appendLine()
        appendLine("Input devices")
        runCatching { InputRouting.devices().forEach { appendLine(InputRouting.describe(it)) } }
        if (ControllerTestLog.presses.isNotEmpty()) {
            appendLine()
            append(ControllerTestLog.report(emptyList()).substringBefore("\nInput devices"))
        }
    }

    /**
     * The app's part of the system log: every process running as this app, so Wine and the processes it starts
     * are included, as are Android's denials of them and an earlier run of the app that's still in the buffer.
     * Apps can read their own lines without any permission. Older logcats without `--uid` get this process only.
     */
    private fun logcat(): String = runCatching {
        val (status, text) = runLogcat("--uid", Process.myUid().toString())
        val output = if (status == 0) text else runLogcat("--pid", Process.myPid().toString()).second
        output.takeLast(MAX_LOGCAT_CHARS)
    }.getOrElse { "logcat unavailable: ${it.message}" }

    private fun runLogcat(vararg filter: String): Pair<Int, String> {
        val proc = ProcessBuilder(listOf("logcat", "-d", "-v", "threadtime") + filter).redirectErrorStream(true).start()
        val text = proc.inputStream.use { String(it.readBytes()) }
        return proc.waitFor() to text
    }

    private fun newest(dir: File, count: Int, wanted: (File) -> Boolean): List<File> =
        dir.listFiles { f -> f.isFile && wanted(f) }.orEmpty().sortedByDescending { it.lastModified() }.take(count)

    /** The newest of [GAME_LOGS] in the game's Logs, each with its name from the list. */
    private fun gameLogs(game: File): List<Pair<String, File>> {
        val known = GAME_LOGS.associateBy { it.lowercase() }
        return newest(File(game, "Logs"), NEWEST_LOGS) { it.name.lowercase() in known }.map { known.getValue(it.name.lowercase()) to it }
    }

    /** The last [MAX_FILE_BYTES] of a file: the end of a log is where a problem shows. */
    private fun tail(file: File): String = RandomAccessFile(file, "r").use { raf ->
        val start = (raf.length() - MAX_FILE_BYTES).coerceAtLeast(0)
        raf.seek(start)
        val bytes = ByteArray((raf.length() - start).toInt())
        raf.readFully(bytes)
        (if (start > 0) "[earlier lines left out]\n" else "") + String(bytes)
    }
}
