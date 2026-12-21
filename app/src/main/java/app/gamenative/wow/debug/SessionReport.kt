package app.gamenative.wow.debug

import android.content.Context
import app.gamenative.PluviaApp
import app.gamenative.wow.GraphicsRecovery
import app.gamenative.wow.ProcessExit
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One session as the report shows it: everything in one order, and what went wrong. */
internal class SessionReport(val session: DebugSession, val lines: List<DebugLine>, val findings: List<Finding>) {
    val marks get() = DebugMark.of(session.dir)

    /** `<time> +<seconds since the session began> <part> <level> <text>`. */
    fun timeline() = buildString {
        val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        appendLine("Session of ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date(session.started.wall))}, app ${session.app}. Time, seconds since the start, part, level, text.")
        lines.forEach { appendLine(render(it, clock)) }
    }

    /** The last game of the session as start and end in wall-clock time and how it ended, or null without one. */
    fun game(): Triple<Long, Long, String>? {
        val start = lines.lastOrNull { it.part == "session" && it.text == "game start" } ?: return null
        val ended = lines.firstOrNull { it.part == "session" && it.text.startsWith("game ended") && it.time.boot >= start.time.boot }
        val why = findings.firstOrNull { it.id in DebugFindings.ENDINGS || it.id.startsWith("app_exit") }
        return Triple(start.time.wall, ended?.time?.wall ?: why?.at ?: lines.last().time.wall, why?.text ?: when {
            ended == null -> "still running"
            DebugLog.SWITCHED_OFF in ended.text -> DebugLog.SWITCHED_OFF
            else -> "closed normally"
        })
    }

    private fun render(line: DebugLine, clock: SimpleDateFormat): String {
        val (time, part, level, text) = line
        val since = "%.3f".format(Locale.US, (time.boot - session.started.boot) / 1000.0)
        return "${clock.format(Date(time.wall))} +$since $part $level $text"
    }

