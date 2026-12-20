package app.gamenative.wow.debug

import android.content.Context
import android.os.Process
import java.io.File
import timber.log.Timber

/**
 * Who stops Wine, while Debug Log is on. The app and every Wine process write the stop signals they send and get, and how they
 * end, into the session's signals.log (signalrecorder/signal_recorder.c). The report puts those lines into the timeline.
 */
object SignalLog {
    const val ENV = "FOREVERGO_SIGNAL_LOG"
    const val LIBRARY = "libsignalrecorder.so"
    internal const val FILE = "signals.log"
    private const val CALLERS = 6
    private const val COMMAND = 240

    private val LINE = Regex("""^(\d{13}) (.*)$""")
    private val SENDER = Regex("""si_uid=(\d+) """)
    private val USERS = mapOf(0 to "root", 1000 to "Android", 2000 to "the adb shell")

    private external fun nativeWatch(path: String): Boolean

    /** A new launch. Null while Debug Log is off, or when the recorder isn't there; the launch goes on without it then. */
    @JvmStatic
    fun start(): File? {
        if (!DebugTimeline.on) return null
        val file = File(DebugTimeline.session ?: return null, FILE)
        return runCatching {
            System.loadLibrary("signalrecorder")
            check(nativeWatch(file.path)) { "the file can't be opened" }
            file
        }.onFailure { Timber.w("No signal recorder: $it") }.getOrNull()
    }

    @JvmStatic
    fun log(message: String) = DebugParts.process.log { message }

    /** [log] with the code that led here, nearest first. */
    @JvmStatic
    fun logCaller(message: String) = DebugParts.process.log {
        "$message, called by " + Throwable().stackTrace.filter { it.className != SignalLog::class.java.name && it.className != DebugPart::class.java.name }.take(CALLERS)
            .joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
    }

    /** Java gives 128 + the signal for a process a signal ended, which a program can also return by itself. */
    @JvmStatic
    fun exitText(status: Int) = when {
        status == 58 -> "exit code 58 (0x3a, the lowest byte of 0xC000013A, Wine's Ctrl-C exit; its EXIT line has the full status)"
        status in 129..192 -> "$status, so ended by signal ${status - 128}, or exit code $status if it has an EXIT line"
        else -> "exit code $status"
    }

    /** A process's command without the folders, which only make it longer. */
    internal fun command(proc: File) = File(proc, "cmdline").readText().trimEnd('\u0000').split('\u0000')
        .joinToString(" ") { if (it.startsWith('/') && it.lastIndexOf('/') > 0) it.substringAfterLast('/') else it }.take(COMMAND)

    /** The native lines of a session. A sender is only named when it's Android itself, the shell or this app. */
    internal fun read(session: DebugSession, myUid: Int = Process.myUid()): List<DebugLine> {
        val file = File(session.dir, FILE).takeIf { it.isFile } ?: return emptyList()
        return runCatching { file.readLines() }.getOrDefault(emptyList()).mapNotNull { line ->
            val (wall, text) = LINE.matchEntire(line)?.destructured ?: return@mapNotNull null
            val uid = SENDER.find(text)?.groupValues?.get(1)?.toInt()
            val who = uid?.let { " (from ${if (it == myUid) "this app" else USERS[it] ?: "another app"})" }.orEmpty()
            DebugLine(session.at(wall.toLong()), "process", if (text.startsWith("SIGNAL")) 'W' else 'I', text + who)
        }
    }
}
