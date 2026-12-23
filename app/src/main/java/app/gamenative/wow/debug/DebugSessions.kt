package app.gamenative.wow.debug

import android.content.Context
import android.os.Process
import com.winlator.core.FileUtils
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject

/** What ties a session's clocks together and to Android's own record of the process. */
internal data class DebugSession(val dir: File, val started: DebugTime, val pid: Int, val app: String, val game: Boolean) {
    /** A wall-clock time from logcat or a native log on this session's boot clock. */
    fun at(wall: Long) = DebugTime(wall - started.wall + started.boot, wall)
}

/**
 * One folder for each run of the app and each game started in it, in the app's private storage, where no other app can read and
 * writing is fast. Runs without a game are kept apart: opening the app to share a report must not push out the game before it.
 */
internal object DebugSessions {
    const val KEEP_GAMES = 3
    private const val KEEP_OTHERS = 2
    const val MAX_BYTES = 60_000_000L
    private const val INFO = "session.json"
    private const val GAME = "game"

    fun root(context: Context) = File(context.filesDir, "debug_sessions")

    /** Starts the session's folder and points the timeline at it. */
    fun begin(context: Context, why: String) {
        val now = DebugTime.now()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date(now.wall))
        val dir = File(root(context), stamp).apply { mkdirs() }
        val info = JSONObject().put("v", 1).put("boot", now.boot).put("wall", now.wall).put("pid", Process.myPid()).put("app", LaunchHistory.appVersion)
        runCatching { File(dir, INFO).writeText(info.toString()) }
        DebugTimeline.start(dir) {
            runCatching { prune(root(context), keep = dir) }
            Redactor.of(context, DebugReport.gameFolder(context), emptyList())::clean
        }
        DebugParts.session.log { "$why, app ${LaunchHistory.appVersion}, process ${Process.myPid()}" }
    }

    /** A second game in the same run of the app gets a session of its own. */
    fun gameStarts(context: Context) {
        if (!DebugTimeline.on) return
        if (DebugTimeline.session?.let { File(it, GAME).exists() } == true) begin(context, "next game")
        DebugTimeline.session?.let { runCatching { File(it, GAME).createNewFile() } }
        DebugParts.session.log { "game start" }
    }

    /** Newest first. */
    fun list(root: File): List<DebugSession> = root.listFiles().orEmpty().filter { it.isDirectory }.sortedByDescending { it.name }.mapNotNull(::read)

    private fun read(dir: File): DebugSession? = runCatching {
        val info = JSONObject(File(dir, INFO).readText())
        DebugSession(dir, DebugTime(info.getLong("boot"), info.getLong("wall")), info.getInt("pid"), info.getString("app"), File(dir, GAME).exists())
    }.getOrNull()

    /** Over [maxBytes] the oldest go first, but never [keep], the one being written. */
    fun prune(root: File, keep: File?, maxBytes: Long = MAX_BYTES) {
        val (games, others) = list(root).partition { it.game || it.dir == keep }
        val kept = (games.take(KEEP_GAMES) + others.take(KEEP_OTHERS)).map { it.dir }.sortedByDescending { it.name }.toMutableList()
        var total = kept.sumOf(::size)
        while (total > maxBytes && kept.size > 1) total -= size(kept.removeAt(kept.lastIndex))
        root.listFiles().orEmpty().filter { it != keep && it !in kept }.forEach { FileUtils.delete(it) }
    }

    fun size(dir: File) = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun any(context: Context) = root(context).list().orEmpty().isNotEmpty()

    /** Everything recorded with Debug Log on, also the files older versions kept elsewhere. */
    fun clear(context: Context) {
        FileUtils.delete(root(context))
        listOf("app.log", "app.log.1").forEach { File(DebugLog.dir(context), it).delete() }
        listOf(WineFlightRecorder.DEBUG_CURRENT, WineFlightRecorder.DEBUG_PREVIOUS).forEach { File(WineFlightRecorder.dir(context), it).delete() }
    }
}