    companion object {
        private val OWN_TAGS = Regex("""[VDIWEF] (?:Winlator_\w+|VkrLsfg|LsfgProbe|LsfgVkManager|BeaconReader|FGo|DEBUG|AndroidRuntime|libc|vulkan|adrenotools)\s*:""")
        private val SERIOUS = Regex("""^\d+ \d+ [EF] """)
        private val WINE_NOTABLE = Regex("""(?i)\berr:|^err:|^warn:|swap ?chain|present mode|buffer size|image (?:count|format)|VK_ERROR|device lost|GPLAsync|^info: +(?:DXVK|Driver|Vulkan|Game)|unhandled|fatal""")
        private val SAVED = Regex("""^\s*(?:\[\d+] = )?"((?:[^"\\]|\\.)*)",?(?:\s*--.*)?$""")
        private const val PARTS_FROM = 2
        private val ADDON_ERROR = Regex("""^(lua: error(?: again, \d+ times)?: (?:\[[^\]]*] )?|blocked: )(.*)$""")
        private val CHUNK_FILE = Regex("""\[string "@([^"]*)"]""")
        private val CHUNK = Regex("""\[string ".*"]""")
        private val PLACE = Regex("""^(\[string]:\d+|[^:\n]*?\.(?:lua|xml):\d+): (.*)$""")
        private val RUNTIME = Regex("""^(?:attempt to |bad argument #|table index is |stack overflow|invalid key to 'next'|'for' )[\w #'(),.:?<>-]*$""")
        private val GAME_ERROR = Regex("""(Lua Error: )([^\r\n]*)""")
        private val STACK_FRAME = Regex("""^(?:\[C]|\(tail call\)|[^"]*?:\d+): (?:in [^"]*|\?)$|^\.\.\.$""")

        /** Newest first: the last games, and the app's own last runs. */
        fun all(context: Context, game: File?): List<SessionReport> {
            val exits = GraphicsRecovery.processExits(context)
            val saved = savedLines(game)
            val live = DebugTimeline.session
            return DebugSessions.list(DebugSessions.root(context)).map { session ->
                val exit = exits.filter { it.pid == session.pid && it.process == context.applicationInfo.processName && it.at >= session.started.wall }.minByOrNull { it.at }
                of(session, exit, running = session.dir == live && PluviaApp.xEnvironment != null, saved)
            }
        }

        fun of(session: DebugSession, exit: ProcessExit?, running: Boolean, saved: List<Pair<Long, DebugLine>> = emptyList()): SessionReport {
            val timeline = SessionFiles.read(session.dir, DebugStream.TIMELINE).map(::withoutFreeText)
            val logcat = SessionFiles.read(session.dir, DebugStream.LOGCAT).filter { OWN_TAGS.containsMatchIn(it.text) || SERIOUS.containsMatchIn(it.text) }
            val wine = SessionFiles.read(session.dir, DebugStream.WINE).filter { WINE_NOTABLE.containsMatchIn(it.text) }
            val lines = (timeline + logcat + wine + SignalLog.read(session) + missing(session, timeline, saved.map { (wall, line) -> wall to withoutFreeText(line) })).sortedBy { it.time.boot }
            return SessionReport(session, lines, DebugFindings.of(lines, exit, running))
        }

        /**
         * An addon's error as Debug.lua writes it since Beta 4.4, also for lines an earlier one wrote: its places and stack, and its
         * message only when the Lua runtime wrote it. An addon's own message, or a chunk named after a typed command, can hold chat or a name.
         */
        internal fun withoutFreeText(line: DebugLine): DebugLine {
            val (head, rest) = ADDON_ERROR.find(line.text)?.destructured?.takeIf { line.part == DebugParts.addon.name } ?: return line
            val pieces = rest.split(" < ").map(::chunkless)
            val frames = pieces.drop(1).filter(STACK_FRAME::matches)
            if (head == "blocked: ") return line.copy(text = (listOf(head + pieces.first()) + frames).joinToString(" < "))

            return line.copy(text = (listOf(head + errorText(pieces.first())) + frames).joinToString(" < "))
        }

        /** One of the game's own logs, the same way: its Lua errors keep their places, and no chunk keeps its name. */
        internal fun gameLog(text: String) = chunkless(GAME_ERROR.replace(text) { it.groupValues[1] + errorText(it.groupValues[2]) })

        /** A Lua error's places, then its message only when the Lua runtime wrote it. */
        private fun errorText(error: String): String {
            var message = chunkless(error)
            var places = ""
            while (true) {
                val (place, after) = PLACE.find(message)?.destructured ?: break
                places += "$place: "
                message = after
            }
            return places + if (message.length <= 160 && RUNTIME.matches(message)) message else "(text left out)"
        }

        /** A chunk named after a typed command can hold chat; one loaded from a file keeps the file's name. */
        private fun chunkless(text: String) = CHUNK.replace(CHUNK_FILE.replace(text, "$1"), "[string]")

        /** The addon's own copy of its log, for what never came through the picture: combat, and lines lost in a gap. */
        private fun missing(session: DebugSession, timeline: List<DebugLine>, saved: List<Pair<Long, DebugLine>>): List<DebugLine> {
            if (!session.game || saved.isEmpty()) return emptyList()
            val end = timeline.lastOrNull()?.time?.wall ?: return emptyList()
            val seen = timeline.filter { it.part == DebugParts.addon.name }.groupBy({ it.text }, { it.time.wall })
            return saved.filter { (wall, line) -> wall in session.started.wall..end && seen[line.text].orEmpty().none { kotlin.math.abs(it - wall) < 5_000 } }
                .map { (wall, line) -> line.copy(time = session.at(wall)) }
        }

        private fun savedLines(game: File?): List<Pair<Long, DebugLine>> {
            val accounts = File(game ?: return emptyList(), "WTF/Account").listFiles().orEmpty()
            return accounts.map { File(it, "SavedVariables/ForeverGo.lua") }.filter { it.isFile }.flatMap { file -> runCatching { saved(file.readLines()) }.getOrDefault(emptyList()) }
        }

        /** Pure. `~<epoch s> <GetTime ms>` at each UI load sets the clock for the lines after it. */
        internal fun saved(file: List<String>): List<Pair<Long, DebugLine>> {
            val from = file.indexOfFirst { it.startsWith("ForeverGoDebug = {") }
            if (from < 0) return emptyList()
            var offset: Long? = null
            return file.drop(from + 1).takeWhile { it != "}" }.mapNotNull { raw ->
                val text = SAVED.matchEntire(raw)?.groupValues?.get(1)?.replace("\\\"", "\"")?.replace("\\n", "\n")?.replace("\\\\", "\\") ?: return@mapNotNull null
                if (text.startsWith("~")) {
                    val (epoch, clock) = text.drop(1).split(' ').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 } ?: return@mapNotNull null
                    offset = epoch * 1000 - clock
                    return@mapNotNull null
                }
                val (time, part, level, rest) = text.split(' ', limit = 4).takeIf { it.size == 4 } ?: return@mapNotNull null
                val wall = (time.toLongOrNull() ?: return@mapNotNull null) + (offset ?: return@mapNotNull null)
                // As the timeline writes its own lines, so the same line from both is seen as one.
                wall to DebugLine(DebugTime(0, wall), DebugParts.addon.name, level[0], "$part: ${rest.replace('\u0001', '\n').trimEnd()}")
            }
        }

        /** The timeline's lines of each part, from its finished and cleaned text. */
        fun parts(timeline: String): Map<String, String> {
            val out = LinkedHashMap<String, StringBuilder>()
            var current: StringBuilder? = null
            timeline.lineSequence().drop(1).forEach { line ->
                if (!line.startsWith("\t")) current = line.split(' ', limit = PARTS_FROM + 2).getOrNull(PARTS_FROM)?.let { out.getOrPut(it, ::StringBuilder) }
                current?.appendLine(line)
            }
            return out.mapValues { it.value.toString() }
        }
    }
}
