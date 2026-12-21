package app.gamenative.wow.debug

import android.app.ApplicationExitInfo
import app.gamenative.wow.ProcessExit
import app.gamenative.wow.exitReasonName
import java.util.Locale

/** What a session's log says went wrong, in plain words. [id] is stable, for programs; [at] is the wall-clock time. */
internal data class Finding(val id: String, val text: String, val at: Long? = null)

/** Pure: reads a session's lines and Android's record of how its process ended. */
internal object DebugFindings {
    val ENDINGS = setOf("app_crash", "game_exit", "no_ending")
    private const val ENTERED = "state: world entered"
    private const val LEFT = "state: world left"
    private val DEVICE_LOST = Regex("""(?i)VK_ERROR_DEVICE_LOST|device (?:was |is )?lost|gpu hang""")
    private val NO_MEMORY = Regex("""VK_ERROR_OUT_OF_(?:DEVICE|HOST)_MEMORY|DXGI_ERROR_OUT_OF_MEMORY|failed to allocate (?:device )?memory""", RegexOption.IGNORE_CASE)
    private val GAME_CRASH = Regex("""(?i)unhandled (?:page fault|exception)|ERROR #\d+""")
    private val BLOCKED = Regex("""blocked: (\S+) (.*?)(?: < .*)?$""")
    private val LUA = Regex("""lua: error: (?:\[([^\]]+)] )?(.*)""")
    private val SIGNAL = Regex("""SIGNAL (?:app )?got (\w+)\(\d+\).*sender: (.*?)(?: receiver: .*)?$""")
    private val SYSTEM_SIGNAL = Regex("""SIGNAL (?:app )?got (\w+)\(\d+\).*? si_uid=(0|1000) """)
    private val GUEST_EXIT = Regex("""game ended: guest_exit_(-?\d+)""")
    private val STORAGE_LOST = Regex("""^unmounted|MEDIA_(?:EJECT|UNMOUNTED|REMOVED|BAD_REMOVAL)|changed: .* (?:ejecting|unmounted|removed|bad_removal)$""")
    private val DUMPED = Regex("""DEBUG\s*: .*name: .*>>> (.*) <<<""")
    private val FRAME = Regex("""DEBUG\s*: +#00 pc [0-9a-f]+ +(\S+)(?: \((?!BuildId)(.*?)\+\d+\))?""")
    private val FRAMEGEN = Regex("""^(failed|refused) engine="(.*?)" reason="?(.*?)"?$""")
    private val PICTURE_OVER = Regex("^(?:the picture is back|frames again)")
    private const val AFTER_LOADING_MS = 10_000L
    // A normal quit is silent for 13 to 16 s while the game saves and ends; the app's own close gives it as long.
    private const val QUIT_MS = 30_000L
    private val SILENT = Regex("""^no frame from the game for (\d+) ms""")
    private val CLOSING = Regex("""Closing the game: \w+ after (\d+) ms""")
    private const val ASKED_BEFORE_MS = 5_000L
    private const val ASKED_AFTER_MS = 1_000L
    // Away from an inn, Log Out counts down 20 s before the world is left.
    private const val LOGOUT_MS = 25_000L
    private const val MENU_PRESS = "input: LeftButton down on GameMenuFrame"
    // The game's first picture can be black for a moment.
    private const val OPENING_BLACK_MS = 5_000L
    private const val DUMP_LINES = 200
    private val HOT = setOf("SEVERE", "CRITICAL", "EMERGENCY", "SHUTDOWN")

