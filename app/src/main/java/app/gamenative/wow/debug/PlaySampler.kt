package app.gamenative.wow.debug

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import app.gamenative.wow.FrameGenReport
import com.winlator.xenvironment.ImageFs
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

/** While a game runs with Debug Log on: load, clocks, memory, heat and battery, and every process that comes and goes. */
internal object PlaySampler {
    private const val TICK_MS = 2_000L
    private const val SLOW_TICKS = 5
    private const val THREADS = 8
    private val hertz by lazy { Os.sysconf(OsConstants._SC_CLK_TCK).coerceAtLeast(1) }
    private val page by lazy { Os.sysconf(OsConstants._SC_PAGESIZE) }

    @Volatile private var run = 0

    fun start(context: Context) {
        if (!DebugTimeline.on) return
        val mine = ++run
        val app = context.applicationContext
        FrameLog.start()
        StorageLog.watchMounts(app)
        thread(isDaemon = true, name = "debug-sampler", priority = Thread.MIN_PRIORITY) {
            val sampler = Sampler(app)
            var tick = 0
            while (mine == run && DebugTimeline.on) {
                runCatching { sampler.sample(slow = tick++ % SLOW_TICKS == 0) }.onFailure { DebugParts.phone.warn { "sample failed: $it" } }
                FrameLog.report()
                FrameGenReport.collect()
                Thread.sleep(TICK_MS)
            }
        }
    }

    fun stop() {
        run++
        if (DebugTimeline.on) FrameGenReport.collect()
        FrameLog.stop()
        StorageLog.stopMounts()
    }

    /** One process of the app's user, from /proc. [cpu] is in clock ticks since it started, [faults] are pages read from storage. */
    internal data class Proc(val pid: Int, val parent: Int, val name: String, val command: String, val cpu: Long, val faults: Long, val rss: Long, val threads: Int)

    /** Pure. [stat] is /proc/pid/stat, whose name field can hold spaces and brackets. */
    internal fun proc(stat: String, command: String, page: Long): Proc? {
        val fields = stat.substringAfterLast(") ", "").split(' ')
        if (fields.size < 22) return null
        val name = stat.substringAfter('(').substringBeforeLast(')')
        return Proc(
            pid = stat.substringBefore(' ').toIntOrNull() ?: return null, parent = fields[1].toInt(), name = name, command = command,
            cpu = fields[11].toLong() + fields[12].toLong(), faults = fields[9].toLong(), rss = fields[21].toLong() * page, threads = fields[17].toInt(),
        )
    }

    private class Sampler(private val context: Context) {
        private var procs = emptyMap<Int, Proc>()
        private var threads = emptyMap<Int, Long>()
        private var at = 0L
        private var threadsAt = 0L
        private var caches = -1L
        private val power = context.getSystemService(PowerManager::class.java)
        private val battery = context.getSystemService(BatteryManager::class.java)

        fun sample(slow: Boolean) {
            val now = SystemClock.elapsedRealtime()
            val next = read()
            changes(next)
            if (at > 0) DebugParts.phone.log { load(next, now - at) }
            procs = next
            at = now
            if (!slow) return

            DebugParts.phone.log { state() }
            next.values.maxByOrNull { it.cpu.takeIf { _ -> it.pid != Process.myPid() } ?: -1 }?.let { game -> threads(game, now) }
            shaderCaches()
        }

        private fun read(): Map<Int, Proc> = File("/proc").list().orEmpty().mapNotNull { it.toIntOrNull() }.mapNotNull { pid ->
            runCatching {
                if (Os.stat("/proc/$pid").st_uid != Process.myUid()) return@mapNotNull null
                val known = procs[pid]?.command
                val command = known?.takeIf { it.isNotEmpty() } ?: SignalLog.command(File("/proc/$pid"))
                proc(File("/proc/$pid/stat").readText(), command, page)
            }.getOrNull()
        }.associateBy { it.pid }

        private fun changes(next: Map<Int, Proc>) {
            (next.keys - procs.keys).forEach { pid -> next.getValue(pid).run { DebugParts.process.log { "started: $pid ($name) by $parent [$command]" } } }
            (procs.keys - next.keys).forEach { pid -> procs.getValue(pid).run { DebugParts.process.log { "gone: $pid ($name) after ${cpu * 1000 / hertz} ms of CPU" } } }
        }

