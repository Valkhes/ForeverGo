package app.gamenative.wow.debug

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FlightRecorderDiagnosticsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun wineFlightRingBufferKeepsHeadAndTailWithinSizeCap() {
        val ring = WineFlightRecorder.RingBuffer(headLimit = 3, graphicsLimit = 3, tailLimit = 4, maxLineChars = 40, maxBytes = 64 * 1024)
        for (i in 1..4) ring.add("line-$i")
        ring.add("info:  DXVK: Adapter Turnip 26.3.2")
        for (i in 6..15) ring.add("line-$i")
        val rendered = ring.render()
        assertTrue(rendered.contains("line-1\nline-2\nline-3\n"))
        assertTrue("graphics init preserved even after tail rotates", rendered.contains("info:  DXVK: Adapter Turnip 26.3.2"))
        assertTrue(rendered.contains("[... 8 lines omitted ...]"))
        assertTrue(rendered.contains("line-12\nline-13\nline-14\nline-15\n"))
        assertFalse(rendered.contains("line-4\n"))
        assertFalse(rendered.contains("line-11\n"))

        val capped = WineFlightRecorder.RingBuffer(headLimit = 20, graphicsLimit = 10, tailLimit = 20, maxLineChars = 100, maxBytes = 512)
        for (i in 1..40) capped.add("x".repeat(80) + "-$i")
        assertTrue(capped.render().toByteArray(Charsets.UTF_8).size <= 512)
    }

    @Test
    fun wineFlightRecorderRotatesPreviousSessionAndIncludedInReportZip() {
        WineFlightRecorder.start(context, captureFullDebug = false)
        WineFlightRecorder.observe("info:  Adapter: Sample GPU")
        WineFlightRecorder.observe("err:   VK_ERROR_DEVICE_LOST")
        WineFlightRecorder.finish("guest_exit", 137)
        // Second finish call must be a no-op (no duplicate end marker).
        WineFlightRecorder.finish("game_screen_closed")

        // Waits for the first launch's queued writes; a late one would count the second launch's lines as already written.
        WineFlightRecorder.flushNow()

        // Start a second launch to verify rotation preserves the crashed launch in wine_flight.prev.log.
        WineFlightRecorder.start(context, captureFullDebug = false)
        WineFlightRecorder.observe("info:  Second launch healthy")
        WineFlightRecorder.flushNow()

        val zip = DebugReport.build(context, emptyList(), null, emptyList())
        ZipFile(zip).use { z ->
            val current = z.getInputStream(z.getEntry("wine_flight.log")).reader().readText()
            val prev = z.getInputStream(z.getEntry("wine_flight.prev.log")).reader().readText()
            assertTrue(current.contains("Second launch healthy"))
            assertTrue(prev.contains("VK_ERROR_DEVICE_LOST"))
            assertTrue(prev.contains("status=137"))
            assertFalse("duplicate end marker skipped", prev.contains("game_screen_closed"))
        }
        WineFlightRecorder.finish("test_done")
    }

    @Test
    fun boundedDebugWriterRotatesAtMaxBytes() {
        val dir = File(context.cacheDir, "bounded_writer_test").apply { deleteRecursively(); mkdirs() }
        val current = File(dir, "wine_debug.log")
        val backup = File(dir, "wine_debug.log.1")
        val writer = WineFlightRecorder.BoundedFileWriter(current, backup, maxBytes = 200L)
        repeat(25) { i -> writer.writeAsync("debug-line-$i-" + "a".repeat(20)) }
        writer.close()

        assertTrue("current debug log exists", current.isFile)
        assertTrue("backup debug log rotated", backup.isFile)
        assertTrue("current stays bounded", current.length() <= 400L)
        dir.deleteRecursively()
    }

    @Test
    fun sessionTelemetryFormatsAndCapsSize() {
        val line = SessionTelemetry.formatSample(
            clock = "22:15:30",
            elapsedSec = 720,
            foreground = true,
            fps = 29.8f,
            thermalStatus = 2,
            battTempC = 44.6f,
            battPct = 61,
            availMb = 6100,
            totalMb = 15200,
            lowMemory = false,
            pssMb = 1840,
            tag = "stall",
        )
        assertEquals("22:15:30 +720s fg fps=29.8 thermal=MODERATE(2) batt=44.6C/61% ram=6100/15200MB pss=1840MB [stall]", line)

        val bounded = SessionTelemetry.renderBounded((1..100).map { "sample-$it-" + "z".repeat(40) }, maxBytes = 256)
        assertTrue(bounded.toByteArray(Charsets.UTF_8).size <= 256)
        assertTrue(bounded.contains("sample-100-"))
        assertFalse(bounded.contains("sample-1-"))
    }

    @Test
    fun configSnapshotOnlyIncludesAllowlistedGraphicsCvars() {
        val lines = listOf(
            "SET accountName \"secret@example.com\"",
            "SET accountList \"!WoW1|PersonalAccount|\"",
            "SET realmName \"Secret Realm\"",
            "SET gxApi \"D3D11\"",
            "SET graphicsQuality \"3\"",
            "SET renderScale \"0.75\"",
            "SET maxFPS \"30\"",
            "SET secondaryLighting \"0\"",
        )
        val parsed = GameConfigSnapshot.parseConfigWtf(lines)
        assertEquals(
            listOf(
                "graphicsQuality = 3",
                "gxApi = D3D11",
                "maxFPS = 30",
                "renderScale = 0.75",
                "secondaryLighting = 0",
            ),
            parsed,
        )
    }

    @Test
    fun shaderCacheSummaryCountsMesaAndDxvkCaches() {
        val cache = File(context.cacheDir, "shader_cache_test").apply { deleteRecursively(); mkdirs() }
        File(cache, "mesa_shader_cache_db").apply { mkdirs() }
        File(cache, "mesa_shader_cache_db/index").writeBytes(ByteArray(2048))
        File(cache, "Wow-arm64.dxvk-cache").writeBytes(ByteArray(4096))
        File(cache, "Wow-arm64.vk-pipeline-cache").writeBytes(ByteArray(2 * 1024 * 1024))

        val summary = GameConfigSnapshot.shaderCacheSummary(cache)
        assertTrue(summary, summary.contains("mesa=2 KB"))
        assertTrue(summary, summary.contains("dxvk_state=4 KB"))
        assertTrue(summary, summary.contains("dxvk_vk=2.0 MB (1 files)"))
        cache.deleteRecursively()
    }

    @Test
    fun storageCleanupExpiresOldReportsStallsAndVerboseLogsWhileKeepingFlightLogs() {
        val root = File(context.cacheDir, "cleanup_test").apply { deleteRecursively(); mkdirs() }
        val reports = File(root, "debug_report").apply { mkdirs() }
        val stalls = File(root, "crash_logs").apply { mkdirs() }
        val wine = File(root, "wine_logs").apply { mkdirs() }
        val debug = File(root, "debug").apply { mkdirs() }

        val now = 1_800_000_000_000L
        val oldDay = now - 2L * 24 * 60 * 60 * 1000L
        val oldWeek = now - 10L * 24 * 60 * 60 * 1000L

        val oldZip = File(reports, "ForeverGo-report-old.zip").apply { writeText("old"); setLastModified(oldDay) }
        val freshZip = File(reports, "ForeverGo-report-new.zip").apply { writeText("new"); setLastModified(now - 60_000L) }

        val stallFiles = (1..7).map { i ->
            File(stalls, "stall_$i.txt").apply {
                writeText("s$i")
                setLastModified(now - i * 60_000L)
            }
        }
        val expiredStall = File(stalls, "stall_old.txt").apply { writeText("expired"); setLastModified(oldWeek) }

        val oldWineDebug = File(wine, "wine_debug.log").apply { writeText("huge"); setLastModified(oldWeek) }
        val oldFlight = File(wine, "wine_flight.log").apply { writeText("keep"); setLastModified(oldWeek) }
        val oldAppLog = File(debug, "app.log").apply { writeText("huge"); setLastModified(oldWeek) }
        val oldTelemetry = File(debug, "telemetry.log").apply { writeText("keep"); setLastModified(oldWeek) }
        val strayTmp = File(wine, "wine_flight.log.tmp").apply { writeText("tmp"); setLastModified(oldDay) }

        DebugStorageCleanup.cleanup(reports, stalls, wine, debug, debugLoggingEnabled = false, nowMs = now)

        assertFalse(oldZip.exists())
        assertTrue(freshZip.exists())
        assertFalse(expiredStall.exists())
        assertEquals(DebugStorageCleanup.MAX_STALL_FILES, stallFiles.count { it.exists() })
        assertFalse(oldWineDebug.exists())
        assertFalse(oldAppLog.exists())
        assertFalse(strayTmp.exists())
        assertTrue("always-on flight log kept", oldFlight.exists())
        assertTrue("always-on telemetry kept", oldTelemetry.exists())

        root.deleteRecursively()
    }

    @Test
    fun reportSummaryIncludesPageSizeVulkanStorageAndConfigWtf() {
        val game = File(context.cacheDir, "report_extras_test").apply { deleteRecursively() }
        File(game, "WTF").mkdirs()
        File(game, "WTF/Config.wtf").writeText("SET gxApi \"D3D11\"\nSET maxFPS \"30\"\nSET accountName \"hidden@test.com\"\n")

        val zip = DebugReport.build(context, emptyList(), game, emptyList())
        ZipFile(zip).use { z ->
            val summary = z.getInputStream(z.getEntry("summary.txt")).reader().readText()
            assertTrue(summary.contains("Memory page size:"))
            assertTrue(summary.contains("Vulkan hardware:"))
            assertTrue(summary.contains("Free storage:"))
            assertTrue(summary.contains("Shader caches:"))
            assertTrue(summary.contains("Game graphics config (Config.wtf)"))
            assertTrue(summary.contains("gxApi = D3D11"))
            assertTrue(summary.contains("maxFPS = 30"))
            assertFalse(summary.contains("hidden@test.com"))
        }
        game.deleteRecursively()
    }
}
