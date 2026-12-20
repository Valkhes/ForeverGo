package app.gamenative.wow.debug

import android.os.SystemClock
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * A part of ForeverGo that logs to the timeline while Debug Log is on: its name in every line, the lowest [level] it writes and
 * how many lines a second it may write. What is over the limit is counted, and the count is written. See docs/debug-logging.md.
 */
class DebugPart(val name: String, @Volatile var level: DebugLevel = DebugLevel.INFO, private val linesPerSecond: Int = 60) {
    private var second = 0L
    private var lines = 0
    private val dropped = AtomicLong()

    /** The text is only built while Debug Log is on. Never put typed text, chat, or a name in it. */
    inline fun log(level: DebugLevel = DebugLevel.INFO, text: () -> String) {
        if (DebugTimeline.on && level >= this.level) DebugTimeline.write(this, level, text())
    }

    inline fun warn(text: () -> String) = log(DebugLevel.WARN, text)

    inline fun error(text: () -> String) = log(DebugLevel.ERROR, text)

    /** For Java, where the caller checks [DebugTimeline.on] first. */
    fun line(text: String) = log { text }

    @Synchronized
    internal fun admits(now: Long): Boolean {
        val current = now / 1000
        if (current != second) {
            second = current
            lines = 0
        }
        if (lines >= linesPerSecond) {
            dropped.incrementAndGet()
            return false
        }
        lines++
        return true
    }

    internal fun drop() = dropped.incrementAndGet()

    internal fun takeDropped() = dropped.getAndSet(0)
}

enum class DebugLevel { DEBUG, INFO, WARN, ERROR }

/** The parts there are. A new engine or screen adds its own here, or keeps one beside its code. */
object DebugParts {
    @JvmField val session = DebugPart("session")
    @JvmField val app = DebugPart("app", DebugLevel.DEBUG, linesPerSecond = 200)
    @JvmField val phone = DebugPart("phone")
    @JvmField val storage = DebugPart("storage")
    @JvmField val frames = DebugPart("frames")
    @JvmField val graphics = DebugPart("graphics")
    @JvmField val framegen = DebugPart("framegen")
    @JvmField val process = DebugPart("process")
    @JvmField val game = DebugPart("game")
    @JvmField val input = DebugPart("input", linesPerSecond = 120)
    @JvmField val addon = DebugPart("addon", DebugLevel.DEBUG, linesPerSecond = 400)
    @JvmField val mark = DebugPart("mark")
}

/** One moment on both clocks: [boot] never jumps and orders the lines, [wall] is what a person and logcat read. */
internal data class DebugTime(val boot: Long, val wall: Long) {
    companion object {
        fun now() = DebugTime(SystemClock.elapsedRealtime(), System.currentTimeMillis())
    }
}

/** The files of a session. Logcat and Wine are kept apart because they could push out everything else. */
internal enum class DebugStream(val file: String) { TIMELINE("timeline.log"), LOGCAT("logcat.log"), WINE("wine.log") }

/**
 * The one log of everything while Debug Log is on. Lines go through a bounded queue to one background thread, which cleans and
 * writes them within [FLUSH_MS], so a crash or a kill loses a quarter of a second, and syncs every [SYNC_MS] for an empty battery.
 */
object DebugTimeline {
    private const val QUEUE = 8_192
    private const val FLUSH_MS = 250L
    private const val SYNC_MS = 5_000L
    private const val MAX_LINE = 4_000
    private const val WINE_LINES_PER_S = 300
    private const val LOGCAT_LINES_PER_S = 300

    /** The one check every caller makes first. */
    @Volatile @JvmField var on = false

    private val logcat = DebugPart("logcat", DebugLevel.DEBUG, LOGCAT_LINES_PER_S)
    private val wine = DebugPart("wine", DebugLevel.DEBUG, WINE_LINES_PER_S)

    @Volatile private var run: Run? = null

    internal val session: File? get() = run?.files?.dir

    @PublishedApi
    internal fun write(part: DebugPart, level: DebugLevel, text: String) = write(DebugStream.TIMELINE, part, level, text, DebugTime.now())

