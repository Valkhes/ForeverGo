package app.gamenative.wow.debug

import android.content.Context
import android.os.Process
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Android's own log of everything running as this app, followed while Debug Log is on: the renderer, the GPU driver, the linker,
 * Wine's processes and, after a native crash, its backtrace. An app may read its own lines without a permission.
 */
internal object LogcatCapture {
    private val LINE = Regex("""^\s*(\d{9,}\.\d{3})\s+(\d+)\s+(\d+)\s+([VDIWEF])\s+(.*)$""")
    private val BUFFERS = arrayOf("-b", "main,system,crash", "-v", "epoch")
    private const val RETRY_MS = 5_000L

    @Volatile private var process: java.lang.Process? = null
    @Volatile private var run = 0

    fun start(context: Context) {
        val mine = ++run
        val since = System.currentTimeMillis()
        val last = DebugSessions.list(DebugSessions.root(context)).firstOrNull { it.dir != DebugTimeline.session }
        thread(isDaemon = true, name = "debug-logcat", priority = Thread.MIN_PRIORITY) {
            last?.let { runCatching { finishLast(it, until = since) } }
            var from = since
            while (mine == run) {
                runCatching { follow(from) { mine == run } }
                // Android ends the reader when its buffer is cleared or logd restarts.
                from = System.currentTimeMillis()
                if (mine == run) Thread.sleep(RETRY_MS)
            }
        }
    }

    fun stop() {
        run++
        process?.destroy()
        process = null
    }

    private fun follow(from: Long, active: () -> Boolean) {
        val reader = open("-T", epoch(from)).also { process = it }
        reader.inputStream.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (!active()) break
                val (wall, text) = parse(line) ?: continue
                val now = DebugTime.now()
                DebugTimeline.logcat(text, DebugTime(wall - now.wall + now.boot, wall))
            }
        }
        reader.destroy()
    }

    /** What Android wrote about [last] after its process was gone: a crash's backtrace mostly comes too late for the app itself. */
    private fun finishLast(last: DebugSession, until: Long) {
        val seen = SessionFiles.read(last.dir, DebugStream.LOGCAT).lastOrNull()?.time?.wall ?: last.started.wall
        val clean = Redactor(emptyList())
        val files = SessionFiles(last.dir)
        var before = ""
        open("-d", "-T", epoch(seen + 1)).inputStream.bufferedReader().useLines { lines ->
            for (line in lines) {
                val (wall, text) = parse(line) ?: continue
                if (wall >= until) break
                if (text == before) continue
                before = text
                files.add(DebugStream.LOGCAT, DebugLine.of(last.at(wall), "logcat", DebugLevel.INFO, clean.clean(text)))
            }
        }
        files.close()
    }

    private fun open(vararg args: String) = ProcessBuilder(listOf("logcat", *BUFFERS, *args)).redirectErrorStream(true).start()

    private fun epoch(ms: Long) = String.format(Locale.US, "%d.%03d", ms / 1000, ms % 1000)

    /** Wall time and the rest, or null for anything else, and for the app's own Timber lines, which the timeline already has. */
    internal fun parse(line: String, myPid: Int = Process.myPid()): Pair<Long, String>? {
        val (time, pid, tid, level, text) = LINE.matchEntire(line)?.destructured ?: return null
        // Timber logs without a tag in a release build.
        if (pid.toInt() == myPid && text.trimStart().startsWith(":")) return null
        return time.replace(".", "").toLong() to "$pid $tid $level $text"
    }
}
