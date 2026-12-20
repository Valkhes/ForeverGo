package app.gamenative.wow.debug

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DebugTimelineTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "timeline_test")

    @Before fun clean() {
        root.deleteRecursively()
        DebugSessions.root(context).deleteRecursively()
    }

    @After fun off() = DebugLog.setEnabled(context, false)

    private fun timeline(dir: File) = SessionFiles.read(dir, DebugStream.TIMELINE)

    private fun newPart(level: DebugLevel = DebugLevel.INFO, lines: Int = 60) = DebugPart("test", level, lines)

    @Test fun offBuildsNoTextAndWritesNothing() {
        DebugLog.setEnabled(context, false)
        var built = false
        newPart().log { built = true; "text" }
        newPart().error { built = true; "text" }
        DebugTimeline.wine("err: something")
        SignalLog.log("sent")
        assertFalse("no text is built", built)
        assertNull(SignalLog.start())
        DebugSessions.gameStarts(context)
        assertFalse("no folder", DebugSessions.any(context))
    }

    @Test fun switchStartsASessionAndStopsIt() {
        DebugLog.setEnabled(context, true)
        val dir = DebugTimeline.session!!
        newPart().log { "while on" }
        DebugTimeline.flushNow()
        assertTrue(timeline(dir).any { it.text == "while on" && it.part == "test" && it.level == 'I' })
        DebugLog.setEnabled(context, false)
        assertFalse(DebugTimeline.on)
        newPart().error { "after" }
        assertTrue(timeline(dir).none { it.text == "after" })
    }

    @Test fun aLevelBelowThePartsIsLeftOut() {
        DebugTimeline.start(root) { { it } }
        newPart(DebugLevel.WARN).log { "info" }
        newPart(DebugLevel.WARN).warn { "warning" }
        DebugTimeline.flushNow()
        assertEquals(listOf("warning"), timeline(root).map { it.text })
    }

    @Test fun aNoisyPartIsLimitedAndCountedButItsErrorsStay() {
        DebugTimeline.start(root) { { it } }
        val noisy = newPart(lines = 5)
        repeat(50) { i -> noisy.log { "line $i" } }
        noisy.error { "the error" }
        DebugTimeline.flushNow()
        val texts = timeline(root).map { it.text }
        assertTrue("the error" in texts)
        val written = texts.count { it.startsWith("line ") }
        // The test can cross a second, which starts a new allowance.
        assertTrue("$written lines", written in 5..15)
        assertEquals(50 - written, texts.filter { "lines left out" in it }.sumOf { it.substringBefore(' ').toInt() })
    }

    @Test fun theSameLineOverAndOverIsWrittenOnceAndCounted() {
        DebugTimeline.start(root) { { it } }
        val part = newPart()
        repeat(10) { part.log { "import failed" } }
        part.log { "another" }
        DebugTimeline.flushNow()
        assertEquals(listOf("import failed", "the same line 9 more times", "another"), timeline(root).map { it.text })
    }

    @Test fun everyLineIsCleanedBeforeItIsWritten() {
        DebugTimeline.start(root) { Redactor(listOf("s3cretPass"), listOf("Elmer"))::clean }
        newPart().log { "Elmer signed in as a@example.com with s3cretPass" }
        DebugTimeline.flushNow()
        val disk = root.walkTopDown().filter { it.isFile }.joinToString { it.readText() }
        assertTrue(disk, "[name] signed in as [email] with [redacted]" in disk)
    }

    @Test fun textOfManyLinesComesBackWhole() {
        val line = DebugLine.of(DebugTime(5, 10), "app", DebugLevel.ERROR, "first\nsecond\r\nthird\n")
        assertEquals("5 10 app E first\n\tsecond\n\tthird\n", line)
        val (read) = DebugLine.parseAll("cut of\n$line")
        assertEquals(DebugTime(5, 10), read.time)
        assertEquals("first\n\tsecond\n\tthird", read.text)
    }

    @Test fun filesKeepTheStartAndTheEnd() {
        val files = SessionFiles(root, pieceBytes = 1_000)
        repeat(500) { files.add(DebugStream.TIMELINE, DebugLine.of(DebugTime(it.toLong(), it.toLong()), "t", DebugLevel.INFO, "line $it")); files.flush(false) }
        files.close()
        val times = timeline(root).map { it.time.boot }
        assertEquals(0L, times.first())
        assertEquals(499L, times.last())
        assertEquals(times.sorted(), times)
        assertTrue(DebugSessions.size(root) < 3_500)
    }

    private fun session(name: String, game: Boolean, bytes: Int = 10) = File(root, name).apply {
        mkdirs()
        File(this, "session.json").writeText(JSONObject().put("v", 1).put("boot", 1_000L).put("wall", 1_700_000_000_000L).put("pid", 7).put("app", "9.9 (1)").toString())
        File(this, "timeline.log").writeText("x".repeat(bytes))
        if (game) File(this, "game").createNewFile()
    }

    @Test fun oldSessionsGoAndGamesStayLonger() {
        val games = (1..5).map { session("2026010$it-000000-000", game = true) }
        val others = (1..5).map { session("2026020$it-000000-000", game = false) }
        File(root, "broken").mkdirs()
        DebugSessions.prune(root, keep = others.last())
        // The one being written takes a game's place: it may become one.
        assertEquals((games.takeLast(2) + others.takeLast(3)).map { it.name }.toSet(), root.list().orEmpty().toSet())
    }

    @Test fun theStorageLimitGivesUpTheOldestButNotTheCurrent() {
        val (old, middle, current) = (1..3).map { session("2026010$it-000000-000", game = true, bytes = 1_000) }
        DebugSessions.prune(root, keep = current, maxBytes = 2_500)
        assertFalse(old.exists())
        assertTrue(middle.exists())
        DebugSessions.prune(root, keep = current, maxBytes = 10)
        assertEquals(listOf(current.name), root.list().orEmpty().toList())
    }

    @Test fun aSecondGameGetsItsOwnSession() {
        DebugLog.setEnabled(context, true)
        DebugSessions.gameStarts(context)
        val first = DebugTimeline.session
        Thread.sleep(5)
        DebugSessions.gameStarts(context)
        assertNotNull(DebugTimeline.session)
        assertFalse(first == DebugTimeline.session)
        assertEquals(2, DebugSessions.list(DebugSessions.root(context)).count { it.game })
    }
}