    fun of(lines: List<DebugLine>, exit: ProcessExit?, running: Boolean): List<Finding> = buildList {
        val entered = lines.firstOrNull { ENTERED in it.text }
        fun first(match: (DebugLine) -> Boolean) = lines.firstOrNull(match)
        fun add(id: String, line: DebugLine?, text: (DebugLine) -> String) { line?.let { add(Finding(id, text(it), it.time.wall)) } }

        ending(lines, exit, running)?.let(::add)
        add("device_lost", first { DEVICE_LOST.containsMatchIn(it.text) }) { line ->
            val after = entered?.takeIf { it.time.boot <= line.time.boot }?.let { seconds(line.time.boot - it.time.boot) + " after entering the world" }
            "The GPU driver lost the device" + (after?.let { " $it" } ?: ", before the world was entered")
        }
        add("gpu_memory", first { NO_MEMORY.containsMatchIn(it.text) }) { "The GPU ran out of memory: ${short(it.text)}" }
        crashes(lines).distinctBy { it.text }.take(3).forEach(::add)
        add("game_crash", first { (it.part == "wine" || it.part == "game") && GAME_CRASH.containsMatchIn(it.text) }) { "The game crashed: ${short(it.text)}" }
        val system = lines.mapNotNull { line -> SYSTEM_SIGNAL.find(line.text)?.takeIf { line.part == "process" }?.let { line to it.groupValues } }
        system.firstOrNull()?.let { (line, groups) ->
            val signals = system.map { it.second[1] }.distinct().joinToString(" then ")
            add(Finding("system_stop", "Android's system stopped the game's processes (uid ${groups[2]}, $signals), not the app", line.time.wall))
        } ?: add("signal", first { it.part == "process" && SIGNAL.containsMatchIn(it.text) }) { line ->
            val (signal, sender) = SIGNAL.find(line.text)!!.destructured
            "A process of the game was told to stop ($signal) by ${short(sender)}"
        }
        val start = lines.lastOrNull { it.part == "session" && it.text == "game start" }?.time?.boot
        add("storage_lost", first { it.part == "storage" && start != null && it.time.boot >= start && STORAGE_LOST.containsMatchIn(it.text) }) { "Storage was taken away while the game was open: ${short(it.text)}" }
        // The crash handler holds the main thread while it writes its report; that isn't a second problem.
        val crashed = first { it.part == "session" && it.text.startsWith("app crash") }?.time?.boot ?: Long.MAX_VALUE
        add("stall", first { "Main thread stall" in it.text && it.time.boot < crashed }) { "The app itself stopped responding" }
        val loading = loading(lines)
        val pictures = lines.filter { it.part == "frames" }
        // A still picture is normal while loading, but not when it outlasts the loading screen.
        fun picture(match: (DebugLine) -> Boolean) = pictures.firstOrNull { line ->
            val over = loading.firstOrNull { line.time.boot in it }?.let { it.last + AFTER_LOADING_MS }
            match(line) && (over == null || lines.last().time.boot > over && pictures.none { PICTURE_OVER.containsMatchIn(it.text) && it.time.boot in line.time.boot..over })
        }
        add("black", picture { "picture is black" in it.text && !opening(lines, pictures, it, running) }) { "The picture went black" }
        add("frozen", picture { "hasn't changed" in it.text }) { "The picture froze while the game kept running" }
        add("no_frames", picture { it.text.startsWith("no frame") && !quitting(lines, it) && !changingScreen(lines, it, running) }) { "The game stopped drawing: ${it.text}" }
        add("heat", first { line -> line.part == "phone" && HOT.any { "thermal $it" in line.text } }) { "The phone got too hot and slowed down" }
        add("low_memory", first { it.part == "phone" && ("(LOW)" in it.text || "out of memory" in it.text) }) { "The phone ran low on memory" }
        add("network", first { it.part == "phone" && it.text.startsWith("network lost") }) { "The network connection was lost" }
        lines.filter { it.part == "framegen" }.mapNotNull { line ->
            val (how, engine, reason) = FRAMEGEN.find(line.text)?.destructured ?: return@mapNotNull null
            if (how == "failed") Finding("framegen_failed", "Frame generation failed: $engine, $reason", line.time.wall)
            else Finding("framegen_off", "Frame generation did not run: $engine, ${reason.replace('_', ' ')}", line.time.wall)
        }.distinctBy { it.text }.forEach(::add)
        lines.mapNotNull { line -> BLOCKED.find(line.text)?.takeIf { line.part == "addon" }?.let { line to it.groupValues } }
            .groupBy { (_, groups) -> groups[1] + groups[2] }.values.take(5).forEach { same ->
                val (line, groups) = same.first()
                add(Finding("blocked", "The game blocked ${groups[1]}: ${short(groups[2])}${times(same.size)}", line.time.wall))
            }
        lines.mapNotNull { line -> LUA.find(line.text)?.takeIf { line.part == "addon" }?.let { line to it.groupValues } }
            .groupBy { (_, groups) -> groups[2] }.values.take(5).forEach { same ->
                val (line, groups) = same.first()
                add(Finding("lua_error", "Lua error in ${groups[1].ifEmpty { "the game's interface" }}: ${short(groups[2])}${times(same.size)}", line.time.wall))
            }
        val long = pictures.filter { line -> line.text.startsWith("long frame") && loading.none { line.time.boot in it } }
        if (long.size >= 5) add(Finding("stutter", "The picture stuttered ${long.size} times", long.first().time.wall))
    }

    /**
     * The player asked to quit, or left the world and the game quit right after, and the game ended normally soon after [silent].
     * A hang in the world comes before any "world left"; one on the character screen comes well after the picture came back.
     */
    private fun quitting(lines: List<DebugLine>, silent: DebugLine): Boolean {
        val at = silent.time.boot
        val lastFrame = lastFrame(silent) ?: return false
        val world = world(lines, at)
        if (world != null && ENTERED in world.text) return false
        if (lines.any { it.part == "frames" && it.time.boot >= at && it.text.startsWith("frames again") || it.part == "process" && SIGNAL.containsMatchIn(it.text) }) return false
        // The app's exit asked after the last frame asked a game that already hung.
        val closed = closeAsked(lines, lastFrame)
        if (closed != null && closed > lastFrame + ASKED_AFTER_MS) return false
        if (!askedToQuit(lines, lastFrame, closed) && (world == null || !rightAfter(lines, world, lastFrame, at))) return false

        return lines.any { it.part == "session" && it.text == "game ended: guest_exit_0" && it.time.boot in at..at + QUIT_MS }
    }

    /** The last time before [at] that the player entered or left the world. */
    private fun world(lines: List<DebugLine>, at: Long) =
        lines.lastOrNull { it.part == "addon" && it.time.boot <= at && (ENTERED in it.text || it.text == LEFT) }

    /** The game's Exit Game logs out and quits: the picture stops as the world is left, or as it comes back on the character screen. */
    private fun rightAfter(lines: List<DebugLine>, left: DebugLine, lastFrame: Long, at: Long): Boolean {
        val back = lines.firstOrNull { it.part == "frames" && it.time.boot in left.time.boot..at && it.text.startsWith("frames again") }
        return lastFrame - (back ?: left).time.boot in -ASKED_BEFORE_MS..ASKED_BEFORE_MS
    }

    /**
     * Out of the world, the picture stopped as the world was left or as the player pressed, and came back within 30 s: the way to
     * the character screen, the login screen or the world. The addon isn't loaded there, so that press is all that tells it from a hang.
     * In a report made before it came back, the 30 s count to the report.
     */
    private fun changingScreen(lines: List<DebugLine>, silent: DebugLine, running: Boolean): Boolean {
        val lastFrame = lastFrame(silent) ?: return false
        val back = lines.firstOrNull { it.part == "frames" && it.time.boot >= silent.time.boot && it.text.startsWith("frames again") }
        val world = world(lines, silent.time.boot)
        val asked = if (world == null || world.text == LEFT) leftWorld(lines, silent) || askedToQuit(lines, lastFrame, null) else back == null && loggingOut(lines, lastFrame)
        if (!asked) return false

        return (back ?: reportedAt(lines, silent, running) ?: return false).time.boot <= lastFrame + QUIT_MS
    }

    /** The report's last line, when the game was still open then: what [since] began may yet end well. */
    private fun reportedAt(lines: List<DebugLine>, since: DebugLine, running: Boolean) =
        lines.last().takeIf { running && lines.none { it.part == "session" && it.text.startsWith("game ended") && it.time.boot >= since.time.boot } }

    /**
     * The last press before [lastFrame] was a button of the game menu, as with Log Out. "world left" comes from the file the game
     * saves while it is silent, so a report made in the first seconds doesn't have it yet.
     */
    private fun loggingOut(lines: List<DebugLine>, lastFrame: Long): Boolean {
        val press = lines.lastOrNull { it.part == "addon" && it.time.boot <= lastFrame && it.text.startsWith(MENU_PRESS) }?.time?.boot ?: return false
        return press >= lastFrame - LOGOUT_MS && lines.none { it.part == "input" && " down" in it.text && it.time.boot in press + 1..lastFrame }
    }

    /** [silent] began as the world was left: the way to the character screen. */
    private fun leftWorld(lines: List<DebugLine>, silent: DebugLine): Boolean {
        val lastFrame = lastFrame(silent) ?: return false
        val left = world(lines, silent.time.boot)?.takeIf { it.text == LEFT }?.time?.boot ?: return false
        return left in lastFrame - ASKED_BEFORE_MS..lastFrame + ASKED_BEFORE_MS
    }

    private fun lastFrame(silent: DebugLine) = SILENT.find(silent.text)?.let { silent.time.boot - it.groupValues[1].toLong() }

    /**
     * [black] is the game's very first picture, or the first after a change of screen, and the next one came soon, or the game
     * stopped drawing soon to quit: Exit Game leaves the world and the character screen stays black until the game ends.
     */
    private fun opening(lines: List<DebugLine>, pictures: List<DebugLine>, black: DebugLine, running: Boolean): Boolean {
        val at = black.time.boot
        val start = pictures.lastOrNull { it.time.boot in at - 1_000..at && (it.text.startsWith("first frame") || it.text.startsWith("frames again")) } ?: return false
        val silent = pictures.lastOrNull { it.time.boot <= start.time.boot && SILENT.containsMatchIn(it.text) }
        if (start.text.startsWith("frames again") && (silent == null || !changingScreen(lines, silent, running))) return false

        val over = pictures.firstOrNull { it.time.boot >= at && (it.text == "the picture is back" || SILENT.containsMatchIn(it.text)) }
        if (over == null) return reportedAt(lines, black, running)?.let { it.time.boot <= at + OPENING_BLACK_MS } ?: false

        return (lastFrame(over) ?: over.time.boot) <= at + OPENING_BLACK_MS && (over.text == "the picture is back" || quitting(lines, over))
    }

    /** When the app's exit was asked, from the first of its lines after [lastFrame]: each says how long it has been at it. */
    private fun closeAsked(lines: List<DebugLine>, lastFrame: Long) =
        lines.firstNotNullOfOrNull { line -> CLOSING.find(line.text)?.takeIf { line.part == "app" && line.time.boot >= lastFrame }?.let { line.time.boot - it.groupValues[1].toLong() } }

    /**
     * The game logs no quit of its own, so the player must have asked for it as the last frame came: with the app's exit, whose
     * time counts when there was one, or else with a tap or a key. Asking a game that already hangs comes later.
     */
    private fun askedToQuit(lines: List<DebugLine>, lastFrame: Long, closed: Long?): Boolean {
        val asked = closed?.let(::listOf) ?: lines.filter { it.part == "input" && " down" in it.text }.map { it.time.boot }
        return asked.any { it in lastFrame - ASKED_BEFORE_MS..lastFrame + ASKED_AFTER_MS }
    }

    /**
     * When loading screens were up, only those that ended: in one that never does, a still picture is a real problem.
     * The addon starts in the middle of the one at login, so that one counts from the game's start, the last world or the picture's last change.
     */
    private fun loading(lines: List<DebugLine>): List<LongRange> = buildList {
        var from = 0L
        var open: Long? = null
        for ((time, part, _, text) in lines) when {
            part == "frames" && text == "the picture is back" -> from = time.boot
            part != "addon" -> Unit
            text == "state: loading screen on" -> open = time.boot
            text == LEFT || text == "state: logout or reload" -> from = time.boot
            text.startsWith("log: on, ") -> open = open ?: from
            text == "state: loading screen off" -> {
                open?.let { add(it..time.boot) }
                open = null
                from = time.boot
            }
        }
    }

    /** Android's crash dumps, of the app and of the game's processes: which program, and the first place in its stack. */
    private fun crashes(lines: List<DebugLine>): List<Finding> = lines.withIndex().mapNotNull { (index, line) ->
        val program = DUMPED.find(line.text)?.groupValues?.get(1) ?: return@mapNotNull null
        val place = lines.subList(index, minOf(index + DUMP_LINES, lines.size)).firstNotNullOfOrNull { FRAME.find(it.text) }?.groupValues?.let { (_, file, function) -> " in ${file.substringAfterLast('/')} $function".trimEnd() }
        Finding("native_crash", "Crash of ${program.substringAfterLast('/')}${place.orEmpty()}", line.time.wall)
    }

    /** How the session ended, or null when the player closed the game or it's still running. */
    private fun ending(lines: List<DebugLine>, exit: ProcessExit?, running: Boolean): Finding? {
        val ended = lines.lastOrNull { it.part == "session" && it.text.startsWith("game ended") }
        if (running) return null
        val javaCrash = lines.lastOrNull { it.part == "session" && it.text.startsWith("app crash") }
        if (javaCrash != null) return Finding("app_crash", "ForeverGo crashed: ${short(javaCrash.text.removePrefix("app crash: "))}", javaCrash.time.wall)
        val started = lines.any { it.part == "session" && it.text == "game start" }
        if (ended != null || !started) {
            // The app writes a line of its own after the one with the status.
            val exited = lines.lastOrNull { it.part == "session" && GUEST_EXIT.containsMatchIn(it.text) } ?: return null
            val status = GUEST_EXIT.find(exited.text)!!.groupValues[1].toInt()
            val how = if (status in 129..192) "The game was stopped from outside or crashed (signal ${status - 128})" else "The game ended by itself: ${SignalLog.exitText(status)}"
            return if (status == 0) null else Finding("game_exit", how, exited.time.wall)
        }
        if (exit == null) return Finding("no_ending", "ForeverGo ended without a trace while the game was open: killed, or the phone went off", lines.lastOrNull()?.time?.wall)
        val why = when (exit.reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> "Android closed ForeverGo: out of memory"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "ForeverGo crashed in native code (signal ${exit.status})"
            ApplicationExitInfo.REASON_CRASH -> "ForeverGo crashed"
            ApplicationExitInfo.REASON_ANR -> "Android closed ForeverGo because it stopped responding"
            ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> "ForeverGo was closed by the player or stopped from outside while the game was open"
            ApplicationExitInfo.REASON_SIGNALED -> "ForeverGo was killed with signal ${exit.status} while the game was open"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Android closed ForeverGo for using too much"
            else -> "ForeverGo ended while the game was open: ${exitReasonName(exit.reason)}"
        }
        return Finding("app_exit_${exit.reason}", why, exit.at)
    }

    private fun times(count: Int) = if (count > 1) " ($count times)" else ""

    private fun short(text: String) = text.lineSequence().first().trim().take(200)

    private fun seconds(ms: Long) = if (ms < 10_000) String.format(Locale.US, "%.1f s", ms / 1000.0) else "${ms / 1000} s"
}
