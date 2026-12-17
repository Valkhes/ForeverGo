package app.gamenative.wow.debug

import android.content.Context
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Always-on, strictly bounded flight recorder for Wine, DXVK, wrapper and GPU driver output.
 *
 * Keeps the first [HEAD_LINES] lines (driver/Vulkan/DXVK initialization) and a rolling ring buffer of the
 * last [TAIL_LINES] lines in RAM (~40 KB max), flushing only into a capped file (`wine_flight.log`, <= 64 KB)
 * with single-step rotation (`wine_flight.prev.log`) so relaunching the app after a crash never wipes the
 * previous session's evidence.
 */
object WineFlightRecorder {
    internal const val HEAD_LINES = 60
    internal const val GRAPHICS_INIT_LINES = 60
    internal const val TAIL_LINES = 300
    internal const val MAX_LINE_CHARS = 512
    internal const val MAX_FILE_BYTES = 64 * 1024
    internal const val MAX_DEBUG_LOG_BYTES = 2_000_000L
    private const val MAX_PENDING_LINES = 4_096

    private const val STARTUP_FLUSH_DELAY_MS = 5_000L
    private const val PERIODIC_FLUSH_MS = 30_000L
    private const val ERROR_FLUSH_DEBOUNCE_MS = 5_000L

    internal const val FILE_CURRENT = "wine_flight.log"
    internal const val FILE_PREVIOUS = "wine_flight.prev.log"
    internal const val DEBUG_CURRENT = "wine_debug.log"
    internal const val DEBUG_PREVIOUS = "wine_debug.log.1"

    private val HIGH_SIGNAL = Regex(
        """(?i)(?:\berr:|VK_ERROR_|device lost|gpu hang|kgsl|fatal error|assertion failed|segmentation fault|SIGSEGV|SIGABRT|SIGBUS|out of memory|failed to create)""",
    )
    private val GRAPHICS_INIT = Regex(
        """(?i)(?:^(?:info|warn|err):\s|DXVK|Vulkan|Turnip|Adreno|PowerVR|Mali|PanVK|Wrapper|Mesa|Freedreno)""",
    )

