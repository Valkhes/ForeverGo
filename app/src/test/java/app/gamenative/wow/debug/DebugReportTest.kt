package app.gamenative.wow.debug

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.gamenative.wow.GraphicsRecovery
import app.gamenative.wow.ProcessExit
import app.gamenative.wow.debug.LaunchHistory.Launch
import app.gamenative.wow.product.GameAccounts
import app.gamenative.wow.touch.TouchOption
import app.gamenative.wow.touch.TouchSettings
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.FrameGeneration
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager

@RunWith(RobolectricTestRunner::class)
class DebugReportTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun reportHoldsTheSummaryAndGameLogsWithoutTheLogin() {
        val game = File(context.cacheDir, "game_test").apply { deleteRecursively() }
        File(game, "Logs").mkdirs()
        File(game, "Logs/Client.log").writeText("signed in as player@example.com using s3cretPass\n")
        File(game, "Logs/dump.bin").writeText("skipped")

        val zip = DebugReport.build(context, listOf("Region: Americas"), game, listOf("s3cretPass"))

        ZipFile(zip).use { z ->
            val names = z.entries().toList().map { it.name }
            assertTrue("summary.txt" in names)
            assertTrue("game/Logs/Client.log" in names)
            assertFalse("game/Logs/dump.bin" in names)
            val summary = z.getInputStream(z.getEntry("summary.txt")).reader().readText()
            assertTrue("Region: Americas" in summary)
            val log = z.getInputStream(z.getEntry("game/Logs/Client.log")).reader().readText()
            assertEquals("signed in as [email] using [redacted]\n", log)
        }
        game.deleteRecursively()
    }

    @Test
    fun aReportIsSavedWhereThePlayerPicked() {
        val target = Uri.parse("content://files/report.zip")
        val saved = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(target, saved)
        val zip = File(context.cacheDir, "save_test.zip").apply { writeText("the report") }

        DebugReport.save(context, zip, target)

        assertEquals("the report", saved.toString())
        zip.delete()
    }

    @Test
    fun debugLoggingSettingIsKept() {
        assertFalse(DebugLog.isEnabled(context))
        DebugLog.setEnabled(context, true)
        assertTrue(DebugLog.isEnabled(context))
        DebugLog.setEnabled(context, false)
        assertFalse(DebugLog.isEnabled(context))
    }

    @Test
    fun aNamedGameAccountIsGoneFromEveryFileAndCopiedText() {
        val game = File(context.cacheDir, "named_test/_forever_").apply { parentFile?.deleteRecursively() }
        fun gameFile(name: String, text: String) = File(game, name).apply { parentFile?.mkdirs() }.writeText(text)
        fun account(name: String) = "Battle.net account service game info received name=\"$name\" numGameAccounts=\"3\"\n"
        gameFile("Logs/Connection.log", account("WoW1") + account("ELMERSAMPLE"))
        gameFile("Logs/Other.log", "ElmerSample logged in on Sample Realm, picked Typedname\n")
        gameFile("Errors/Crash.txt", "ELMERSAMPLE, character Samplechar, WoW1\n")
        gameFile("WTF/Account/126809765#1/Sample Realm/Samplechar/AddOns.txt", "")
        gameFile("WTF/Config.wtf", "SET accountList \"!WoW1|Listedname|\"\n")
        File(DebugLog.dir(context), "app.log").apply { parentFile?.mkdirs() }.writeText("app saw elmersample and Listedname\n")
        GameAccounts.save(context, "Typedname")
        InputRouting.log("typed ELMERSAMPLE")
        DebugReport.recordGraphics(context, "driver of Samplechar")
        DebugReport.gameFolder = game

        val names = listOf("elmersample", "sample realm", "samplechar", "typedname", "listedname", "126809765")
        try {
            ZipFile(DebugReport.build(context, listOf("Note: ELMERSAMPLE"), game, emptyList())).use { z ->
                val texts = z.entries().toList().associate { it.name to z.getInputStream(it).reader().readText() }
                for ((file, text) in texts) for (name in names) assertFalse("$name in $file", text.contains(name, ignoreCase = true))
                assertTrue(texts.getValue("game/Logs/Connection.log").contains("name=\"WoW1\""))
                assertTrue(texts.getValue("game/Errors/1.txt").contains("WoW1"))
                assertTrue(texts.getValue("app.log").contains("app saw [name]"))
            }
            val copied = DebugReport.diagnostics(context) + DeviceTestReport.of(context).forDiscord("Works", "Cool", names.joinToString())
            for (name in names) assertFalse("$name copied", copied.contains(name, ignoreCase = true))
        } finally {
            DebugReport.gameFolder = null
            GameAccounts.save(context, null)
            game.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun reportHoldsTheTouchSettingsAndTheLaunches() {
        TouchSettings.set(context, TouchOption.ADDON_UI, false)
        // From Beta 4.2 or before, where it ran from 1 to 2.4. It means 100% now, the default.
        TouchSettings.mirror(context, TouchOption.WINDOW_SCALE, 1.6f, 0)
        val launch = Launch(1_700_000_000_000, "9.9.9 (1)", "Wrapper", "Automatic", "Sample", "2.4.1", "1280x720", "none", false)
        LaunchHistory.start(context, launch.copy(engine = "ZeroFG 1.3.0"))
        FrameGeneration.setEngine(context, FrameGenEngine.ZEROFG)
        ZipFile(DebugReport.build(context, emptyList(), null, emptyList())).use { z ->
            fun text(name: String) = z.getInputStream(z.getEntry(name)).reader().readText()
            val diagnostics = text("diagnostics.txt")
            assertTrue(diagnostics.contains("Touch settings\n"))
            assertTrue(diagnostics.contains("${TouchOption.ADDON_UI.key} = false"))
            assertTrue(diagnostics.contains("Last beacon"))
            assertTrue(text("summary.txt").contains("9.9.9 (1), Wrapper, Automatic > Sample"))
            assertTrue(text("summary.txt").contains("Frame generation settings: on false, engine ZeroFG 1.3.0, multiplier null, losslessDll false"))
            val json = JSONObject(text("summary.json"))
            assertTrue(json.getJSONObject("settings").has(TouchOption.ADDON_UI.key))
            assertFalse(json.getJSONObject("settings").has(TouchOption.WINDOW_SCALE.key))
            assertFalse(text("summary.txt").contains("windowScale"))
            assertEquals("ZeroFG 1.3.0", json.getJSONObject("frameGeneration").getString("engine"))
            assertFalse(json.getJSONObject("frameGeneration").getBoolean("losslessDll"))
            assertEquals("ZeroFG 1.3.0", json.getJSONArray("launches").getJSONObject(0).getString("engine"))
        }
    }

    @Test
    fun exitsShowImportanceAndMemory() {
        fun exit(importance: Int, pssKb: Long = 0, rssKb: Long = 0): String {
            val exit = ProcessExit(1, "app.test", ApplicationExitInfo.REASON_OTHER, 0, 1_700_000_000_000, importance, pssKb, rssKb)
            return GraphicsRecovery.exitReport(listOf(exit))
        }
        val text = exit(100, 812 * 1024, 1024 * 1024)
        assertTrue(text, text.contains("ended by Android (reason 13, status 0), foreground, PSS 812 MB, RSS 1024 MB\n"))
        assertTrue(exit(125).contains("status 0), foreground service\n"))
        assertTrue(exit(200).contains("status 0), visible\n"))
        assertTrue(exit(300).contains("status 0), service\n"))
        assertTrue(exit(400).contains("status 0), cached\n"))
        assertTrue("nothing made up", exit(0).contains("status 0)\n"))
    }

    @Test
    @Config(sdk = [34])
    fun exitsReadAndroidsRecord() {
        val manager = context.getSystemService(ActivityManager::class.java)
        shadowOf(manager).addApplicationExitInfo(
            ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder()
                .setProcessName(context.applicationInfo.processName)
                .setReason(ApplicationExitInfo.REASON_LOW_MEMORY).setTimestamp(1_700_000_000_000)
                .setImportance(400).setPss(2048 * 1024).setRss(3072 * 1024).setDescription("secret description").build(),
        )
        val text = GraphicsRecovery.exitReport(context)
        assertTrue(text, text.contains("low memory (reason 3, status 0), cached, PSS 2048 MB, RSS 3072 MB"))
        assertFalse(text.contains("secret"))
    }
}
