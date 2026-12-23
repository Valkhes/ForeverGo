package app.gamenative.wow.debug

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Lightweight rolling session telemetry while a game is running (1 sample every 30 s, max 120 samples = 1 h).
 *
 * Records thermal status, battery temperature/level, system RAM, app PSS, foreground state and live FPS into
 * a bounded file (`debug/telemetry.log`, <= 16 KB, rotated to `telemetry.prev.log` on the next launch).
 * Negligible CPU/RAM cost and zero unbounded storage growth.
 */
object SessionTelemetry {
    internal const val SAMPLE_INTERVAL_MS = 30_000L
    internal const val MAX_SAMPLES = 120
    internal const val MAX_FILE_BYTES = 16 * 1024
    internal const val FILE_CURRENT = "telemetry.log"
    internal const val FILE_PREVIOUS = "telemetry.prev.log"

    private val scheduler = Executors.newSingleThreadScheduledExecutor {
        Thread(it, "session-telemetry").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    private val lock = Any()
    private val samples = ArrayDeque<String>(MAX_SAMPLES)
    private var appContext: Context? = null
    private var fpsProvider: (() -> Float)? = null
    private var startedUptimeMs = 0L
    private var currentFile: File? = null
    private var task: ScheduledFuture<*>? = null
    private var active = false

    fun file(context: Context): File = File(DebugLog.dir(context), FILE_CURRENT)
    fun previousFile(context: Context): File = File(DebugLog.dir(context), FILE_PREVIOUS)

    /** Starts periodic telemetry sampling for the active game session. */
    fun start(context: Context, fps: () -> Float) {
        val app = context.applicationContext
        val outFile = file(app)
        val prevFile = previousFile(app)
        synchronized(lock) {
            task?.cancel(false)
            task = null
            samples.clear()
            appContext = app
            fpsProvider = fps
            startedUptimeMs = SystemClock.uptimeMillis()
            currentFile = outFile
            active = true
        }
        scheduler.execute {
            runCatching {
                outFile.parentFile?.mkdirs()
                if (outFile.isFile) {
                    if (prevFile.exists()) prevFile.delete()
                    outFile.renameTo(prevFile)
                }
                captureAndFlush("start")
            }
        }
        synchronized(lock) {
            task = scheduler.scheduleWithFixedDelay(
                { runCatching { captureAndFlush(null) } },
                SAMPLE_INTERVAL_MS,
                SAMPLE_INTERVAL_MS,
                TimeUnit.MILLISECONDS,
            )
        }
    }

    /** The game's frame rate now; null when no game runs. Called outside the lock: the provider is the game screen's code. */
    fun fps(): Float? = synchronized(lock) { fpsProvider }?.invoke()

    /** Captures an immediate point-in-time sample (e.g. when StallWatchdog fires or a report is built). */
    fun sampleNow(tag: String) {
        val isActive = synchronized(lock) { active }
        if (!isActive) return
        runCatching {
            scheduler.submit { runCatching { captureAndFlush(tag) } }.get(1_500, TimeUnit.MILLISECONDS)
        }
    }

    /** Records a final sample and stops the periodic sampler. Exits call this on the main thread, so it doesn't wait: see [flushNow]. */
    fun stop(reason: String) {
        val wasActive: Boolean
        synchronized(lock) {
            wasActive = active
            active = false
            task?.cancel(false)
            task = null
        }
        if (!wasActive) return
        scheduler.execute {
            runCatching { captureAndFlush("stop:$reason") }
            synchronized(lock) { if (!active) fpsProvider = null }
        }
    }

    /** Waits for the samples taken so far to be on disk. */
    fun flushNow() {
        runCatching { scheduler.submit {}.get(1_500, TimeUnit.MILLISECONDS) }
    }

    private fun captureAndFlush(tag: String?) {
        val ctx: Context
        val fpsFn: (() -> Float)?
        val elapsedSec: Long
        val outFile: File
        synchronized(lock) {
            ctx = appContext ?: return
            fpsFn = fpsProvider
            elapsedSec = ((SystemClock.uptimeMillis() - startedUptimeMs).coerceAtLeast(0L)) / 1000L
            outFile = currentFile ?: return
        }

        val fps = runCatching { fpsFn?.invoke() }.getOrNull()?.takeIf { it.isFinite() && it >= 0f }
        val thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { ctx.getSystemService(PowerManager::class.java)?.currentThermalStatus }.getOrNull()
        } else null
        val battery = runCatching { ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        val battTempC = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it > 0 }?.let { it / 10f }
        val battPct = battery?.let {
            val level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) (level * 100) / scale else null
        }
        val memInfo = ActivityManager.MemoryInfo()
        val hasMem = runCatching {
            ctx.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memInfo)
            memInfo.totalMem > 0L
        }.getOrDefault(false)
        val availMb = if (hasMem) memInfo.availMem / (1024L * 1024L) else null
        val totalMb = if (hasMem) memInfo.totalMem / (1024L * 1024L) else null
        val lowMem = hasMem && memInfo.lowMemory
        val pssMb = runCatching { Debug.getPss() / 1024L }.getOrNull()?.takeIf { it > 0L }
        val foreground = runCatching {
            val proc = ActivityManager.RunningAppProcessInfo()
            ActivityManager.getMyMemoryState(proc)
            proc.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        }.getOrNull()

        val line = formatSample(
            clock = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()),
            elapsedSec = elapsedSec,
            foreground = foreground,
            fps = fps,
            thermalStatus = thermalStatus,
            battTempC = battTempC,
            battPct = battPct,
            availMb = availMb,
            totalMb = totalMb,
            lowMemory = lowMem,
            pssMb = pssMb,
            tag = tag,
        )

        val content: String
        synchronized(lock) {
            if (samples.size >= MAX_SAMPLES) samples.removeFirst()
            samples.addLast(line)
            content = renderBounded(samples, MAX_FILE_BYTES)
        }
        runCatching {
            outFile.parentFile?.mkdirs()
            val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
            tmp.writeText(content)
            if (!tmp.renameTo(outFile)) {
                outFile.writeText(content)
                tmp.delete()
            }
        }
    }

    internal fun thermalName(status: Int): String = when (status) {
        0 -> "NONE"
        1 -> "LIGHT"
        2 -> "MODERATE"
        3 -> "SEVERE"
        4 -> "CRITICAL"
        5 -> "EMERGENCY"
        6 -> "SHUTDOWN"
        else -> "UNKNOWN"
    }

    /** Pure, unit-testable formatter for a single telemetry sample line. */
    internal fun formatSample(
        clock: String,
        elapsedSec: Long,
        foreground: Boolean?,
        fps: Float?,
        thermalStatus: Int?,
        battTempC: Float?,
        battPct: Int?,
        availMb: Long?,
        totalMb: Long?,
        lowMemory: Boolean,
        pssMb: Long?,
        tag: String? = null,
    ): String = buildList {
        add(clock)
        add("+${elapsedSec}s")
        foreground?.let { add(if (it) "fg" else "bg") }
        fps?.let { add("fps=%.1f".format(Locale.US, it)) }
        thermalStatus?.let { add("thermal=${thermalName(it)}($it)") }
        if (battTempC != null || battPct != null) {
            val parts = listOfNotNull(
                battTempC?.let { "%.1fC".format(Locale.US, it) },
                battPct?.let { "$it%" },
            )
            add("batt=${parts.joinToString("/")}")
        }
        if (availMb != null && totalMb != null) {
            add("ram=$availMb/${totalMb}MB" + if (lowMemory) "(LOW)" else "")
        }
        pssMb?.let { add("pss=${it}MB") }
        tag?.let { add("[$it]") }
    }.joinToString(" ")

    /** Keeps the newest lines fitting inside [maxBytes]. */
    internal fun renderBounded(lines: Iterable<String>, maxBytes: Int = MAX_FILE_BYTES): String {
        val list = lines.toList()
        val kept = ArrayDeque<String>()
        var bytes = 0
        for (i in list.indices.reversed()) {
            val line = list[i]
            val cost = line.toByteArray(Charsets.UTF_8).size + 1
            if (bytes + cost > maxBytes) break
            kept.addFirst(line)
            bytes += cost
        }
        return kept.joinToString("\n", postfix = if (kept.isEmpty()) "" else "\n")
    }
}
