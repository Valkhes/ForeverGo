package app.gamenative.wow.debug

import android.os.Debug
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/** The game's frames as they reach the app: rate, percentiles, every long one, and a picture that went black or stopped moving. */
internal object FrameLog {
    private const val REPORT_FRAMES = 4_096
    private const val LONG_MS = 60
    private const val LONG_TIMES = 3
    private const val SILENT_MS = 2_000L
    private const val LOOK_MS = 1_000L
    private const val GRID = 8
    private const val FROZEN_LOOKS = 10
    private const val BLACK_SUM = 24

    @Volatile var last = 0L
        private set

    private val times = IntArray(REPORT_FRAMES)
    private var count = 0
    private var since = 0L
    private var usual = 0
    private var lookedAt = 0L
    internal var picture = Picture.UNKNOWN
        private set
    private var hash = 0
    private var same = 0
    private var silent = false
    private var gc = 0L

    /** How many frames reached the screen so far, generated ones included, or null when the renderer can't tell. */
    @Volatile var presented: (() -> Long?)? = null
    private var presentedAt = 0L to 0L

    internal enum class Picture { UNKNOWN, FINE, BLACK, FROZEN }

    @Synchronized
    fun start() {
        count = 0
        last = 0
        since = SystemClock.elapsedRealtime()
        usual = 0
        picture = Picture.UNKNOWN
        silent = false
        same = 0
    }

    @Synchronized
    fun stop() {
        last = 0
        presented = null
    }

    /** X thread, for each frame the game presents. [data] can be read by the CPU, or is null. */
    @Synchronized
    fun onFrame(data: ByteBuffer?, stride: Int, width: Int, height: Int) {
        val now = SystemClock.elapsedRealtime()
        val ms = (now - last).toInt()
        if (last > 0) {
            if (count < REPORT_FRAMES) times[count++] = ms
            if (usual > 0 && ms > LONG_MS && ms > usual * LONG_TIMES) long(ms)
        } else DebugParts.frames.log { "first frame, ${width}x$height, stride $stride" }
        last = now
        if (silent) {
            silent = false
            DebugParts.frames.log { "frames again after $ms ms" }
        }
        if (data == null || now - lookedAt < LOOK_MS) return
        lookedAt = now
        runCatching { look(data, if (stride > 0) stride else width, width, height) }
    }

    private fun long(ms: Int) {
        val collections = Debug.getRuntimeStat("art.gc.count")?.toLongOrNull() ?: 0
        val collected = collections - gc
        gc = collections
        DebugParts.frames.log(DebugLevel.WARN) { "long frame: $ms ms (usually $usual), $collected garbage collections in the app since the one before" }
    }

    /** A coarse grid is enough to tell a black or a still picture, and costs [GRID] squared reads a second. */
    internal fun look(data: ByteBuffer, pitch: Int, width: Int, height: Int) {
        val little = data.order() == ByteOrder.LITTLE_ENDIAN
        var sum = 0
        var next = 1
        for (row in 0 until GRID) for (column in 0 until GRID) {
            val at = ((height * (2 * row + 1) / (2 * GRID)) * pitch + width * (2 * column + 1) / (2 * GRID)) * 4
            if (at + 4 > data.capacity()) return
            val pixel = data.getInt(at)
            // Alpha is the last byte in memory, and opaque in a black picture too.
            val colour = if (little) pixel and 0xFFFFFF else pixel ushr 8
            sum += (colour and 255) + (colour shr 8 and 255) + (colour shr 16)
            next = next * 31 + pixel
        }
        same = if (next == hash) same + 1 else 0
        hash = next
        val now = if (sum < BLACK_SUM) Picture.BLACK else if (same >= FROZEN_LOOKS) Picture.FROZEN else Picture.FINE
        if (now == picture) return
        val before = picture
        picture = now
        when (now) {
            Picture.BLACK -> DebugParts.frames.warn { "the picture is black" }
            Picture.FROZEN -> DebugParts.frames.warn { "the picture hasn't changed for $FROZEN_LOOKS s, though frames arrive" }
            else -> if (before != Picture.UNKNOWN) DebugParts.frames.log { "the picture is back" }
        }
    }

    /** Sampler thread. */
    fun report() {
        val (sorted, from) = synchronized(this) {
            val now = SystemClock.elapsedRealtime()
            if (last > 0 && !silent && now - last > SILENT_MS) {
                silent = true
                DebugParts.frames.warn { "no frame from the game for ${now - last} ms" }
            }
            val taken = times.copyOf(count).also { it.sort() }
            count = 0
            (taken to now - since).also { since = now }
        }
        if (sorted.isEmpty()) return
        usual = percentile(sorted, 50)
        val shown = shown()
        DebugParts.frames.log { summary(sorted, from) + shown }
    }

    private fun shown(): String {
        // 0: the renderer counts only while it generates frames.
        val frames = runCatching { presented?.invoke() }.getOrNull()?.takeIf { it > 0 } ?: return ""
        val now = SystemClock.elapsedRealtime()
        val (before, at) = presentedAt
        presentedAt = frames to now
        return if (at == 0L || frames < before) "" else ", on screen %.1f FPS".format(Locale.US, (frames - before) * 1000.0 / (now - at).coerceAtLeast(1))
    }

    internal fun percentile(sorted: IntArray, percent: Int) = sorted[(sorted.size - 1) * percent / 100]

    internal fun summary(sorted: IntArray, ms: Long) = "game %.1f FPS, frame times p50 %d p95 %d p99 %d max %d ms".format(
        Locale.US, sorted.size * 1000.0 / ms.coerceAtLeast(1), percentile(sorted, 50), percentile(sorted, 95), percentile(sorted, 99), sorted.last(),
    )
}