    private val scheduler = Executors.newSingleThreadScheduledExecutor {
        Thread(it, "wine-flight-recorder").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    private val lock = Any()
    private var buffer = RingBuffer(HEAD_LINES, GRAPHICS_INIT_LINES, TAIL_LINES, MAX_LINE_CHARS, MAX_FILE_BYTES)
    private var currentFile: File? = null
    private var debugWriter: BoundedFileWriter? = null
    private var active = false
    private var dirty = false
    private var lastFlushMs = 0L
    private var periodicTask: ScheduledFuture<*>? = null
    private var startupTask: ScheduledFuture<*>? = null

    fun dir(context: Context): File = File(context.getExternalFilesDir(null) ?: context.filesDir, "wine_logs")

    /** Starts a fresh launch capture, rotating the previous flight log to [FILE_PREVIOUS]. */
    fun start(context: Context, captureFullDebug: Boolean = false) {
        val logDir = dir(context)
        val flightFile = File(logDir, FILE_CURRENT)
        val prevFlight = File(logDir, FILE_PREVIOUS)
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        val oldDebugWriter: BoundedFileWriter?
        synchronized(lock) {
            cancelTimersLocked()
            oldDebugWriter = debugWriter
            debugWriter = null
            buffer = RingBuffer(HEAD_LINES, GRAPHICS_INIT_LINES, TAIL_LINES, MAX_LINE_CHARS, MAX_FILE_BYTES)
            buffer.add("--- launch started $stamp ---")
            currentFile = flightFile
            active = true
            dirty = true
            lastFlushMs = 0L
        }
        oldDebugWriter?.close()

        scheduler.execute {
            runCatching {
                logDir.mkdirs()
                rotateFile(flightFile, prevFlight)
                if (captureFullDebug) {
                    val writer = BoundedFileWriter(File(logDir, DEBUG_CURRENT), File(logDir, DEBUG_PREVIOUS), MAX_DEBUG_LOG_BYTES)
                    writer.rotateExisting()
                    synchronized(lock) { debugWriter = writer }
                }
            }
        }

        synchronized(lock) {
            startupTask = scheduler.schedule({ flushIfDirty() }, STARTUP_FLUSH_DELAY_MS, TimeUnit.MILLISECONDS)
            periodicTask = scheduler.scheduleWithFixedDelay(
                { flushIfDirty() },
                PERIODIC_FLUSH_MS,
                PERIODIC_FLUSH_MS,
                TimeUnit.MILLISECONDS,
            )
        }
    }

    /** Called from Wine's stdout/stderr reader thread for each line. Never performs blocking disk I/O inline. */
    fun observe(line: String) {
        val triggerFlush: Boolean
        val writer: BoundedFileWriter?
        synchronized(lock) {
            val headJustFilled = buffer.totalLines == HEAD_LINES - 1
            buffer.add(line)
            dirty = true
            writer = debugWriter
            val now = System.currentTimeMillis()
            triggerFlush = headJustFilled || (HIGH_SIGNAL.containsMatchIn(line) && now - lastFlushMs >= ERROR_FLUSH_DEBOUNCE_MS)
        }
        writer?.writeAsync(line)
        if (triggerFlush) scheduler.execute { flushIfDirty() }
    }

    /** Marks the end of the launch (idempotent). Exits call this on the main thread, so it doesn't wait for the disk: see [flushNow]. */
    fun finish(reason: String, exitStatus: Int? = null) {
        val statusPart = exitStatus?.let { " (status=$it)" }.orEmpty()
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        synchronized(lock) {
            if (!active) return
            active = false
            cancelTimersLocked()
            buffer.add("--- launch ended $stamp: $reason$statusPart ---")
            val file = currentFile
            val text = buffer.render()
            dirty = false
            val writer = debugWriter
            debugWriter = null
            scheduler.execute {
                writer?.close()
                file?.let { write(it, text) }
            }
        }
    }

    /** Best-effort synchronous flush for StallWatchdog and DebugReport export. */
    fun flushNow() {
        runCatching {
            scheduler.submit { flushIfDirty() }.get(1_500, TimeUnit.MILLISECONDS)
        }
    }

    private fun cancelTimersLocked() {
        startupTask?.cancel(false)
        startupTask = null
        periodicTask?.cancel(false)
        periodicTask = null
    }

    private fun flushIfDirty() {
        val file: File
        val text: String
        synchronized(lock) {
            if (!dirty) return
            file = currentFile ?: return
            text = buffer.render()
            dirty = false
            lastFlushMs = System.currentTimeMillis()
        }
        write(file, text)
    }

    private fun write(file: File, text: String) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) {
                file.writeText(text)
                tmp.delete()
            }
        }
    }

    private fun rotateFile(current: File, previous: File) {
        if (!current.isFile) return
        if (previous.exists()) previous.delete()
        current.renameTo(previous)
    }

    /**
     * Pure, unit-testable head + graphics-init + tail ring buffer. Keeps the first [headLimit] lines,
     * the first [graphicsLimit] graphics/DXVK/Vulkan init lines (so they survive hours of play even after
     * evshim/winemu startup noise fills [head]), plus the most recent [tailLimit] lines, strictly within [maxBytes].
     */
    internal class RingBuffer(
        private val headLimit: Int = HEAD_LINES,
        private val graphicsLimit: Int = GRAPHICS_INIT_LINES,
        private val tailLimit: Int = TAIL_LINES,
        private val maxLineChars: Int = MAX_LINE_CHARS,
        private val maxBytes: Int = MAX_FILE_BYTES,
    ) {
        private val head = ArrayList<String>(headLimit)
        private val graphicsInit = ArrayList<String>(graphicsLimit)
        private val tail = ArrayDeque<String>(tailLimit)
        var totalLines: Int = 0
            private set

        fun add(raw: String) {
            val line = if (raw.length > maxLineChars) raw.take(maxLineChars) + "…" else raw
            totalLines++
            if (head.size < headLimit) {
                head.add(line)
            } else {
                if (graphicsInit.size < graphicsLimit && GRAPHICS_INIT.containsMatchIn(line)) {
                    graphicsInit.add(line)
                }
                if (tail.size >= tailLimit) tail.removeFirst()
                tail.addLast(line)
            }
        }

        fun render(): String {
            val omitted = (totalLines - head.size - tail.size).coerceAtLeast(0)
            val sb = StringBuilder()
            head.forEach { sb.append(it).append('\n') }
            if (omitted > 0 && graphicsInit.isNotEmpty()) {
                sb.append("--- graphics/DXVK init ---\n")
                graphicsInit.forEach { sb.append(it).append('\n') }
            }
            if (omitted > 0) sb.append("[... ").append(omitted).append(" lines omitted ...]\n")
            tail.forEach { sb.append(it).append('\n') }
            val result = sb.toString()
            val bytes = result.toByteArray(Charsets.UTF_8)
            if (bytes.size <= maxBytes) return result
            // Keep both head context and the freshest tail within maxBytes.
            val marker = "\n[... truncated to fit ${maxBytes / 1024} KB ...]\n"
            val budget = (maxBytes - marker.length).coerceAtLeast(0)
            val headBudget = budget / 3
            val tailBudget = budget - headBudget
            val headCut = String(bytes, 0, headBudget, Charsets.UTF_8)
            val tailCut = String(bytes, bytes.size - tailBudget, tailBudget, Charsets.UTF_8)
            return headCut + marker + tailCut
        }
    }

    /**
     * Buffered, size-capped writer for full `wine_debug.log` when the user enables Debug logging.
     * Avoids reopening the file per line and rotates to `wine_debug.log.1` once [maxBytes] is reached.
     */
    internal class BoundedFileWriter(
        private val file: File,
        private val backup: File,
        private val maxBytes: Long = MAX_DEBUG_LOG_BYTES,
    ) {
        // Verbose output can come faster than the disk takes it: past the limit lines are left out, not kept in memory.
        private val writerExecutor = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue(MAX_PENDING_LINES), {
            Thread(it, "wine-debug-log").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
        }, ThreadPoolExecutor.DiscardPolicy())
        private var out: BufferedWriter? = null
        private var writtenBytes = 0L
        private var linesSinceFlush = 0
        @Volatile private var closed = false

        fun rotateExisting() {
            file.parentFile?.mkdirs()
            if (file.isFile) {
                if (backup.exists()) backup.delete()
                file.renameTo(backup)
            }
        }

        fun writeAsync(line: String) {
            if (closed) return
            runCatching {
                writerExecutor.execute {
                    runCatching {
                        val writer = out ?: run {
                            file.parentFile?.mkdirs()
                            writtenBytes = file.length()
                            BufferedWriter(FileWriter(file, true), 16 * 1024).also { out = it }
                        }
                        if (writtenBytes >= maxBytes) {
                            writer.flush()
                            writer.close()
                            out = null
                            if (backup.exists()) backup.delete()
                            file.renameTo(backup)
                            writtenBytes = 0L
                            out = BufferedWriter(FileWriter(file, false), 16 * 1024)
                        }
                        val current = out ?: return@runCatching
                        current.write(line)
                        current.newLine()
                        writtenBytes += line.length + 1
                        linesSinceFlush++
                        if (linesSinceFlush >= 32) {
                            current.flush()
                            linesSinceFlush = 0
                        }
                    }
                }
            }
        }

        fun close() {
            closed = true
            writerExecutor.shutdown()
            runCatching { if (!writerExecutor.awaitTermination(1_000, TimeUnit.MILLISECONDS)) writerExecutor.shutdownNow() }
            runCatching { out?.close() }
            out = null
        }
    }
}
