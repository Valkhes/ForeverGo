package app.gamenative

import android.app.Application
import android.content.Intent
import android.graphics.Rect
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.Button
import app.gamenative.wow.debug.DebugReport
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class CrashReportActivityTest {

    @After
    fun forgetGame() {
        DebugReport.gameFolder = null
    }

    @Test
    fun crashHandlerRedactsSecretsAndSavesReadableReport() {
        val app = RuntimeEnvironment.getApplication()
        val handler = CrashHandler(app, null)
        val boom = IllegalStateException("Failed for player@example.com on startup")

        val saved = handler.saveCrashToFile(Thread.currentThread(), boom, includeLogcat = false)
        assertNotNull(saved)
        val (file, text) = saved!!
        assertNotNull(file)
        assertTrue(file!!.isFile)
        assertFalse("Email must be redacted from crash report", text.contains("player@example.com"))
        assertTrue(text.contains("IllegalStateException"))
        assertTrue(text.contains("Page size:"))

        val intent = CrashReportActivity.buildIntent(app, file, "fallback")
        assertEquals(text, CrashReportActivity.loadReport(app, intent))

        // Viewer activity instantiates cleanly without Hilt or Compose.
        val controller = Robolectric.buildActivity(CrashReportActivity::class.java, intent).setup()
        assertNotNull(controller.get().window.decorView)
        controller.destroy()
    }

    @Test
    fun theButtonsStayInViewUnderALongReport() {
        val app = RuntimeEnvironment.getApplication()
        val intent = CrashReportActivity.buildIntent(app, null, "at some.frame\n".repeat(1_000))
        val controller = Robolectric.buildActivity(CrashReportActivity::class.java, intent).setup()
        val screen = controller.get().findViewById<ViewGroup>(android.R.id.content)
        screen.measure(MeasureSpec.makeMeasureSpec(832, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(384, MeasureSpec.EXACTLY))
        screen.layout(0, 0, 832, 384)

        fun views(view: View): List<View> = listOf(view) + (view as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { views(group.getChildAt(it)) } }.orEmpty()
        val buttons = views(screen).filterIsInstance<Button>()
        assertEquals(listOf(R.string.fw_close, R.string.fw_crash_copy, R.string.fw_crash_share).map(app::getString), buttons.map { it.text.toString() })
        val bounds = buttons.map { button -> Rect(0, 0, button.width, button.height).also { screen.offsetDescendantRectToMyCoords(button, it) } }
        assertTrue("$bounds", bounds.all { it.height() >= 48 && it.bottom <= 384 && it.right <= 832 })
        // Close at the start, Share at the end.
        assertTrue("$bounds", bounds.first().left < 60 && bounds.last().right > 772)
        controller.destroy()
    }

    @Test
    fun loadReportRejectsPathsOutsideCrashLogsDir() {
        val app = RuntimeEnvironment.getApplication()
        val outside = File(app.cacheDir, "secret.txt").apply { writeText("DO_NOT_READ") }
        val intent = Intent(app, CrashReportActivity::class.java).apply {
            putExtra(CrashReportActivity.EXTRA_REPORT_FILE, outside.absolutePath)
            putExtra(CrashReportActivity.EXTRA_REPORT_FALLBACK, "safe-fallback")
        }
        assertEquals("safe-fallback", CrashReportActivity.loadReport(app, intent))
    }

    private val names = listOf("ELMERSAMPLE", "Faketown", "Testina")
    private val namedCrash = IllegalStateException("Can't read ${names.joinToString("/")}", RuntimeException("caused by ${names.last()}"))

    /** Lets a crash of [namedCrash] run to the end, and gives the saved file's text and the intent of the screen, if any. */
    private fun crash(): Pair<String, Intent?> {
        val app = RuntimeEnvironment.getApplication()
        var handedOver = false
        val reports = File(app.getExternalFilesDir(null), "crash_logs")
        CrashHandler(app) { _, thrown -> handedOver = thrown === namedCrash }.uncaughtException(Thread.currentThread(), namedCrash)
        assertTrue("Android must hear about the crash", handedOver)
        return reports.listFiles().orEmpty().single().readText() to shadowOf(app).nextStartedActivity
    }

    private fun assertNoNames(text: String) = names.forEach { assertFalse("$it in $text", text.contains(it, ignoreCase = true)) }

    @Test
    fun namesOfTheGameFoldersAreLeftOut() {
        val game = File(RuntimeEnvironment.getApplication().cacheDir, "game/_classic_")
        File(game, "WTF/Account/${names.joinToString("/")}").mkdirs()
        DebugReport.gameFolder = game

        val (saved, screen) = crash()
        assertTrue(saved, saved.contains("Message: Can't read [name]/[name]/[name]"))
        assertNoNames(saved)
        val passedOn = screen!!.getStringExtra(CrashReportActivity.EXTRA_REPORT_FALLBACK)!!
        assertTrue(passedOn.contains("IllegalStateException"))
        assertNoNames(passedOn)
    }

    @Test
    fun withoutTheNamesNothingThatCanHoldThemIsKept() {
        val broken = mapOf(
            "gone" to File("/no/such/game"),
            "slow" to object : File("/slow/game") {
                override fun list(): Array<String>? = null.also { Thread.sleep(60_000) }
            },
            "out of memory" to object : File("/full/game") {
                override fun list(): Array<String> = throw OutOfMemoryError("test")
            },
        )
        for ((why, folder) in broken) {
            File(RuntimeEnvironment.getApplication().getExternalFilesDir(null), "crash_logs").deleteRecursively()
            DebugReport.gameFolder = folder
            val (saved, screen) = crash()
            assertTrue(why, saved.contains("java.lang.IllegalStateException\n\tat ") && saved.contains("Caused by: java.lang.RuntimeException\n"))
            assertFalse(why, saved.contains("Message:") || saved.contains("Logcat -"))
            assertNoNames(saved)
            assertNoNames(screen!!.getStringExtra(CrashReportActivity.EXTRA_REPORT_FALLBACK)!!)
        }
    }

    @Test
    fun aSecondCrashRightAfterOpensNoSecondScreen() {
        assertNotNull(crash().second)
        val app = RuntimeEnvironment.getApplication()
        CrashHandler(app, null).uncaughtException(Thread.currentThread(), namedCrash)
        assertNull(shadowOf(app).nextStartedActivity)
    }
}