    internal fun wine(line: String) = write(DebugStream.WINE, wine, DebugLevel.INFO, line, DebugTime.now())

    internal fun logcat(line: String, time: DebugTime) = write(DebugStream.LOGCAT, logcat, DebugLevel.INFO, line, time)

    /** A line with a time of its own: the addon's, which says when it happened in the game, not when the app read it. */
    internal fun write(stream: DebugStream, part: DebugPart, level: DebugLevel, text: String, time: DebugTime) {
        val run = run ?: return
        // Before the limit: one fault can print the same line for every frame and would use it up.
        val before = run.repeats[stream.ordinal]
        if (before?.text == text && before.part === part) {
            before.count.incrementAndGet()
            return
        }
        // An error is never the line the limit leaves out.
        if (level < DebugLevel.ERROR && !part.admits(SystemClock.elapsedRealtime())) return
        run.repeats[stream.ordinal] = Repeat(part, text)
        before?.told()?.let { run.queue.offer(Entry(stream, part, text = it, time = DebugTime.now())) }
        if (!run.queue.offer(Entry(stream, part, level, text.take(MAX_LINE), time))) part.drop()
    }

    /** [clean] takes personal data out of every line before it's written. */
    @Synchronized
    internal fun start(dir: File, clean: () -> (String) -> String) {
        stop()
        run = Run(SessionFiles(dir), clean).also { it.start() }
        on = true
    }

    @Synchronized
    internal fun stop() {
        on = false
        run?.end()
        run = null
    }

    /** Waits until everything written so far is on disk. For a crash handler and the report. */
    fun flushNow(waitMs: Long = 1_500) {
        val done = CountDownLatch(1)
        if (run?.queue?.offer(Entry(flushed = done)) == true) done.await(waitMs, TimeUnit.MILLISECONDS)
    }

    private class Entry(
        val stream: DebugStream = DebugStream.TIMELINE,
        val part: DebugPart? = null,
        val level: DebugLevel = DebugLevel.INFO,
        val text: String = "",
        val time: DebugTime = DebugTime(0, 0),
        val flushed: CountDownLatch? = null,
        val last: Boolean = false,
    )

    private class Repeat(val part: DebugPart, val text: String) {
        val count = AtomicInteger()

        fun told() = count.getAndSet(0).takeIf { it > 0 }?.let { if (it == 1) text else "the same line $it more times" }
    }

    private class Run(val files: SessionFiles, private val cleaner: () -> (String) -> String) {
        val queue = ArrayBlockingQueue<Entry>(QUEUE)

        /** The line written last to each stream. Two threads at once may miscount a repeat, which is cheaper than a lock. */
        val repeats = arrayOfNulls<Repeat>(DebugStream.entries.size)

        fun start() = thread(isDaemon = true, name = "debug-timeline", priority = Thread.MIN_PRIORITY) {
            val clean = runCatching(cleaner).getOrDefault { it }
            val batch = ArrayList<Entry>()
            val parts = LinkedHashSet<DebugPart>()
            var synced = SystemClock.elapsedRealtime()
            var open = true
            while (open) {
                queue.poll(1, TimeUnit.SECONDS)?.let { batch += it }
                if (batch.isEmpty()) continue
                // Let lines gather, so a burst is one write. An error or a waiting reader doesn't wait.
                if (batch[0].flushed == null && batch[0].level < DebugLevel.ERROR) Thread.sleep(FLUSH_MS)
                queue.drainTo(batch)
                for (entry in batch) {
                    entry.part?.let { part ->
                        parts += part
                        files.add(entry.stream, DebugLine.of(entry.time, part.name, entry.level, clean(entry.text)))
                    }
                    if (entry.last) open = false
                }
                val now = SystemClock.elapsedRealtime()
                val sync = !open || now - synced > SYNC_MS || batch.any { it.level == DebugLevel.ERROR || it.flushed != null }
                if (sync) {
                    synced = now
                    for (part in parts) {
                        val dropped = part.takeDropped()
                        if (dropped > 0) files.add(DebugStream.TIMELINE, DebugLine.of(DebugTime.now(), part.name, DebugLevel.WARN, "$dropped lines left out: too many at once"))
                    }
                    for (stream in DebugStream.entries) repeats[stream.ordinal]?.let { same ->
                        same.told()?.let { files.add(stream, DebugLine.of(DebugTime.now(), same.part.name, DebugLevel.INFO, it)) }
                    }
                }
                runCatching { files.flush(sync) }
                batch.forEach { it.flushed?.countDown() }
                batch.clear()
            }
            files.close()
        }

