package app.gamenative.wow

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.gamenative.ui.screen.wow.GpuProfile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FrameGenerationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun cleanUp() {
        FrameGeneration.remove(context)
    }

    /** A minimal 64-bit PE file whose resource section holds RCDATA entries with [shaders] as their ids. */
    private fun dll(shaders: List<Int> = listOf(255, 256) + (280..302), size: Int = 300_000): ByteArray {
        val b = java.nio.ByteBuffer.allocate(size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put(0, 'M'.code.toByte()).put(1, 'Z'.code.toByte()).putInt(0x3C, 0x80)
        b.putInt(0x80, 0x00004550).putShort(0x86, 1).putShort(0x94, 240)
        val optional = 0x98
        b.putShort(optional, 0x20B).putInt(optional + 112 + 16, 0x1000)
        val section = optional + 240
        b.putInt(section + 8, 0x10000).putInt(section + 12, 0x1000).putInt(section + 16, 0x10000).putInt(section + 20, 0x400)
        val base = 0x400
        val flag = 0x80000000.toInt()
        b.putShort(base + 14, 1).putInt(base + 16, 10).putInt(base + 20, flag or 24)
        val types = base + 24
        b.putShort(types + 14, shaders.size.toShort())
        val languages = 24 + 16 + shaders.size * 8
        shaders.forEachIndexed { i, id ->
            val language = languages + i * 24
            b.putInt(types + 16 + i * 8, id).putInt(types + 20 + i * 8, flag or language)
            b.putShort(base + language + 14, 1).putInt(base + language + 16, 0x409).putInt(base + language + 20, 0)
        }
        return b.array()
    }

    @Test
    fun importsAWindowsDllAndArmsFrameGeneration() {
        assertFalse(FrameGeneration.isArmed(context))
        assertEquals(FrameGeneration.ImportResult.OK, FrameGeneration.import(context, dll().inputStream()))
        assertTrue(FrameGeneration.dllFile(context).isFile)
        assertTrue(FrameGeneration.isArmed(context))
        FrameGeneration.setEnabled(context, false)
        assertFalse(FrameGeneration.isArmed(context))
    }

    @Test
    fun rejectsFilesThatAreNotTheDll() {
        assertEquals(FrameGeneration.ImportResult.NOT_A_DLL, FrameGeneration.import(context, "hello".toByteArray().inputStream()))
        assertEquals(FrameGeneration.ImportResult.NOT_A_DLL, FrameGeneration.import(context, dll(size = 2_000).inputStream()))
        assertFalse(FrameGeneration.dllFile(context).exists())
    }

    @Test
    fun turnsDownADllWithoutTheShaders() {
        val partial = dll(shaders = listOf(255) + (280..302))
        assertEquals(FrameGeneration.ImportResult.NO_SHADERS, FrameGeneration.import(context, partial.inputStream()))
        assertEquals(FrameGeneration.ImportResult.NO_SHADERS, FrameGeneration.import(context, dll(shaders = emptyList()).inputStream()))
        assertFalse(FrameGeneration.dllFile(context).exists())
    }

    @Test
    fun aGoodDllHasItsShaders() {
        FrameGeneration.import(context, dll().inputStream())
        assertTrue(FrameGeneration.hasShaders(context))
        // A DLL saved before this check existed is still looked at when the game starts.
        FrameGeneration.dllFile(context).writeBytes(dll(shaders = listOf(255, 256)))
        assertFalse(FrameGeneration.hasShaders(context))
    }

    /** The end of gx.log from a start that crashed in the rebuild (#46), and from one that got through it. */
    private val crashedRebuild = listOf(
        "11/12 08:19:25.917  [0] Dx11 Device Create Successful (1132.7 ms)",
        "11/12 08:19:44.244  [0] Triggering GxRestart due to WORK_OPTIMS being disabled",
        "11/12 08:19:44.244  [0] Doing GxRestart. Reason:DeviceStateChanged",
        "11/12 08:19:44.244  [0] Dx11 Device Destroy",
        "11/12 08:19:44.437  [0] Device Destroy Successful (192.8 ms)",
    )
    private val finishedRebuild = crashedRebuild + listOf(
        "11/12 08:20:49.239  [0] Notify responders to DeviceCreate event",
        "11/12 08:20:49.931  [0] Dx11 Device Create Successful (703.3 ms)",
    )

    @Test
    fun aLogThatStopsInADeviceRebuildIsSpotted() {
        assertTrue(FrameGeneration.endedInDeviceRebuild(crashedRebuild))
        assertFalse(FrameGeneration.endedInDeviceRebuild(finishedRebuild))
        assertFalse(FrameGeneration.endedInDeviceRebuild(crashedRebuild.take(1)))
        assertFalse(FrameGeneration.endedInDeviceRebuild(emptyList()))
    }

    @Test
    fun oneStartIsSatOutAfterARebuildCrashWithFrameGeneration() {
        val log = java.io.File.createTempFile("gxlog", ".log").apply { writeText(crashedRebuild.joinToString("\n")) }
        FrameGeneration.setUsedLastLaunch(context, true)
        assertTrue(FrameGeneration.sitsOutAfterRebuildCrash(context, log))
        // The start that sat out ran without frame generation, so the one after it uses it again even if it crashed too.
        FrameGeneration.setUsedLastLaunch(context, false)
        assertFalse(FrameGeneration.sitsOutAfterRebuildCrash(context, log))
        // A crash without frame generation, a finished rebuild, or no log at all don't count.
        FrameGeneration.setUsedLastLaunch(context, true)
        log.writeText(finishedRebuild.joinToString("\n"))
        assertFalse(FrameGeneration.sitsOutAfterRebuildCrash(context, log))
        assertFalse(FrameGeneration.sitsOutAfterRebuildCrash(context, java.io.File(log.parentFile, "missing-gx.log")))
        log.delete()
    }

    @Test
    fun offAdrenoTheDriverIsAskedFirstAndAFailedCheckLeavesFrameGenerationOut() {
        FrameGeneration.import(context, dll().inputStream())
        val others = listOf("Mali-G715", "Xclipse 940", "PowerVR D-Series").map { GpuProfile.forRenderer(it, 34) }
        others.forEach {
            assertEquals(it.label, FrameGeneration.Blocker.UNSUPPORTED, FrameGeneration.blocker(context, it, null) { false })
            assertNull(it.label, FrameGeneration.blocker(context, it, null) { true })
            // The native library can't load in a unit test, which counts as a no.
            assertFalse(it.label, FrameGeneration.runs(context, it, null))
        }
        assertNull(FrameGeneration.blocker(context, GpuProfile.ADRENO_740, null) { error("Adreno is never asked") })
        assertTrue(FrameGeneration.runs(context, GpuProfile.ADRENO_740, null))

        FrameGeneration.setEnabled(context, false)
        assertFalse(FrameGeneration.runs(context, GpuProfile.ADRENO_740, null))
    }

    @Test
    fun missingShadersAndARebuildCrashAreReportedBeforeTheDriverIsAsked() {
        val game = kotlin.io.path.createTempDirectory("fg-game").toFile()
        FrameGeneration.gxLog(game).apply { parentFile?.mkdirs() }.writeText(crashedRebuild.joinToString("\n"))
        FrameGeneration.setUsedLastLaunch(context, true)
        val blocker = { FrameGeneration.blocker(context, GpuProfile.forRenderer("Mali-G715", 34), FrameGeneration.gxLog(game)) { error("asked") } }
        assertEquals(FrameGeneration.Blocker.MISSING_SHADERS, blocker())
        FrameGeneration.import(context, dll().inputStream())
        assertEquals(FrameGeneration.Blocker.AFTER_CRASH, blocker())
        assertFalse(FrameGeneration.runs(context, GpuProfile.ADRENO_740, game))
        game.deleteRecursively()
    }

    @Test
    fun anOldSavedLegacyOnlyCountsOnAdrenoAndAPickCountsEverywhere() {
        val prefs = context.getSharedPreferences("wow_settings", 0)
        val others = listOf("Mali-G715", "Xclipse 940", "PowerVR D-Series", "Something new").map { GpuProfile.forRenderer(it, 34) }
        fun start(gpu: GpuProfile, saved: String) = FrameGeneration.backendForStart(context, gpu, saved)
        others.forEach { gpu ->
            prefs.edit().clear().commit()
            assertEquals(gpu.label, "native", start(gpu, "legacy"))
            assertEquals("still, at the next start", "native", start(gpu, "legacy"))
            FrameGeneration.setBackend(context, "legacy")
            assertEquals(gpu.label, "legacy", start(gpu, "native"))
            // The way back when the game doesn't start with it.
            WrapperSettings.reset(context, gpu)
            assertEquals(gpu.label, "native", start(gpu, "legacy"))
        }
        prefs.edit().clear().commit()
        assertEquals("native", start(GpuProfile.ADRENO_740, "native"))
        prefs.edit().clear().commit()
        assertEquals("legacy", start(GpuProfile.ADRENO_740, "legacy"))
        FrameGeneration.import(context, dll().inputStream())
        assertEquals("on (LSFG 3.1, Legacy)", FrameGeneration.summary(context, GpuProfile.ADRENO_740, null))
        prefs.edit().clear().commit()
    }

    @Test
    fun removeForgetsTheDll() {
        FrameGeneration.import(context, dll().inputStream())
        FrameGeneration.remove(context)
        assertFalse(FrameGeneration.dllFile(context).exists())
        assertFalse(FrameGeneration.isArmed(context))
    }

    @Test
    fun `players from before the engine choice stay on LSFG with their switch`() {
        val prefs = context.getSharedPreferences("wow_settings", 0)
        prefs.edit().clear().commit()
        assertEquals(FrameGenEngine.LSFG, FrameGeneration.engine(context))
        assertFalse(FrameGeneration.isEnabled(context))

        FrameGeneration.import(context, dll().inputStream())
        assertTrue(FrameGeneration.isArmed(context))
        assertEquals("on (LSFG 3.1)", FrameGeneration.summary(context, GpuProfile.ADRENO_740, null))

        prefs.edit().putString("frame_generation_engine", "one from a newer build").commit()
        assertEquals(FrameGenEngine.LSFG, FrameGeneration.engine(context))
        prefs.edit().clear().commit()
    }

    @Test
    fun `ZeroFG and WFG need the switch and the driver but no file`() {
        FrameGeneration.setUsedLastLaunch(context, true)
        val log = java.io.File.createTempFile("gx-", ".log").apply { writeText(crashedRebuild.joinToString("\n")) }
        listOf(FrameGenEngine.ZEROFG, FrameGenEngine.WFG).forEach { engine ->
            FrameGeneration.setEngine(context, engine)
            FrameGeneration.setEnabled(context, false)
            assertFalse(FrameGeneration.isArmed(context))
            FrameGeneration.setEnabled(context, true)
            assertTrue(FrameGeneration.isArmed(context))

            // Asked on Adreno too, and no answer may mention Lossless.dll.
            assertNull(FrameGeneration.blocker(context, GpuProfile.ADRENO_740, log) { it == engine })
            val blocker = FrameGeneration.blocker(context, GpuProfile.ADRENO_740, log) { false }
            assertEquals(FrameGeneration.Blocker.UNSUPPORTED, blocker)
            assertFalse("Lossless" in context.getString(blocker!!.message))
            assertEquals(engine, FrameGeneration.engine(context))
        }
        FrameGeneration.setEngine(context, FrameGenEngine.LSFG)
        assertFalse(FrameGeneration.isArmed(context))
        context.getSharedPreferences("wow_settings", 0).edit().clear().commit()
    }

    @Test
    fun `names ids and the WFG floor match the renderer`() {
        val cpp = java.io.File("src/main/cpp/framegen")
        val support = java.io.File(cpp, "framegen_support.h").readText()
        FrameGenEngine.entries.forEach {
            assertTrue(it.name, "FRAMEGEN_${it.name} = ${it.id}," in support)
            assertTrue(it.name, "return \"${it.fullName}\";" in java.io.File(cpp, "framegen_${it.key}.cpp").readText())
        }
        assertTrue("kMinFpsOff = ${FrameGenEngine.WFG_FLOOR_FPS}.0f;" in java.io.File(cpp, "framegen_wfg.cpp").readText())
    }
}
