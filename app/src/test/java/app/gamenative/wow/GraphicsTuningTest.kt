package app.gamenative.wow

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.gamenative.ui.screen.wow.GpuProfile
import com.winlator.core.KeyValueSet
import com.winlator.core.envvars.EnvVars
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GraphicsTuningTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mali = GpuProfile.forRenderer("Mali-G715", 34)

    @Before fun clear() = GraphicsTuning.reset(context)

    @Test fun savedOverridesReachThePlanAndResetRestoresAutomatic() {
        val gpu = GpuProfile.ADRENO_740
        val automatic = resolveGraphics(context, gpu, null, GraphicsWrapper.AUTO)
        GraphicsTuning.choose(context, GraphicsOption.RENDER, "gmem")
        GraphicsTuning.choose(context, GraphicsOption.MEMORY, "2048")
        GraphicsTuning.choose(context, GraphicsOption.SHADER_HUD, "on")
        val tuned = resolveGraphics(context, gpu, null, GraphicsWrapper.AUTO)
        assertEquals("noconform,gmem", EnvVars(tuned.env).get("TU_DEBUG"))
        assertEquals("compiler", EnvVars(tuned.env).get("DXVK_HUD"))
        assertEquals("2048", KeyValueSet(tuned.config).get("maxDeviceMemory"))

        GraphicsTuning.choose(context, GraphicsOption.RENDER, null)
        assertEquals("noconform", EnvVars(resolveGraphics(context, gpu, null, GraphicsWrapper.AUTO).env).get("TU_DEBUG"))
        GraphicsTuning.reset(context)
        assertEquals(automatic, resolveGraphics(context, gpu, null, GraphicsWrapper.AUTO))
        assertEquals("", GraphicsTuning.snapshot(context))
    }

    @Test fun snapshotIsStableAndRestores() {
        GraphicsTuning.choose(context, GraphicsOption.SHADER_HUD, "on")
        GraphicsTuning.choose(context, GraphicsOption.LRZ, "off")
        val first = GraphicsTuning.snapshot(context)
        val saved = GraphicsTuning.load(context)
        GraphicsTuning.reset(context)
        GraphicsTuning.choose(context, GraphicsOption.LRZ, "off")
        GraphicsTuning.choose(context, GraphicsOption.SHADER_HUD, "on")
        assertEquals(first, GraphicsTuning.snapshot(context))
        GraphicsTuning.reset(context)
        GraphicsTuning.restore(context, first)
        assertEquals(saved, GraphicsTuning.load(context))
        GraphicsTuning.restore(context, "")
        assertTrue(GraphicsTuning.load(context).isEmpty())
    }

    @Test fun unknownSavedValuesAreIgnored() {
        GraphicsTuning.restore(context, "render=gmem LD_PRELOAD=x;lrz;future=1;;memory=9999;shader_hud=fps;bcn=full")
        assertEquals(mapOf(GraphicsOption.BCN to "full"), GraphicsTuning.load(context))
    }

    @Test fun failedPanVkProbeOverridesTheManualPick() {
        GraphicsTuning.choose(context, GraphicsOption.SHADER_CACHE, "off")
        val requested = resolveGraphics(context, mali, GraphicsDrivers.PANVK, GraphicsWrapper.STANDARD)
        assertEquals(GraphicsDrivers.PANVK, requested.driver)
        assertEquals("true", EnvVars(requested.env).get("MESA_SHADER_CACHE_DISABLE"))
        assertSame(requested, requested.afterPanVkProbe(context, mali, GraphicsWrapper.STANDARD, "PanVK-G715"))

        for (renderer in listOf(null, "", "Mali-G715")) {
            val fallback = requested.afterPanVkProbe(context, mali, GraphicsWrapper.STANDARD, renderer)
            assertEquals(GraphicsDrivers.SYSTEM, fallback.driver)
            assertEquals(GraphicsDrivers.SYSTEM, KeyValueSet(fallback.config).get("version"))
            assertEquals(STANDARD_WRAPPER, fallback.wrapper)
            // PanVK's cache choice doesn't apply to the device's own driver.
            assertEquals("false", EnvVars(fallback.env).get("MESA_SHADER_CACHE_DISABLE"))
            assertFalse(fallback.summary.contains(GraphicsDrivers.PANVK))
        }
        val system = resolveGraphics(context, mali, null, GraphicsWrapper.AUTO)
        assertSame(system, system.afterPanVkProbe(context, mali, GraphicsWrapper.AUTO, null))
    }

    @Test fun anAddedPanVkGetsTheSameProbeAndFallback() {
        val name = "PanVK r11"
        val folder = File(GraphicsDrivers.driversDir(context), name).apply { mkdirs() }
        File(folder, "meta.json").writeText("""{"name":"$name","libraryName":"${PanVk.LIBRARY}"}""")
        File(folder, PanVk.LIBRARY).writeBytes(fakeLibrary())
        val requested = resolveGraphics(context, mali, name, GraphicsWrapper.AUTO)
        assertEquals(name, requested.driver)
        assertSame(requested, requested.afterPanVkProbe(context, mali, GraphicsWrapper.AUTO, "PanVK-G720 MC12"))
        for (renderer in listOf(null, "Unknown", "Immortalis-G720")) {
            assertEquals(GraphicsDrivers.SYSTEM, requested.afterPanVkProbe(context, mali, GraphicsWrapper.AUTO, renderer).driver)
        }
        folder.deleteRecursively()
    }
}