        fun end() {
            if (!queue.offer(Entry(last = true))) queue.run { clear(); offer(Entry(last = true)) }
        }
    }
}

/** A line on disk: `<boot ms> <wall ms> <part> <level> <text>`. Further lines of one text start with a tab. */
internal data class DebugLine(val time: DebugTime, val part: String, val level: Char, val text: String) {
    companion object {
        fun of(time: DebugTime, part: String, level: DebugLevel, text: String) =
            "${time.boot} ${time.wall} $part ${level.name[0]} ${text.trimEnd().replace("\r", "").replace("\n", "\n\t")}\n"

        fun parse(line: String): DebugLine? {
            val fields = line.split(' ', limit = 5)
            if (fields.size < 5 || fields[3].length != 1) return null
            val boot = fields[0].toLongOrNull() ?: return null
            val wall = fields[1].toLongOrNull() ?: return null
            return DebugLine(DebugTime(boot, wall), fields[2], fields[3][0], fields[4])
        }

        /** Reads a file's text, where a line cut off by a kill or by the size limit doesn't cost its neighbours. */
        fun parseAll(text: String): List<DebugLine> {
            val out = ArrayList<DebugLine>()
            for (line in text.lineSequence()) {
                if (line.startsWith("\t")) out.removeLastOrNull()?.let { out += it.copy(text = it.text + "\n" + line) } else parse(line)?.let(out::add)
            }
            return out
        }
    }
}

/**
 * A session's log files, each in at most three pieces of [pieceBytes]: the first, which holds the start of the game and is never
 * given up, the one before the current, and the current.
 */
internal class SessionFiles(val dir: File, private val pieceBytes: Long = 2_000_000) {
    private class Open(val file: File, val out: FileOutputStream, var bytes: Long) {
        val pending = StringBuilder()
    }

    private val open = HashMap<DebugStream, Open>()

    fun add(stream: DebugStream, line: String) {
        val current = open[stream]
        if (current != null && current.bytes + current.pending.length > pieceBytes) rotate(stream, current)
        runCatching { open.getOrPut(stream) { openFile(File(dir, stream.file)) }.pending.append(line) }
    }

    private fun openFile(file: File): Open {
        dir.mkdirs()
        return Open(file, FileOutputStream(file, true), file.length())
    }

    private fun rotate(stream: DebugStream, current: Open) {
        write(current)
        current.out.close()
        open.remove(stream)
        val first = piece(dir, stream, FIRST)
        current.file.renameTo(if (first.exists()) piece(dir, stream, PREVIOUS) else first)
    }

    private fun write(file: Open) {
        if (file.pending.isEmpty()) return
        val bytes = file.pending.toString().toByteArray()
        file.pending.setLength(0)
        file.out.write(bytes)
        file.bytes += bytes.size
    }

    fun flush(sync: Boolean) = open.values.forEach {
        write(it)
        if (sync) it.out.fd.sync()
    }

    fun close() {
        runCatching { flush(true) }
        open.values.forEach { runCatching { it.out.close() } }
        open.clear()
    }

    companion object {
        private const val FIRST = "first"
        private const val PREVIOUS = "previous"

        private fun piece(dir: File, stream: DebugStream, name: String) = File(dir, stream.file.replace(".log", ".$name.log"))

        /** Every line of a stream that is still there, in the order written. */
        fun read(dir: File, stream: DebugStream): List<DebugLine> =
            listOf(piece(dir, stream, FIRST), piece(dir, stream, PREVIOUS), File(dir, stream.file))
                .filter { it.isFile }.flatMap { runCatching { DebugLine.parseAll(it.readText()) }.getOrDefault(emptyList()) }
    }
}
