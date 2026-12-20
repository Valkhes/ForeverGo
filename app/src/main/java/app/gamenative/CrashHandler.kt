package app.gamenative

import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import app.gamenative.wow.debug.DebugReport
import app.gamenative.wow.debug.Redactor
import app.gamenative.wow.product.GameAccounts
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * A local running crash handler.
 * Any uncaught exceptions will be saved located locally in a text file, aka: Crash Report.
 * File location: /<user storage>/Android/data/app.gamenative/files/crash_logs/
 */
class CrashHandler(
    private val context: Context,
    private val defaultHandler: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {

    companion object {
        private const val LOG_CAT_COUNT = 256
        private const val CRASH_FILE_HISTORY_COUNT = 5
        private const val CRASH_FILE = "pluvia_crash_"
        private const val MAX_CAUSES = 10

        // Together with the debug log's own wait these stay under the 5 seconds after which Android calls the app frozen.
        private const val CLEAN_MS = 1_500L
        private const val FILES_MS = 500L

        /** A crash this soon after the last one wasn't the player opening the app again, and gets no screen: it could go on forever. */
        private const val SCREEN_EVERY_MS = 5_000L

        val timestamp: String
            get() = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.getDefault()).format(Date())

        /**
         * Logcat command
         */
        private fun logcatCommand(count: Int): String = "logcat -d -t $count --pid=${android.os.Process.myPid()}"

        fun initialize(context: Context) {
            val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
            val crashHandler = CrashHandler(context.applicationContext, defaultHandler)
            Thread.setDefaultUncaughtExceptionHandler(crashHandler)
        }

        /**
         * Helper method to get logcat info live
         */
        fun getAppLogs(lineCount: Int = LOG_CAT_COUNT): String {
            var process: Process? = null
            var reader: BufferedReader? = null

            return try {
                process = Runtime.getRuntime().exec(logcatCommand(lineCount))
                reader = BufferedReader(InputStreamReader(process.inputStream))

                val log = StringBuilder()
                var line: String?

                while (reader.readLine().also { line = it } != null) {
                    log.append(line).append("\n")
                }

                log.toString()
            } catch (e: Exception) {
                "Failed to capture logs: ${e.message}"
            } finally {
                reader?.close()
                process?.destroy()
            }
        }
    }

    private val crashFileDir by lazy {
        File(context.getExternalFilesDir(null) ?: context.filesDir, "crash_logs").apply {
            if (!exists()) mkdirs()
        }
    }

    private val recentLogcat: String
        get() = try {
            val process = Runtime.getRuntime().exec("logcat -d -t $LOG_CAT_COUNT --pid=${android.os.Process.myPid()}")
            process.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            "Failed to retrieve logcat: ${e.message}"
        }

    private val cleanupOldCrashFiles: () -> Unit = {
        crashFileDir.listFiles()?.let { files ->
            if (files.size > CRASH_FILE_HISTORY_COUNT) {
                files.sortByDescending { it.lastModified() }
                files.drop(CRASH_FILE_HISTORY_COUNT).forEach { it.delete() }
            }
        }
    }

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        try {
            runCatching {
                app.gamenative.wow.debug.DebugParts.session.error { "app crash: $throwable\nin thread ${thread.name}\n${android.util.Log.getStackTraceString(throwable)}" }
                app.gamenative.wow.debug.DebugTimeline.flushNow()
            }
            val showScreen = PluviaApp.isActivityInForeground && within(FILES_MS) { !crashedJustNow() } == true
            val saved = saveCrashToFile(thread, throwable)
            if (saved != null && showScreen) context.startActivity(CrashReportActivity.buildIntent(context, saved.first, saved.second))
        } catch (_: Throwable) {
            // Out of memory, for one. Android still has to hear about the crash itself.
        } finally {
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    internal fun crashedJustNow(now: Long = System.currentTimeMillis()) =
        crashFileDir.listFiles { file -> file.name.startsWith(CRASH_FILE) }.orEmpty().any { now - it.lastModified() in 0..SCREEN_EVERY_MS }

    /**
     * [work]'s result, or null when it fails or takes longer than [ms]. On a thread of its own, because storage and logcat can
     * stop answering and the crashed thread may hold a lock that [work] needs.
     */
    private fun <T> within(ms: Long, work: () -> T): T? = runCatching {
        val task = FutureTask(work)
        thread(isDaemon = true, name = "crash-report") { task.run() }
        task.get(ms, TimeUnit.MILLISECONDS)
    }.getOrNull()

    private fun header(stamp: String) = buildString {
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else Build.HARDWARE
        val pageSize = runCatching { Os.sysconf(OsConstants._SC_PAGESIZE) }.getOrDefault(0L)
        appendLine("Timestamp: $stamp")
        appendLine("App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine()
        appendLine("---------- Device Information ----------")
        appendLine("${Build.MANUFACTURER} - ${Build.BRAND} - ${Build.MODEL}")
        appendLine("Android Version: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Chip: $soc | ABI: ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()} | Page size: ${if (pageSize > 0) "${pageSize / 1024} KB" else "unknown"}")
    }

    /** Everything, without the player's names. Throws when it can't know them. */
    private fun fullReport(stamp: String, thread: Thread, throwable: Throwable, includeLogcat: Boolean): String {
        val stackTrace = StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }.toString()
        val raw = buildString {
            append(header(stamp))
            appendLine("Thread: ${thread.name}")
            appendLine()
            appendLine("---------- Cause ----------")
            appendLine("Exception: ${throwable.javaClass.name}")
            appendLine("Message: ${throwable.message}")
            appendLine()
            appendLine("---------- Stack Trace ----------")
            appendLine(stackTrace)
            if (includeLogcat) {
                appendLine()
                appendLine("---------- Logcat ----------")
                appendLine(recentLogcat)
            }
        }
        // The app can crash before it has read which game account was picked.
        if (GameAccounts.chosen == null) GameAccounts.load(context)
        val game = DebugReport.gameFolder(context)
        check(game == null || game.list() != null) { "The names are in the game's folder, which can't be read" }
        return Redactor.of(context, game, listOf(raw)).clean(raw)
    }

    /** Only what can't hold a name: no messages, thread name or logcat. */
    private fun plainReport(stamp: String, throwable: Throwable) = buildString {
        append(header(stamp))
        appendLine()
        appendLine("---------- Stack Trace, without messages and logcat ----------")
        generateSequence(throwable) { it.cause }.take(MAX_CAUSES).forEachIndexed { index, cause ->
            appendLine((if (index > 0) "Caused by: " else "") + cause.javaClass.name)
            cause.stackTrace.forEach { appendLine("\tat $it") }
        }
    }

    internal fun saveCrashToFile(thread: Thread, throwable: Throwable, includeLogcat: Boolean = true): Pair<File?, String>? {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val crashReport = within(CLEAN_MS) { fullReport(stamp, thread, throwable, includeLogcat) } ?: plainReport(stamp, throwable)
        return within(FILES_MS) {
            val outFile = File(crashFileDir, "$CRASH_FILE$stamp.txt")
            outFile.writeText(crashReport)
            runCatching { cleanupOldCrashFiles() }
            outFile to crashReport
        }
    }
}
