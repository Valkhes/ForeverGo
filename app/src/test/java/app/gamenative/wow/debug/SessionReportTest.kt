package app.gamenative.wow.debug

import android.app.ApplicationExitInfo
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.gamenative.wow.ProcessExit
import java.io.File
import java.util.Random
import java.util.zip.ZipFile
import kotlin.math.roundToLong
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SessionReportTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root get() = DebugSessions.root(context)

    @Before @After fun clean() { root.deleteRecursively() }

    private fun line(at: Long, part: String, text: String, level: DebugLevel = DebugLevel.INFO) = DebugLine.of(DebugTime(1_000 + at, WALL + at), part, level, text)

    private fun session(name: String = "20260101-000000-000", vararg lines: String) = File(root, name).apply {
        mkdirs()
        File(this, "session.json").writeText(JSONObject().put("v", 1).put("boot", 1_000L).put("wall", WALL).put("pid", 7).put("app", "9.9 (1)").toString())
        File(this, "timeline.log").writeText(lines.joinToString(""))
        File(this, "game").createNewFile()
    }

    private fun report(dir: File, exit: ProcessExit? = null, saved: List<Pair<Long, DebugLine>> = emptyList(), running: Boolean = false) =
        SessionReport.of(DebugSessions.list(root).first { it.dir == dir }, exit, running, saved)

    /** Lines copied as a report's timeline.log shows them: clock, seconds since the start, part, level, text. */
    private fun real(vararg lines: String) = lines.map { line ->
        val (_, since, part, level, text) = line.split(' ', limit = 5)
        val at = (since.toDouble() * 1000).roundToLong()
        "${1_000 + at} ${WALL + at} $part $level $text\n"
    }

    private fun exit(reason: Int, status: Int = 0) = ProcessExit(7, "app", reason, status, WALL + 9_000, 100, 0, 0)

    @Test fun clocksOfAllSourcesMeetInOneOrder() {
        val dir = session(lines = arrayOf(line(0, "session", "game start"), line(3_000, "addon", "state: world entered (login), zone A"), line(6_000, "frames", "game 60 FPS, 5% of one core, 100%s")))
        File(dir, "logcat.log").writeText(line(2_000, "logcat", "10 10 E AndroidRuntime: boom"))
        File(dir, "wine.log").writeText(line(4_000, "wine", "err:   Presenter: VK_ERROR_DEVICE_LOST") + line(4_100, "wine", "trace: nothing to see"))
        File(dir, "signals.log").writeText("${WALL + 5_000} SIGNAL got SIGINT(2) si_code=0 (SI_USER, kill) si_pid=1 si_uid=0 sender: pid=1 (already gone) receiver: pid=9\n${WALL + 5_001} SIGNAL got SIGTERM(15) si_code=0 (SI_USER, kill) si_pid=1 si_uid=0 sender: pid=1 receiver: pid=9\n")
        val saved = SessionReport.saved(listOf("ForeverGoDebug = {", "\"~${(WALL + 10_000) / 1000} 60000\",", "\"52500 cast W failed 133\",", "\"53000 state I world entered (login), zone A\",", "}"))
        val report = report(dir, saved = saved)
        assertEquals(listOf("session", "logcat", "addon", "addon", "wine", "process", "process", "frames"), report.lines.map { it.part })
        assertEquals("cast: failed 133", report.lines[2].text)
        val lost = report.findings.first { it.id == "device_lost" }
        assertEquals("The GPU driver lost the device 1.0 s after entering the world", lost.text)
        assertEquals("Android's system stopped the game's processes (uid 0, SIGINT then SIGTERM), not the app", report.findings.first { it.id == "system_stop" }.text)
        assertFalse(report.findings.any { it.id == "signal" })
        val text = report.timeline()
        assertTrue(text, "+4.000 wine I err:" in text)
        assertTrue(text, "+6.000 frames I game 60 FPS, 5% of one core, 100%s" in text)
        assertFalse("trace" in text)
        assertEquals(setOf("session", "logcat", "addon", "wine", "process", "frames"), SessionReport.parts(text).keys)
    }

    /** Dev 199: the stack ends in a line break, which the addon writes as " < "; the timeline drops the space, the saved copy kept it. */
    @Test fun anErrorInTheTimelineAndTheSavedCopyIsListedOnce() {
        val error = "error: [Blizzard] [string]:1: (text left out) < [C]: in function 'RunScript' < [X.lua]:451: in function <...X.lua:451> < "
        val dir = session(lines = arrayOf(line(0, "session", "game start"), line(2_500, "addon", "lua: $error", DebugLevel.ERROR)))
        val saved = SessionReport.saved(listOf("ForeverGoDebug = {", "\"~${(WALL + 10_000) / 1000} 60000\",", "\"52000 lua E $error\",", "}"))
        val report = report(dir, saved = saved)
        assertEquals(1, report.lines.count { it.text.startsWith("lua: error") })
        assertEquals(1, report.findings.count { it.id == "lua_error" })
    }

    @Test fun theSavedCopyOfAPhoneOnForWeeks() {
        val saved = SessionReport.saved(listOf("ForeverGoDebug = {", "\"~${WALL / 1000} 2195256758\",", "\"2195256258 state I before\",", "}"))
        assertEquals(listOf(WALL / 1000 * 1000 - 500), saved.map { it.first })
    }

    @Test fun endingsInPlainWords() {
        val dir = session(lines = arrayOf(line(0, "session", "game start"), line(1, "addon", "blocked: ForeverGo UseAction() (blocked), last button Bank, 0.1 s before < x", DebugLevel.ERROR), line(2, "addon", "lua: error: [Other] Other/x.lua:3: attempt to call a nil value < Other", DebugLevel.ERROR)))
        fun first(exit: ProcessExit?) = report(dir, exit).findings.first().text
        assertEquals("Android closed ForeverGo: out of memory", first(exit(ApplicationExitInfo.REASON_LOW_MEMORY)))
        assertEquals("ForeverGo crashed in native code (signal 11)", first(exit(ApplicationExitInfo.REASON_CRASH_NATIVE, 11)))
        assertTrue(first(null).startsWith("ForeverGo ended without a trace"))
        assertEquals(Triple(WALL, WALL + 9_000, "Android closed ForeverGo: out of memory"), report(dir, exit(ApplicationExitInfo.REASON_LOW_MEMORY)).game())
        val findings = report(dir).findings
        assertEquals("The game blocked ForeverGo: UseAction() (blocked), last button Bank, 0.1 s before", findings.first { it.id == "blocked" }.text)
        assertTrue(findings.first { it.id == "lua_error" }.text.startsWith("Lua error in Other: Other/x.lua:3: attempt to call a nil value"))
        File(dir, "timeline.log").appendText(line(9, "session", "game ended: guest_exit_0", DebugLevel.ERROR))
        assertEquals(Triple(WALL, WALL + 9, "closed normally"), report(dir).game())
        assertTrue("a normal end is no finding", report(dir).findings.none { it.id.startsWith("app_") || it.id == "no_ending" || it.id == "game_exit" })
    }

    @Test fun aGameEndedBySignalIsNotSaidToHaveEndedByItself() {
        fun ended(status: Int) = report(session("20260101-000000-00$status", line(0, "session", "game start"), line(9, "session", "game ended: guest_exit_$status"))).findings.first { it.id == "game_exit" }.text
        assertEquals("The game was stopped from outside or crashed (signal 15)", ended(143))
        assertEquals("The game ended by itself: exit code 3", ended(3))
    }

    @Test fun aFrameGenerationEngineThatFailedOrWasRefusedIsNamedOnce() {
        val failed = "failed engine=\"WFG 72d145b\" reason=\"engine could not be created\""
        val dir = session(lines = arrayOf(
            line(0, "session", "game start"), line(1, "framegen", "refused engine=\"LSFG 3.1\" reason=missing_shaders"), line(2, "framegen", "on engine=\"ZeroFG 1.3.0\" multiplier=2"),
            line(3, "framegen", "off engine=\"ZeroFG 1.3.0\""), line(4, "framegen", failed), line(5, "framegen", failed), line(6, "app", failed),
        ))
        val found = report(dir).findings.filter { it.id.startsWith("framegen") }.map { it.id to it.text }
        assertEquals(listOf("framegen_off" to "Frame generation did not run: LSFG 3.1, missing shaders", "framegen_failed" to "Frame generation failed: WFG 72d145b, engine could not be created"), found)
    }

    @Test fun theCrashHandlersOwnWaitIsNotAStall() {
        val stall = line(2_000, "session", "Main thread stall, its stack every second is in crash_logs/stall_1.txt")
        fun ids(name: String, crashAt: Long) = report(session(name, *listOf(line(crashAt, "session", "app crash: java.lang.Error"), stall).sorted().toTypedArray())).findings.map { it.id }
        assertEquals(listOf("app_crash"), ids("20260101-000000-001", 100))
        assertEquals(listOf("app_crash", "stall"), ids("20260101-000000-002", 2_500))
    }

    /** The login of a real session (Dev 191 on an S26 Ultra), times in ms since the game started. */
    @Test fun aLoadingScreenIsNoFreezeAndNoStutter() {
        fun long(at: Long, ms: Int) = line(at, "frames", "long frame: $ms ms (usually 40), 0 garbage collections in the app since the one before", DebugLevel.WARN)
        fun frozen(at: Long) = line(at, "frames", "the picture hasn't changed for 10 s, though frames arrive", DebugLevel.WARN)
        val start = line(0, "session", "game start")
        val before = listOf(long(112_207, 128), long(113_244, 1037), long(114_677, 1392))
        val addon = line(122_225, "addon", "log: on, ForeverGo 0.5.1, game 1.60.1.71542 (16001), locale enUS")
        val world = listOf(long(124_582, 2450), frozen(125_591), long(139_709, 214), line(140_498, "addon", "state: world entered (login), zone nil, map 1414, instance none , difficulty 0"), long(140_704, 970), long(142_382, 799))
        val back = line(142_382, "frames", "the picture is back")
        val off = line(142_382, "addon", "state: loading screen off")
        val end = line(200_000, "session", "game ended: guest_exit_0")
        val login = listOf(start) + before + addon + world + back + off
        var n = 0
        fun found(lines: List<String>) = report(session("20260101-000000-%03d".format(n++), *lines.toTypedArray())).findings.map { it.text }

        assertEquals(emptyList<String>(), found(login + end))
        assertEquals("in the world", listOf("The picture froze while the game kept running", "The picture stuttered 5 times"), found(login + List(5) { long(155_282L + it, 162) } + frozen(170_000) + end))
        assertEquals("never ends", listOf("The picture froze while the game kept running", "The picture stuttered 7 times"), found(listOf(start) + before + addon + world + end))
        assertEquals("still frozen once loaded", listOf("The picture froze while the game kept running"), found(login - back + end))
        assertEquals("frozen before the addon started, slow phone", emptyList<String>(), found(listOf(start, frozen(115_000), addon, back, off, end)))

        val travel = listOf(line(150_000, "addon", "state: loading screen on"), frozen(161_000), line(170_000, "frames", "the picture is back"), line(170_000, "addon", "state: loading screen off"))
        assertEquals("a portal", emptyList<String>(), found(login + travel + end))
        assertEquals("frozen before the portal", listOf("The picture froze while the game kept running"), found(login + frozen(149_000) + travel + end))
    }

    /** The end of a real session (Dev 191 on an S26 Ultra), times in ms since the game started. */
    private val entered = listOf(line(0, "session", "game start"), line(79_387, "addon", "state: world entered (login), zone nil, map 1414, instance none , difficulty 0"))
    private val left = line(104_663, "addon", "state: world left")
    private val silent = line(108_455, "frames", "no frame from the game for 3886 ms", DebugLevel.WARN)
    private fun ended(at: Long, status: Int) = line(at, "session", "game ended: guest_exit_$status", DebugLevel.ERROR)
    private fun silence(name: String, lines: List<String>) = report(session(name, *lines.toTypedArray())).findings.any { it.text == "The game stopped drawing: no frame from the game for 3886 ms" }

    @Test fun aNormalQuitIsNoSilence() {
        val quit = entered + left + silent + ended(121_026, 0) + line(121_030, "session", "game ended: guest_terminated", DebugLevel.ERROR)
        assertEquals(emptyList<Finding>(), report(session(lines = quit.toTypedArray())).findings)
    }

    /** No world was entered, so there is no "world left". [silent]'s last frame came at 104,569 ms. */
    @Test fun aQuitFromTheLoginScreenIsNoSilence() {
        val start = line(0, "session", "game start")
        val ended = ended(121_026, 0)
        fun tap(at: Long) = line(at, "input", "finger 0 down at 2505,1328, 0 ms after the first")
        fun closed(at: Long, ms: Int, step: String = "FINISHED") = line(at, "app", "Closing the game: $step after $ms ms")
        var n = 0
        fun listed(vararg lines: String) = silence("20260101-000001-%03d".format(n++), listOf(start, silent) + lines)

        assertFalse("the game's own Quit button", listed(tap(104_000), ended))
        assertFalse("the app's exit", listed(ended, closed(121_071, 16_584)))

        assertTrue("closed by itself, nobody asked", listed(ended))
        assertTrue("the last tap was long before", listed(tap(90_000), ended))
        assertTrue("tapped on a frozen picture", listed(tap(107_000), ended))
        assertTrue("frozen, then closed with the app's exit", listed(tap(104_000), ended, closed(121_071, 8_000)))
        assertTrue("never ended", listed(tap(104_000)))
        assertTrue("killed by the app", listed(tap(104_000), line(134_000, "app", "Closing the game: KILL after 30000 ms"), line(134_010, "session", "game ended: quick_menu")))
        assertTrue("crashed or killed", listed(tap(104_000), ended(121_026, 137)))
        assertTrue("draws again too late", listed(tap(104_000), line(140_000, "frames", "frames again after 35431 ms"), ended(150_000, 0)))
    }

    /** A real session (Dev 197 on a Xiaomi 14T Pro): black first picture, logout to the character screen, quit there. Times in ms since the game started. */
    @Test fun aLogoutThenAQuitAndABlackFirstPictureAreNoFindings() {
        fun frames(at: Long, text: String) = line(at, "frames", text)
        val black = listOf(line(0, "session", "game start"), frames(29_253, "first frame, 1440x644, stride 1440"), frames(29_253, "the picture is black"))
        val world = line(85_163, "addon", "state: world entered (login), zone nil, map 1415, instance none , difficulty 0")
        val logout = listOf(line(674_561, "addon", "state: world left"), frames(677_500, "no frame from the game for 3244 ms"))
        fun again(at: Long) = frames(at, "frames again after ${at - 674_256} ms")
        val quit = listOf(frames(697_676, "no frame from the game for 2926 ms"), ended(712_990, 0))
        var n = 0
        fun found(lines: List<String>) = report(session("20260101-000002-%03d".format(n++), *lines.toTypedArray())).findings.map { it.id }

        val start = black + frames(30_260, "the picture is back") + world
        assertEquals(emptyList<String>(), found(start + logout + again(694_751) + quit))
        assertEquals("black for longer", listOf("black"), found(black + frames(36_000, "the picture is back") + world + logout + again(694_751) + quit))
        assertEquals("black again later", listOf("black"), found(start + frames(90_000, "the picture is black") + frames(91_000, "the picture is back") + logout + again(694_751) + quit))
        assertEquals("a hang in the world before", listOf("no_frames"), found(start + frames(300_000, "no frame from the game for 3000 ms") + frames(310_000, "frames again after 13000 ms") + logout + again(694_751) + quit))
        assertEquals("a hang on the character screen", listOf("no_frames"), found(start + logout + again(694_751) + frames(697_676, "no frame from the game for 2926 ms") + ended(740_000, 0)))
        assertEquals("killed there", listOf("game_exit", "no_frames"), found(start + logout + again(694_751) + frames(697_676, "no frame from the game for 2926 ms") + ended(712_990, 137)))
        assertEquals("away for too long", listOf("no_frames"), found(start + logout + again(706_000) + frames(709_000, "no frame from the game for 2926 ms") + ended(720_000, 0)))
    }

    /** A real session (Dev 199 on an S26 Ultra): logout, the character screen's first picture black for a second, quit there. Times in ms since the game started. */
    @Test fun aBlackFirstPictureOnTheCharacterScreenIsNoFinding() {
        fun frames(at: Long, text: String) = line(at, "frames", text)
        val world = listOf(line(0, "session", "game start"), frames(14_074, "first frame, 1472x652, stride 1472"), line(64_541, "addon", "state: world entered (login), zone nil, map 1414, instance none , difficulty 0"))
        val logout = listOf(line(219_218, "addon", "state: world left"), frames(222_751, "no frame from the game for 3680 ms"), frames(227_587, "frames again after 8516 ms"))
        val quit = listOf(frames(261_025, "no frame from the game for 2646 ms"), ended(269_546, 0), line(269_732, "app", "Closing the game: FINISHED after 11326 ms"))
        var n = 0
        fun found(vararg lines: String) = report(session("20260101-000004-%03d".format(n++), *(world + logout + lines + quit).sorted().toTypedArray())).findings.map { it.id }

        assertEquals(emptyList<String>(), found(frames(227_587, "the picture is black"), frames(228_600, "the picture is back")))
        assertEquals("black for longer", listOf("black"), found(frames(227_587, "the picture is black"), frames(234_000, "the picture is back")))
        assertEquals("black later on the character screen", listOf("black"), found(frames(240_000, "the picture is black"), frames(241_000, "the picture is back")))
        assertEquals("black in the world", listOf("black"), found(frames(150_000, "the picture is black"), frames(151_000, "the picture is back")))
    }

    /** A real session (Dev 199 on an S26 Ultra): logout, Back on the character screen to the login screen, quit there. Times in ms since the game started. */
    @Test fun theWayFromTheCharacterScreenToTheLoginScreenIsNoFinding() {
        fun frames(at: Long, text: String) = line(at, "frames", text)
        fun tap(at: Long) = line(at, "input", "finger 0 down at 509,1367, 0 ms after the first")
        val logout = listOf(line(0, "session", "game start"), frames(20, "first frame, 1472x652, stride 1472"), line(1_386_422, "addon", "state: world left"),
            frames(1_390_391, "no frame from the game for 3400 ms"), frames(1_396_201, "frames again after 9210 ms"), frames(1_396_201, "the picture is black"), frames(1_397_217, "the picture is back"))
        val stop = frames(1_410_627, "no frame from the game for 2693 ms")
        fun quit(at: Long) = listOf(tap(at), frames(at + 3_855, "no frame from the game for 3797 ms"), ended(at + 6_351, 0))
        var n = 0
        fun found(vararg lines: String, quitAt: Long = 1_424_967) = report(session("20260101-000005-%03d".format(n++), *(logout + lines + quit(quitAt)).sorted().toTypedArray())).findings.map { it.id }

        assertEquals(emptyList<String>(), found(tap(1_407_887), stop, frames(1_413_362, "frames again after 5428 ms")))
        assertEquals("nobody pressed", listOf("no_frames"), found(stop, frames(1_413_362, "frames again after 5428 ms")))
        assertEquals("pressed on a picture that had stopped", listOf("no_frames"), found(tap(1_410_000), stop, frames(1_413_362, "frames again after 5428 ms")))
        assertEquals("back too late", listOf("no_frames"), found(tap(1_407_887), stop, frames(1_450_000, "frames again after 42066 ms"), quitAt = 1_460_000))
    }

    /** Dev 203 on an S26 Ultra, lines from its report: no world this time, Back on the character screen to the login screen, quit there. */
    @Test fun theCharacterScreenToTheLoginScreenWithoutAWorldIsNoFinding() {
        val start = real("07:48:27.553 +13.005 session I game start", "07:48:41.817 +27.270 frames I first frame, 1472x652, stride 1472")
        val back = real(
            "07:49:07.243 +52.696 input I finger 0 down at 507,1368, 0 ms after the first",
            "07:49:07.245 +52.697 input I finger 0 up at 507,1368, 0 ms after the first",
            "07:49:07.245 +52.698 input I LEFT down",
            "07:49:07.282 +52.735 input I LEFT up",
        )
        val stop = real("07:49:10.396 +55.848 frames W no frame from the game for 3122 ms")
        val again = real("07:49:11.991 +57.444 frames W long frame: 4718 ms (usually 29), 0 garbage collections in the app since the one before", "07:49:11.991 +57.444 frames I frames again after 4718 ms")
        val quit = real(
            "07:49:25.236 +70.688 input I finger 0 down at 2571,1295, 0 ms after the first",
            "07:49:25.237 +70.689 input I finger 0 up at 2571,1295, 0 ms after the first",
            "07:49:25.237 +70.689 input I LEFT down",
            "07:49:25.275 +70.728 input I LEFT up",
            "07:49:28.617 +74.070 frames W no frame from the game for 3339 ms",
            "07:49:30.239 +75.692 session E game ended: guest_exit_0",
            "07:49:30.242 +75.695 session E game ended: guest_terminated",
        )
        var n = 0
        fun found(vararg parts: List<String>) = report(session("20260101-000006-%03d".format(n++), *parts.flatMap { it }.sorted().toTypedArray())).findings.map { it.id }

        assertEquals(emptyList<String>(), found(start, back, stop, again, quit))
        assertEquals("nobody pressed", listOf("no_frames"), found(start, stop, again, quit))
        assertEquals("back too late", listOf("no_frames"), found(start, back, stop, real("07:49:42.000 +87.452 frames I frames again after 34726 ms", "07:49:50.000 +95.452 session E game ended: guest_exit_0")))
        val hang = real("07:49:20.000 +65.452 frames W no frame from the game for 3000 ms", "07:49:22.548 +68.000 frames I frames again after 5548 ms")
        assertEquals("a hang on the login screen after it", listOf("no_frames"), found(start, back, stop, again, hang, quit))
        assertEquals("a hang in the world", listOf("no_frames"), found(start, real("07:49:00.000 +45.452 addon I state: world entered (login), zone nil, map 1415, instance none , difficulty 0"), back, stop, again, quit))
    }

    /** Dev 203 on an S26 Ultra, lines from its report: Log Out from the game menu to the character screen, the report made there. */
    @Test fun aLogOutIsNoSilenceInAReportMadeRightAfter() {
        val world = real(
            "07:50:01.380 +0.002 session I game start",
            "07:50:15.589 +14.211 frames I first frame, 1472x652, stride 1472",
            "07:51:17.791 +76.413 addon I state: world entered (login), zone nil, map 1415, instance none , difficulty 0",
            "07:51:20.841 +79.462 frames I the picture is back",
            "07:51:20.840 +79.462 addon I state: loading screen off",
            "07:58:29.257 +507.879 input I LEFT down",
            "07:58:29.296 +507.918 input I LEFT up",
            "07:58:29.327 +507.949 addon I input: LeftButton down on GameMenuFrame.685576e0",
        )
        val left = real("07:58:49.000 +527.621 addon I state: world left")
        val stop = real("07:58:52.062 +530.684 frames W no frame from the game for 2244 ms")
        val back = real(
            "07:58:57.810 +536.432 frames W long frame: 7992 ms (usually 28), 0 garbage collections in the app since the one before",
            "07:58:57.810 +536.432 frames I frames again after 7992 ms",
            "07:58:57.810 +536.432 frames W the picture is black",
            "07:58:58.169 +536.791 frames W long frame: 162 ms (usually 27), 0 garbage collections in the app since the one before",
            "07:58:58.845 +537.467 frames I the picture is back",
        )
        var n = 0
        fun found(vararg parts: List<String>) = report(session("20260101-000007-%03d".format(n++), *parts.flatMap { it }.sorted().toTypedArray()), running = true).findings.map { it.id }

        assertEquals(emptyList<String>(), found(world, left, stop, back))
        assertEquals("never back", listOf("no_frames"), found(world, left, stop, real("07:59:21.000 +559.622 phone I cpu 53% of one core")))
        assertEquals("back too late", listOf("no_frames"), found(world, left, stop, real("07:59:25.000 +563.622 frames I frames again after 35804 ms")))
        assertEquals("stopped before the world was left", listOf("no_frames"), found(world, real("07:58:40.000 +518.622 frames W no frame from the game for 3000 ms"), left, stop, back))
        assertEquals("a hang on the character screen after it", listOf("no_frames"), found(world, left, stop, back, real("07:59:10.000 +548.622 frames W no frame from the game for 3000 ms")))
    }

    /** Dev 205 on an S26 Ultra, lines from its report: made 6 s after Log Out, before the character screen's first picture. */
    @Test fun aLogOutIsNoSilenceInAReportMadeBeforeThePictureIsBack() {
        val world = real(
            "21:13:27.006 +0.001 session I game start",
            "21:13:43.125 +16.120 frames I first frame, 1472x652, stride 1472",
            "21:14:21.198 +54.193 addon I state: world entered (login), zone nil, map 1415, instance none , difficulty 0",
            "21:14:23.391 +56.386 addon I state: loading screen off",
            "21:14:23.524 +56.519 frames I the picture is back",
            "21:16:38.475 +191.470 input I finger 0 down at 1560,894, 0 ms after the first",
            "21:16:38.510 +191.505 addon I input: LeftButton down on GameMenuFrame.ac848660",
        )
        val left = real("21:16:59.000 +211.995 addon I state: world left")
        val stop = real("21:16:59.941 +212.936 frames I game 19.0 FPS, frame times p50 28 p95 34 p99 35 max 39 ms, on screen 38.1 FPS", "21:17:01.948 +214.943 frames W no frame from the game for 2975 ms")
        val reported = real(
            "21:17:03.792 +216.787 process I EXIT status=0 (0x0) pid=703 ppid=1 pgrp=703 name=(WowVoiceProxy.e) cmd=[wine ./Utils/WowVoiceProxy.exe]",
            "21:17:05.955 +218.950 phone I cpu 68% of one core (Wow-arm64.exe 58%, linker64 7%, reverytouch.dev 1%, linker64 1%), clocks 1113/1862, gpu 0 % 222 MHz, pages from storage 3758",
        )
        val black = real("21:17:07.317 +220.312 frames I frames again after 8344 ms", "21:17:07.317 +220.312 frames W the picture is black")
        val back = real("21:17:08.318 +221.313 frames I the picture is back")
        fun later(since: String) = real("21:17:30.000 +$since phone I cpu 53% of one core")
        var n = 0
        fun found(vararg parts: List<String>, running: Boolean = true) = report(session("20260101-000009-%03d".format(n++), *parts.flatMap { it }.sorted().toTypedArray()), running = running).findings.map { it.id }

        assertEquals("the gap is open", emptyList<String>(), found(world, left, stop, reported))
        assertEquals("the first picture is still black", emptyList<String>(), found(world, left, stop, reported, black))
        assertEquals("the character screen is there", emptyList<String>(), found(world, left, stop, reported, black, back))

        assertEquals("frozen in the world, no logout", listOf("no_frames"), found(world.filter { "down" !in it }, stop, reported))
        assertEquals("open for over 30 s", listOf("no_frames"), found(world, left, stop, reported, later("242.500")))
        assertEquals("black for longer", listOf("black"), found(world, left, stop, reported, black, later("226.000")))
        assertEquals("the game was killed in the gap", listOf("no_frames"), found(world, left, stop, reported, real("21:17:06.500 +219.495 session E game ended: guest_exit_137")))
        assertEquals("the app is gone, no ending", listOf("no_ending", "no_frames"), found(world, left, stop, reported, running = false))
    }

    /** Dev 206 on an S26 Ultra, lines from its report: made 4 s into the gap, before the game had saved the addon's "world left". */
    @Test fun aLogOutIsNoSilenceInAReportMadeBeforeTheGameSaved() {
        val world = real(
            "21:52:55.166 +5.563 session I game start",
            "21:57:14.267 +264.664 frames I the picture is back",
            "21:57:11.799 +262.196 addon I state: world entered (login), zone nil, map 1414, instance none , difficulty 0",
            "21:57:13.552 +263.949 addon I state: loading screen off",
        )
        val press = real(
            "21:57:43.373 +293.770 input I finger 0 down at 1560,894, 0 ms after the first",
            "21:57:43.374 +293.771 input I LEFT down",
            "21:57:43.413 +293.810 input I LEFT up",
            "21:57:43.419 +293.816 addon I input: LeftButton down on GameMenuFrame.a2dc8b80",
            "21:57:43.447 +293.844 addon I input: LeftButton up on nothing",
        )
        val stop = real("21:58:05.640 +316.037 logcat I 24569 24569 I FGo     : beacon gone", "21:58:06.425 +316.822 frames W no frame from the game for 2478 ms")
        var n = 0
        fun found(vararg parts: List<String>, running: Boolean = true) = report(session("20260101-000010-%03d".format(n++), *parts.flatMap { it }.sorted().toTypedArray()), running = running).findings.map { it.id }

        assertEquals(emptyList<String>(), found(world, press, stop))
        assertEquals("nobody opened the menu", listOf("no_frames"), found(world, stop))
        assertEquals("played on after the menu", listOf("no_frames"), found(world, press, real("21:57:50.000 +300.397 input I finger 0 down at 500,1200, 0 ms after the first"), stop))
        assertEquals("the menu was long before", listOf("no_frames"), found(world, press, real("21:58:20.000 +330.397 frames W no frame from the game for 2478 ms")))
        assertEquals("open for over 30 s", listOf("no_frames"), found(world, press, stop, real("21:58:36.000 +346.397 phone I cpu 53% of one core")))
        assertEquals("back in the world: a freeze", listOf("no_frames"), found(world, press, stop, real("21:58:10.846 +321.243 frames I frames again after 6899 ms")))
    }

    /** Dev 203 on an S26 Ultra, lines from its report: Exit Game in the world; the character screen stays black until the game ends. */
    @Test fun exitGameFromTheWorldIsNoBlackPicture() {
        val world = real(
            "07:50:01.380 +0.002 session I game start",
            "07:50:15.589 +14.211 frames I first frame, 1472x652, stride 1472",
            "08:00:13.806 +612.428 addon I state: world entered (login), zone nil, map 1414, instance none , difficulty 0",
            "08:00:16.284 +614.906 addon I state: loading screen off",
            "08:00:16.558 +615.179 frames I the picture is back",
            "08:04:34.863 +873.485 input I LEFT down",
            "08:04:34.902 +873.524 input I LEFT up",
            "08:04:34.917 +873.538 addon I input: LeftButton down on GameMenuFrame.bb599f60",
            "08:04:55.000 +893.621 addon I state: world left",
            "08:04:57.915 +896.536 frames W no frame from the game for 2597 ms",
            "08:05:03.206 +901.828 frames W long frame: 7889 ms (usually 29), 0 garbage collections in the app since the one before",
            "08:05:03.206 +901.828 frames I frames again after 7889 ms",
            "08:05:03.206 +901.828 frames W the picture is black",
        )
        val quit = real(
            "08:05:05.975 +904.597 frames W no frame from the game for 2769 ms",
            "08:05:09.306 +907.927 process I EXIT status=0 (0x0) pid=18555 ppid=1 pgrp=18555 name=(Wow-arm64.exe) cmd=[wine G:\\_forever_\\Wow-arm64.exe -launcherlogin -uid wowf -d3d11]",
            "08:05:10.336 +908.958 session E game ended: guest_exit_0",
            "08:05:10.339 +908.961 session E game ended: guest_terminated",
        )
        var n = 0
        fun found(vararg parts: List<String>) = report(session("20260101-000008-%03d".format(n++), *parts.flatMap { it }.sorted().toTypedArray())).findings.map { it.id }

        assertEquals(emptyList<String>(), found(world, quit))
        assertEquals("black for longer, then quit", listOf("black", "no_frames"), found(world, real("08:05:26.000 +924.622 frames W no frame from the game for 2769 ms", "08:05:30.000 +928.622 session E game ended: guest_exit_0")))
        assertEquals("killed while black", listOf("game_exit", "black", "no_frames"), found(world, real("08:05:05.975 +904.597 frames W no frame from the game for 2769 ms", "08:05:10.336 +908.958 session E game ended: guest_exit_137")))
        assertEquals("black, then the picture is back late", listOf("black"), found(world, real("08:05:10.000 +908.622 frames I the picture is back", "08:05:30.000 +928.622 session E game ended: guest_exit_0")))
    }

    /** Left the world at 20 s, the character screen drew from 24 s and stopped at 90 s, the app was asked to close at 105 s. */
    @Test fun aHangOnTheCharacterScreenIsListedThoughThePlayerThenQuit() {
        fun frames(at: Long, text: String) = line(at, "frames", text)
        val logout = listOf(line(0, "session", "game start"), line(5_000, "addon", "state: world entered (login), zone nil, map 1, instance none , difficulty 0"),
            line(20_000, "addon", "state: world left"), frames(23_000, "no frame from the game for 3000 ms"), frames(24_000, "frames again after 4000 ms"))
        var n = 0
        fun found(lines: List<String>) = report(session("20260101-000003-%03d".format(n++), *lines.toTypedArray())).findings
        fun closed(at: Long, ms: Int) = line(at, "app", "Closing the game: FINISHED after $ms ms")

        val hang = found(logout + frames(93_000, "no frame from the game for 3000 ms") + closed(115_000, 10_000) + ended(115_010, 0))
        assertEquals("the hang, not the logout", listOf(Finding("no_frames", "The game stopped drawing: no frame from the game for 3000 ms", WALL + 93_000)), hang)
        assertEquals("asked to close as the picture stopped", emptyList<Finding>(), found(logout + frames(93_000, "no frame from the game for 3000 ms") + closed(105_000, 15_500) + ended(105_010, 0)))
        assertEquals("the game's Exit button as the picture stopped", emptyList<Finding>(), found(logout + line(89_900, "input", "A down, goes to game") + frames(93_000, "no frame from the game for 3000 ms") + ended(105_000, 0)))
        assertEquals("pressed on a picture that had stopped", listOf("no_frames"), found(logout + line(92_000, "input", "A down, goes to game") + frames(93_000, "no frame from the game for 3000 ms") + ended(105_000, 0)).map { it.id })
        assertEquals("the app's exit in the world: logout, then quit", emptyList<Finding>(), found(logout + frames(27_000, "no frame from the game for 3000 ms") + closed(40_000, 30_000) + ended(40_010, 0)))
    }

    @Test fun aHangIsStillListed() {
        assertTrue("in the world, then closed", silence("20260101-000000-001", entered + silent + ended(121_026, 0)))
        assertTrue("the world is left after the silence began", silence("20260101-000000-002", entered + silent + line(112_000, "addon", "state: world left") + ended(121_026, 0)))
        assertTrue("while quitting, never ended", silence("20260101-000000-003", entered + left + silent))
        assertTrue("while quitting, ended late", silence("20260101-000000-004", entered + left + silent + ended(160_000, 0)))
        assertTrue("crashed or killed", silence("20260101-000000-005", entered + left + silent + ended(121_026, 137)))
        assertTrue("told to stop", silence("20260101-000000-006", entered + left + silent + line(110_000, "process", "SIGNAL got SIGINT(2) si_code=0 (SI_USER, kill) si_pid=1 si_uid=0 sender: pid=1 receiver: pid=9") + ended(121_026, 0)))
        assertTrue("draws again too late", silence("20260101-000000-007", entered + left + silent + line(140_000, "frames", "frames again after 35431 ms") + ended(150_000, 0)))
    }

    @Test fun aCrashDumpNamesTheProgramAndThePlace() {
        val dir = session(lines = arrayOf(line(0, "session", "game start")))
        File(dir, "logcat.log").writeText(
            line(5, "logcat", "9 9 F DEBUG   : pid: 7, ppid: 1, tid: 7, name: Thread-1  >>> /data/wine/WoW.exe <<<") + line(5, "logcat", "9 9 F DEBUG   : backtrace:") +
                line(5, "logcat", "9 9 F DEBUG   :       #00 pc 00000000000e1508  /data/lib/libvulkan_wrapper.so (wrapper_QueuePresentKHR+8) (BuildId: 2b45)") +
                line(5, "logcat", "9 9 F DEBUG   :       #01 pc 0000000000016994  /system/lib64/libutils.so (other(int)+252)"),
        )
        assertEquals("Crash of WoW.exe in libvulkan_wrapper.so wrapper_QueuePresentKHR", report(dir).findings.first { it.id == "native_crash" }.text)
    }

    /** Errors as Beta 4.3 wrote them, with the addon's own text, and as now: only the places and the runtime's message. */
    @Test fun addonErrorsKeepThePlaceAndLeaveTheTextOut() {
        val clean = "lua: error: [Other 1.2.3] Other/x.lua:3: attempt to index a nil value < Other/x.lua:7: in function 'Fail' < [string]:1: in main chunk < [C]: in function 'pcall'"
        val dir = session(lines = arrayOf(
            line(0, "session", "game start"),
            line(1, "addon", "lua: error: [Other] Other/x.lua:7: Other/y.lua:2: $CHAT < [string \"Whisper('Zandrel', 'hi')\"]:1: in main chunk < at the inn < [C]: ?", DebugLevel.ERROR),
            line(2, "addon", "lua: error again, 100 times: Other/x.lua:7: $CHAT", DebugLevel.WARN),
            line(3, "addon", clean, DebugLevel.ERROR),
            line(4, "addon", "blocked: Other UseAction() (blocked), last button Bank, 0.1 s before < [string \"/w Zandrel hi\"]:1: in main chunk < Other/x.lua:7: in function 'Fail'", DebugLevel.ERROR),
        ))
        val saved = listOf(WALL + 3 to DebugLine(DebugTime(0, WALL + 3), "addon", 'E', "lua: error: [Other] [string \"SendChatMessage('$CHAT')\"]:1: $CHAT"))
        val report = report(dir, saved = saved)
        val texts = report.lines.filter { it.part == "addon" }.map { it.text }
        assertEquals(listOf(
            "lua: error: [Other] Other/x.lua:7: Other/y.lua:2: (text left out) < [string]:1: in main chunk < [C]: ?",
            "lua: error again, 100 times: Other/x.lua:7: (text left out)",
            clean,
            "lua: error: [Other] [string]:1: (text left out)",
            "blocked: Other UseAction() (blocked), last button Bank, 0.1 s before < [string]:1: in main chunk < Other/x.lua:7: in function 'Fail'",
        ), texts)
        assertEquals(listOf("Lua error in Other: Other/x.lua:7: Other/y.lua:2: (text left out)", "Lua error in Other 1.2.3: Other/x.lua:3: attempt to index a nil value", "Lua error in Other: [string]:1: (text left out)"),
            report.findings.filter { it.id == "lua_error" }.map { it.text.substringBefore(" < ") })
    }

    @Test fun plantedSecretsAreInNoFile() {
        val game = File(context.cacheDir, "secret_test/_forever_").apply { parentFile?.deleteRecursively() }
        fun gameFile(name: String, text: String) = File(game, name).apply { parentFile?.mkdirs() }.writeText(text)
        val secrets = listOf(
            "player@example.com", "Elmer#12345", "203.0.113.7", "02:00:5e:10:00:ff", "2001:db8::7", "s3cretPass", "Samplechar", "Sample Realm", "126809765",
            "HomeNet", "R5CT1234567", "abcdef0123456789", "US-tok3n",
        )
        val planted = "mail player@example.com tag Elmer#12345 at 203.0.113.7 02:00:5e:10:00:ff 2001:db8::7 login s3cretPass as Samplechar on Sample Realm, folder 126809765#1, " +
            "SSID: \"HomeNet\", serialno=R5CT1234567, cookie=abcdef0123456789, token: US-tok3n"
        gameFile("WTF/Account/126809765#1/Sample Realm/Samplechar/AddOns.txt", "")
        gameFile("WTF/Account/126809765#1/SavedVariables/ForeverGo.lua", "ForeverGoDebug = {\n\"~${WALL / 1000 + 1} 1000\",\n\"1100 test I $SAVED_PLANT\",\n}\n")
        gameFile("Logs/Client.log", planted)
        gameFile("Logs/General.log", "12/21 06:06:30.078  [E][Lua] Lua Error: [string \"error(\"Zandrel whispers\")\"]:1: Zandrel whispers\r\n[C]: in function 'RunScript'\r\n[string \"/w Zandrel hi\"]:1: in main chunk\r\n")
        gameFile("Logs/WoWChatLog.txt", "Friend says: hello")
        gameFile("Logs/WoWCombatLog.txt", "Friend hits")
        gameFile("Logs/$CHAT.txt", CHAT)
        gameFile("Logs/Zandrel.log", CHAT)
        gameFile("Errors/$CHAT.txt", "crash")
        val error = line(3_000, "addon", "lua: error: [Other] Other/x.lua:7: $CHAT < [string \"/w Zandrel hi\"]:1: in main chunk", DebugLevel.ERROR)
        val dir = session(lines = arrayOf(line(0, "app", planted), line(2_000, "addon", planted), error))
        File(dir, "logcat.log").writeText(line(1, "logcat", "10 10 E AndroidRuntime: $planted"))
        File(dir, "wine.log").writeText(line(1, "wine", "err: $planted"))
        File(dir, "signals.log").writeText("${WALL + 5} EXIT $planted\n")
        File(dir, "vulkan_phone.json").writeText(planted)
        File(dir, "marks/1").mkdirs()
        File(dir, "marks/1/state.txt").writeText(planted)
        File(dir, "marks/1/picture.jpg").writeBytes(byteArrayOf(1, 2, 3))

        val files = ZipFile(DebugReport.build(context, listOf("Note: $planted"), game, listOf("s3cretPass"))).use { zip ->
            zip.entries().toList().associate { it.name to zip.getInputStream(it).readBytes() }
        }
        for ((name, bytes) in files) for (secret in secrets + listOf("Friend", "Zandrel", "whispers", "the inn", "abc123secret")) {
            assertFalse("$secret in $name", String(bytes).contains(secret, ignoreCase = true))
            assertFalse("$secret in the name $name", name.contains(secret, ignoreCase = true))
        }
        for (name in listOf("summary.txt", "summary.json", "timeline.log", "wine.log", "logcat.log", "vulkan_phone.json", "marks/1/state.txt", "parts/addon.log", "game/Logs/Client.log", "game/Errors/1.txt")) assertTrue("$name in ${files.keys}", name in files)
        assertEquals("no pictures, only the logs we know", emptyList<String>(), files.keys.filter { it.endsWith(".jpg") || it.startsWith("game/Logs/") && it !in setOf("game/Logs/Client.log", "game/Logs/General.log") })
        assertEquals("12/21 06:06:30.078  [E][Lua] Lua Error: [string]:1: (text left out)\r\n[C]: in function 'RunScript'\r\n[string]:1: in main chunk\r\n", String(files.getValue("game/Logs/General.log")))
        assertTrue(String(files.getValue("timeline.log")).contains("[battletag]"))
        val json = JSONObject(String(files.getValue("summary.json")))
        assertEquals(1, json.getInt("version"))
        assertEquals(dir.name, json.getJSONObject("session").getString("id"))
        game.parentFile?.deleteRecursively()
    }

    @Test fun aBigReportDropsTheLeastUsefulFirstAndSaysSo() {
        val random = Random(1)
        // About 1 MB that packs to no less than half of it.
        fun noise() = String(CharArray(333_333) { (0x4E00 + random.nextInt(20_000)).toChar() })
        val game = File(context.cacheDir, "big_test/_forever_").apply { parentFile?.deleteRecursively() }
        for (name in listOf("Client.log", "$CHAT.txt")) File(game, "Logs/$name").apply { parentFile?.mkdirs() }.writeText(noise())
        val new = session("20260102-000000-000", line(0, "session", "game start"))
        val old = session("20260101-000000-000", line(0, "session", "game start"))
        for ((dir, marks) in listOf(new to 20, old to 2)) for (n in 1..marks) File(dir, "marks/$n").apply { mkdirs() }.let { File(it, "state.txt").writeText(noise()) }
        val zip = DebugReport.build(context, emptyList(), game, emptyList())
        assertTrue("${zip.length()}", zip.length() <= DebugReport.MAX_ZIP_BYTES)
        ZipFile(zip).use { z ->
            val names = z.entries().toList().map { it.name }
            val summary = z.getInputStream(z.getEntry("summary.txt")).reader().readText()
            assertTrue("the last game's marks go last", names.any { it.startsWith("marks/") })
            assertTrue(names.none { it.startsWith("sessions/") && it.contains("marks/") })
            assertTrue(summary, "Left out to stay under" in summary && "game/Logs/Client.log" in summary && "sessions/20260101-000000-000/marks/1/state.txt" in summary)
            assertFalse(summary, summary.contains("Zandrel"))
        }
        game.parentFile?.deleteRecursively()
    }

    private companion object {
        const val WALL = 1_700_000_000_000
        const val SAVED_PLANT = "Samplechar from 203.0.113.7"
        const val CHAT = "Zandrel whispers meet at the inn abc123secret"
    }
}
