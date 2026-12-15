package app.gamenative.wow.debug

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeviceTestReportTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val launch =
        "12-15 10:00, 9.9.9 (1), Wrapper, Automatic > Turnip-Sample-Driver > Mesa Turnip 26.99.99, DXVK 2.4.1-wow-aarch64-test, " +
            "1424x648, options none, frame generation off, 41 FPS average, 10 min, Wine status 0"

    private fun report(launches: Int = 5, names: List<String> = emptyList()) = DeviceTestReport(
        device = "Sample Phone 1, Chip 2, Adreno (TM) 740, 11.8 GB RAM, Android 16",
        versions = "9.9.9 (1), WoW Forever 1.2.3.45678",
        controls = "controls auto, controller not connected",
        graphics = "AUTO (Wrapper), Automatic (Turnip-Sample-Driver), options none",
        display = "720p, frame generation off",
        launches = (1..launches).map { "$it) $launch" },
        redactor = Redactor(emptyList(), names),
    )

    @Test
    fun fitsADiscordMessageWithLongNotesAndFiveLaunches() {
        val text = report().forDiscord("Partly", "Hot", "n".repeat(DeviceTestReport.NOTES_LIMIT))
        assertTrue("${text.length}", text.length < 2000)
        assertTrue("the notes are whole", text.contains("n".repeat(DeviceTestReport.NOTES_LIMIT)))
        assertTrue("the newest launch is first", text.contains("- 1) "))
        assertTrue("what was cut is named", text.contains("- older launches left out"))
        assertTrue(text.endsWith("Heat — Hot"))
        assertTrue("with short notes all five fit", report().forDiscord("Works", "Cool", "Fine").contains("- 5) "))
        assertTrue(report(launches = 0).forDiscord(null, null, "x".repeat(5000)).length < 2000)
    }

    @Test
    fun followsTheTemplatesOrder() {
        val labels = listOf(
            "Result —", "Phone, chip or GPU, Android —", "ForeverGo version, game build", "Touch or controller", "Wrapper and driver",
            "Resolution and frame generation", "What went well or wrong", "Launches", "Heat",
        )
        val text = report().forDiscord("Works", "Cool", "Fine")
        assertEquals(labels.map(text::indexOf).sorted(), labels.map(text::indexOf))
        assertFalse(labels.any { it !in text })
    }

    @Test
    fun namesAreTakenOutOfTheNotes() {
        val text = report(names = listOf("ELMERSAMPLE")).forDiscord("Works", "Cool", "Elmersample from me@example.com crashed")
        assertTrue(text, text.contains("[name] from [email] crashed"))
    }

    @Test
    fun readsTheDeviceWithoutAGameOrHistory() {
        val text = DeviceTestReport.of(context).forDiscord("Works", "Cool", "")
        assertTrue(text, text.contains("no game found"))
        assertTrue(text, text.contains("none recorded"))
    }

    @Test
    fun thePromptIsTheOneInTheTestingPost() {
        assertTrue(File("../.github/discord-device-testing.md").readText().contains("> ${DeviceTestReport.ASSISTANT_PROMPT}"))
    }

    @Test
    fun issueUrlFillsTheFormAndStaysShort() {
        fun url(report: DeviceTestReport) =
            DebugReport.issueUrl("racha/ForeverGo", "samsung SM-S948B", "Qualcomm SM8850", "16", "0.0.1-beta (118)", report)

        val full = url(report())
        assertTrue(full.startsWith("https://github.com/racha/ForeverGo/issues/new?template=bug_report.yml&device=samsung%20SM-S948B&"))
        assertTrue(full.contains("&soc=Qualcomm%20SM8850&android=16&version=0.0.1-beta%20%28118%29&graphics="))
        assertEquals(report().text(), URLDecoder.decode(full.substringAfter("&graphics="), "UTF-8"))
        assertFalse(full.contains("zip", ignoreCase = true))
        assertTrue(full.length <= DebugReport.MAX_ISSUE_URL)

        val long = url(report(launches = 40))
        assertTrue(long.length <= DebugReport.MAX_ISSUE_URL)
        assertTrue("the launches go first", long.contains("Wrapper%20and%20driver") && long.contains("older%20launches"))
    }
}
