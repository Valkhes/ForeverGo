package app.gamenative.wow.debug

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.HandlerThread
import android.view.PixelCopy
import android.view.SurfaceView
import app.gamenative.PluviaApp
import app.gamenative.wow.touch.TouchSession
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Quick Menu, Mark problem: a line in the timeline, the picture, and the full state of the app and the addon at that moment. */
object DebugMark {
    const val MAX = 12
    private const val DIR = "marks"
    const val PICTURE = "picture.jpg"
    const val STATE = "state.txt"
    private const val WIDTH = 1280
    private const val QUALITY = 80
    private const val WAIT_MS = 1_500L

    @Volatile private var saving: Thread? = null

    /** Set while a mark waits for the game's next frame. */
    @Volatile private var wanted: ((Bitmap) -> Unit)? = null

    /** The marks of a session, in order. */
    internal fun of(session: File): List<File> = File(session, DIR).listFiles().orEmpty().filter { it.isDirectory }.sortedBy { it.name.toIntOrNull() }

    /** Those of every session that have a picture, newest session first. */
    internal fun pictures(context: Context): List<File> =
        DebugSessions.list(DebugSessions.root(context)).flatMap { of(it.dir) }.filter { File(it, PICTURE).isFile }

    /** Returns the mark's number at once, or null when there is no room for another. The rest happens in the background. */
    fun mark(context: Context): Int? {
        val session = DebugTimeline.session ?: return null
        val number = of(session).size + 1
        if (number > MAX) return null
        val dir = File(session, "$DIR/$number").apply { mkdirs() }
        DebugParts.mark.error { "Problem marked: $number" }
        TouchSession.markProblem()
        val app = context.applicationContext
        saving = thread(isDaemon = true, name = "debug-mark") {
            runCatching { File(dir, STATE).writeText(DebugReport.diagnostics(app) + "\n" + LaunchProbe.processes()) }
                .onFailure { DebugParts.mark.warn { "no state for mark $number: $it" } }
            val picture = onScreen() ?: nextFrame()
            if (picture == null) DebugParts.mark.warn { "no picture for mark $number" } else save(picture, File(dir, PICTURE))
            DebugTimeline.flushNow()
        }
        return number
    }

    /** For a report right after a mark. */
    internal fun awaitSaved() { saving?.join(2 * WAIT_MS + 1_000) }

    private fun save(picture: Bitmap, file: File) {
        val small = if (picture.width <= WIDTH) picture else Bitmap.createScaledBitmap(picture, WIDTH, picture.height * WIDTH / picture.width, true)
        file.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
    }

    /** What the game's surface shows. Nothing when the game goes to the screen past it, and nothing but black then on some phones. */
    private fun onScreen(): Bitmap? {
        val view = PluviaApp.xServerView as? SurfaceView ?: return null
        if (!view.holder.surface.isValid || view.width <= 0) return null
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val done = CountDownLatch(1)
        var result = -1
        val callback = HandlerThread("debug-picture").apply { start() }
        runCatching { PixelCopy.request(view, picture, { result = it; done.countDown() }, Handler(callback.looper)) }.onFailure { done.countDown() }
        done.await(WAIT_MS, TimeUnit.MILLISECONDS)
        callback.quitSafely()
        return picture.takeIf { result == PixelCopy.SUCCESS && !black(it) }
    }

    private fun black(picture: Bitmap): Boolean {
        val small = Bitmap.createScaledBitmap(picture, 16, 9, true)
        return (0 until 144).all { small.getPixel(it % 16, it / 16) and 0xF8F8F8 == 0 }
    }

    private fun nextFrame(): Bitmap? {
        val done = CountDownLatch(1)
        var picture: Bitmap? = null
        wanted = { picture = it; done.countDown() }
        done.await(WAIT_MS, TimeUnit.MILLISECONDS)
        wanted = null
        return picture
    }

    /** X thread. Copies the frame only when a mark asked for it. */
    internal fun onFrame(data: ByteBuffer, stride: Int, width: Int, height: Int) {
        val take = wanted ?: return
        wanted = null
        val pitch = if (stride > 0) stride else width
        val row = IntArray(width)
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val source = data.duplicate().order(ByteOrder.LITTLE_ENDIAN).apply { clear() }.asIntBuffer()
        val blueFirst = DebugStrip.swapped == true
        for (y in 0 until height) {
            source.position(y * pitch)
            source.get(row)
            for (x in 0 until width) {
                val p = row[x]
                // In memory red, green, blue; read as one number that is blue, green, red.
                row[x] = 0xFF shl 24 or if (blueFirst) p and 0xFFFFFF else (p and 0xFF shl 16) or (p and 0xFF00) or (p shr 16 and 0xFF)
            }
            picture.setPixels(row, 0, width, 0, y, width, 1)
        }
        take(picture)
    }

    /** A picture small enough for the report screen's list. */
    fun preview(mark: File): Bitmap? = BitmapFactory.decodeFile(File(mark, PICTURE).path, BitmapFactory.Options().apply { inSampleSize = 4 })
}
