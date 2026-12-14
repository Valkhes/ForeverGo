package app.gamenative.wow

import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.ui.screen.wow.graphicsDriverConfig
import app.gamenative.ui.screen.wow.graphicsEnvironment
import com.winlator.core.KeyValueSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GraphicsPolicyTest {
    @get:Rule val temp = TemporaryFolder()

    private val adreno = listOf(GpuProfile.ADRENO_722, GpuProfile.ADRENO_740, GpuProfile.ADRENO_750, GpuProfile.ADRENO_8XX, GpuProfile.ADRENO_85X, GpuProfile.QUEST)
    private val panVkMali = GpuProfile.forRenderer("Mali-G715 MC7", 34)
    private val oldMali = GpuProfile.forRenderer("Mali-G78", 30)
    private val immortalis = GpuProfile.forRenderer("Immortalis-G925", 35)
    private val xclipse = GpuProfile.forRenderer("Samsung Xclipse 940", 34, hardware = "samsung")
    private val powerVr = GpuProfile.forRenderer("PowerVR B-Series BXM-8-256", 33)
    private val unknown = listOf("", "Unknown", "SwiftShader", "Somali-G78").map { GpuProfile.forRenderer(it, 34) }
    private val all = adreno + listOf(panVkMali, oldMali, immortalis, xclipse, powerVr) + unknown

    @Test fun automaticWrapperFollowsTheGpuVendor() {
        adreno.forEach { assertEquals(it.label, STANDARD_WRAPPER, resolveWrapper(it, GraphicsWrapper.AUTO)) }
        listOf(panVkMali, oldMali, immortalis, xclipse, powerVr).forEach {
            assertEquals(it.label, GAMENATIVE_WRAPPER, resolveWrapper(it, GraphicsWrapper.AUTO))
        }
        unknown.forEach { assertEquals(it.label, STANDARD_WRAPPER, resolveWrapper(it, GraphicsWrapper.AUTO)) }
    }

    @Test fun manualWrapperWinsOnEveryGpuAndDriver() {
        val withDrivers = all + all.map { GraphicsDrivers.applyTo(temp.root, it, GraphicsDrivers.SYSTEM) } +
            GraphicsDrivers.applyTo(temp.root, panVkMali, GraphicsDrivers.PANVK)
        withDrivers.forEach {
            assertEquals(STANDARD_WRAPPER, resolveWrapper(it, GraphicsWrapper.STANDARD))
            assertEquals(GAMENATIVE_WRAPPER, resolveWrapper(it, GraphicsWrapper.GAMENATIVE))
        }
    }

    @Test fun computeAndCacheOnlyWithGameNative() {
        for (gpu in all) for (choice in GraphicsWrapper.values()) {
            val config = KeyValueSet(graphicsDriverConfig(gpu, choice))
            val label = "${gpu.label} $choice"
            assertEquals(label, gpu.driver, config.get("version"))
            assertEquals(label, "auto", config.get("bcnEmulation"))
            val compute = resolveWrapper(gpu, choice) == GAMENATIVE_WRAPPER
            assertEquals(label, if (compute) "1" else "", config.get("bcnEmulationCache"))
            assertEquals(label, if (compute) "compute" else "", config.get("bcnEmulationType"))
            assertEquals(label, gpu.isMali, config.getBoolean("mali", false))
        }
        assertEquals(graphicsDriverConfig(GpuProfile.ADRENO_740), graphicsDriverConfig(GpuProfile.ADRENO_740, GraphicsWrapper.AUTO))
    }

    @Test fun turnipDriversAndFlagsAreAdrenoOnly() {
        adreno.forEach {
            assertTrue(it.label, canUseTurnip(it))
            assertTrue(it.label, allowsFrameGeneration(it))
            assertTrue(it.label, graphicsEnvironment(it, "samsung").contains("FD_DEV_FEATURES="))
            assertFalse(it.label, graphicsEnvironment(it, "Google").contains("FD_DEV_FEATURES="))
        }
        (all - adreno.toSet()).forEach {
            assertFalse(it.label, canUseTurnip(it))
            assertFalse(it.label, allowsFrameGeneration(it))
            val env = graphicsEnvironment(it, "samsung")
            assertFalse(it.label, env.contains("FD_DEV_FEATURES") || env.contains("TU_DEBUG"))
            assertEquals(it.label, !it.isMali, env.contains("MESA_VK_WSI_PRESENT_MODE=mailbox"))
            assertEquals(it.label, GraphicsDrivers.SYSTEM, GraphicsDrivers.applyTo(temp.root, it, "Turnip-WoW-26.3.2-kgsl").driver)
        }
    }

    @Test fun panVkOnlyOnEligibleMali() {
        assertTrue(canUsePanVk(panVkMali))
        assertTrue(canUsePanVk(immortalis))
        (all - setOf(panVkMali, immortalis)).forEach {
            assertFalse(it.label, canUsePanVk(it))
            assertEquals(it.label, it.driver, GraphicsDrivers.applyTo(temp.root, it, GraphicsDrivers.PANVK).driver)
        }
    }

    @Test fun automaticDriverStaysPerProfileExceptMali() {
        adreno.forEach { assertEquals(it.label, it, GraphicsDrivers.applyTo(temp.root, it, null)) }
        listOf(panVkMali, oldMali, immortalis).forEach {
            assertEquals(it.label, GraphicsDrivers.SYSTEM, GraphicsDrivers.applyTo(temp.root, it, null).driver)
            assertEquals(it.label, GraphicsDrivers.SYSTEM, GraphicsDrivers.applyTo(temp.root, it, "not/a driver").driver)
        }
        assertEquals(GpuProfile.ADRENO_740, GraphicsDrivers.applyTo(temp.root, GpuProfile.ADRENO_740, "Missing"))
        assertEquals(GraphicsDrivers.SYSTEM, GraphicsDrivers.applyTo(temp.root, GpuProfile.ADRENO_740, GraphicsDrivers.SYSTEM).driver)
    }
}