        private fun load(next: Map<Int, Proc>, ms: Long): String {
            fun percent(ticks: Long) = ticks * 1000 * 100 / hertz / ms.coerceAtLeast(1)
            val busy = next.values.mapNotNull { p -> procs[p.pid]?.let { p to percent(p.cpu - it.cpu) } }.filter { it.second > 0 }.sortedByDescending { it.second }
            val faults = next.values.sumOf { p -> procs[p.pid]?.let { p.faults - it.faults } ?: 0 }
            val text = busy.take(4).joinToString { (p, load) -> "${p.name} $load%" }
            return "cpu ${busy.sumOf { it.second }}% of one core ($text), clocks ${clocks()}, gpu ${gpu()}, pages from storage $faults"
        }

        private fun clocks() = File("/sys/devices/system/cpu/cpufreq").listFiles { f -> f.name.startsWith("policy") }.orEmpty().sortedBy { it.name.drop(6).toIntOrNull() }
            .joinToString("/") { read(File(it, "scaling_cur_freq"))?.toLongOrNull()?.div(1000)?.toString() ?: "?" }

        /** Adreno and Mali name these differently, and many phones hide both from apps. */
        private fun gpu(): String {
            val busy = read(File("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")) ?: read(File("/sys/kernel/gpu/gpu_busy"))
            val clock = read(File("/sys/class/kgsl/kgsl-3d0/gpuclk"))?.toLongOrNull()?.div(1_000_000) ?: read(File("/sys/kernel/gpu/gpu_clock"))?.toLongOrNull()
            return if (busy == null && clock == null) "hidden by Android" else "${busy ?: "?"} ${clock ?: "?"} MHz"
        }

        private fun state(): String {
            val info = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val heat = status?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.div(10f)
            val charging = (status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            // Android answers NaN when asked more often than every 10 s.
            val headroom = if (Build.VERSION.SDK_INT >= 30) power.getThermalHeadroom(10) else Float.NaN
            val memory = procs.values.sortedByDescending { it.rss }.take(4).joinToString { "${it.name} ${it.rss / 1048576} MB" }
            val swap = procs.keys.sumOf { pid -> runCatching { File("/proc/$pid/status").readLines().firstOrNull { it.startsWith("VmSwap") }?.filter(Char::isDigit)?.toLong() }.getOrNull() ?: 0 } / 1024
            return "memory ${info.availMem / 1048576} MB available${if (info.lowMemory) " (LOW)" else ""}, limit ${info.threshold / 1048576} MB; ours $memory, swapped out $swap MB, app heap ${Debug.getNativeHeapAllocatedSize() / 1048576} MB; " +
                "thermal ${SessionTelemetry.thermalName(power.currentThermalStatus)} headroom %.2f; ".format(Locale.US, headroom) +
                "battery ${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}% $heat C ${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)} (current, phone's own unit)${if (charging) " charging" else ""}"
        }

        /** The busiest threads of the busiest process, with the core each one last ran on. */
        private fun threads(game: Proc, now: Long) {
            val before = threads
            val after = HashMap<Int, Long>()
            val rows = File("/proc/${game.pid}/task").list().orEmpty().mapNotNull { tid ->
                val stat = read(File("/proc/${game.pid}/task/$tid/stat")) ?: return@mapNotNull null
                val fields = stat.substringAfterLast(") ").split(' ')
                val ticks = fields[11].toLong() + fields[12].toLong()
                after[tid.toInt()] = ticks
                Triple(stat.substringAfter('(').substringBeforeLast(')'), ticks - (before[tid.toInt()] ?: return@mapNotNull null), fields[36])
            }
            threads = after
            val ms = (now - threadsAt).coerceAtLeast(1)
            threadsAt = now
            val top = rows.filter { it.second > 0 }.sortedByDescending { it.second }.take(THREADS)
            if (top.isNotEmpty()) DebugParts.phone.log { "threads of ${game.name} (${after.size}): " + top.joinToString { (name, ticks, core) -> "$name ${ticks * 1000 * 100 / hertz / ms}% on core $core" } }
        }

        /** New pipelines end up in these files, so growth while playing is compiling, the usual reason for a first-time stutter. */
        private fun shaderCaches() {
            val dir = File(ImageFs.find(context).rootDir, ImageFs.CACHE_PATH)
            val size = dir.walkTopDown().maxDepth(4).filter { it.isFile }.sumOf { it.length() }
            if (caches >= 0 && size != caches) DebugParts.graphics.log { "shader caches ${if (size > caches) "grew" else "shrank"} by ${(size - caches) / 1024} KB to ${size / 1024} KB" }
            caches = size
        }

        private fun read(file: File) = runCatching { file.readText().trim().takeIf { it.isNotEmpty() } }.getOrNull()
    }
}
