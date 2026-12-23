package app.gamenative.wow.debug

import android.content.Context
import com.winlator.core.FileUtils
import java.io.File
import kotlin.concurrent.thread

/**
 * Automatic housekeeping for ForeverGo's diagnostic files so storage stays tightly bounded over time.
 * Runs asynchronously once per app startup on a low-priority daemon thread (zero startup or gameplay impact).
 */
internal object DebugStorageCleanup {
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    internal const val MAX_STALL_FILES = 5
    internal const val STALL_MAX_AGE_MS = 7L * DAY_MS
    internal const val REPORT_ZIP_MAX_AGE_MS = 1L * DAY_MS
    internal const val INACTIVE_DEBUG_LOG_MAX_AGE_MS = 7L * DAY_MS

    fun runAsync(context: Context) {
        val app = context.applicationContext
        thread(isDaemon = true, name = "debug-cleanup", priority = Thread.MIN_PRIORITY) {
            runCatching {
                val external = app.getExternalFilesDir(null) ?: app.filesDir
                cleanup(
                    reportCacheDir = File(app.cacheDir, "debug_report"),
                    crashLogsDir = File(external, "crash_logs"),
                    wineLogsDir = File(external, "wine_logs"),
                    debugDir = DebugLog.dir(app),
                    debugLoggingEnabled = DebugLog.isEnabled(app),
                    nowMs = System.currentTimeMillis(),
                    sessionsDir = DebugSessions.root(app),
                )
            }
        }
    }

    /** Pure, unit-testable cleanup routine. */
    internal fun cleanup(
        reportCacheDir: File,
        crashLogsDir: File,
        wineLogsDir: File,
        debugDir: File,
        debugLoggingEnabled: Boolean,
        nowMs: Long,
        sessionsDir: File? = null,
    ) {
        // 1. Expire old exported report zips from cacheDir (> 24 h).
        if (reportCacheDir.isDirectory) {
            reportCacheDir.listFiles().orEmpty().forEach { f ->
                if (f.isFile && nowMs - f.lastModified() > REPORT_ZIP_MAX_AGE_MS) f.delete()
            }
        }

        // 2. Keep at most MAX_STALL_FILES recent stall dumps, and drop any older than 7 days.
        if (crashLogsDir.isDirectory) {
            val stalls = crashLogsDir.listFiles { f -> f.isFile && f.name.startsWith("stall_") }.orEmpty()
                .sortedByDescending { it.lastModified() }
            stalls.forEachIndexed { index, file ->
                if (index >= MAX_STALL_FILES || nowMs - file.lastModified() > STALL_MAX_AGE_MS) {
                    file.delete()
                }
            }
        }

        // 3. Remove leftover temporary files from atomic flushes.
        listOf(wineLogsDir, debugDir).filter { it.isDirectory }.forEach { dir ->
            dir.listFiles { f -> f.isFile && f.name.endsWith(".tmp") }.orEmpty().forEach { f ->
                if (nowMs - f.lastModified() > 60_000L) f.delete()
            }
        }

        // 4. When verbose Debug logging is off, expire old multi-MB wine_debug.log* and app.log* after 7 days.
        // Always-on flight recorder (<= 128 KB) and telemetry (<= 32 KB) stay intact for crash reports.
        if (!debugLoggingEnabled) {
            expireMatching(wineLogsDir, nowMs, INACTIVE_DEBUG_LOG_MAX_AGE_MS) { it.startsWith("wine_debug.log") }
            expireMatching(debugDir, nowMs, INACTIVE_DEBUG_LOG_MAX_AGE_MS) { it.startsWith("app.log") }
            sessionsDir?.listFiles().orEmpty().forEach { if (nowMs - it.lastModified() > INACTIVE_DEBUG_LOG_MAX_AGE_MS) FileUtils.delete(it) }
        }
    }

    private fun expireMatching(dir: File, nowMs: Long, maxAgeMs: Long, predicate: (String) -> Boolean) {
        if (!dir.isDirectory) return
        dir.listFiles { f -> f.isFile && predicate(f.name) }.orEmpty().forEach { f ->
            if (nowMs - f.lastModified() > maxAgeMs) f.delete()
        }
    }
}
