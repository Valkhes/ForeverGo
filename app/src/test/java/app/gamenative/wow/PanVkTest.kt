package app.gamenative.wow

import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.ui.screen.wow.graphicsDriverConfig
import app.gamenative.ui.screen.wow.graphicsEnvironment
import com.winlator.core.KeyValueSet
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PanVkTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun listedModelsUsePanVkOnAndroid12AndLater() {
        val chips = listOf("31", "51", "52", "71", "72", "76", "57", "68", "77", "78", "610", "710",
            "615", "715", "720", "925", "1-Ultra")
        for (chip in chips) {
            val gpu = GpuProfile.forRenderer("Mali-G$chip MC2", 31)
            assertTrue(chip, gpu.isMali && gpu.supported)
            assertEquals(chip, GraphicsDrivers.PANVK, gpu.driver)
            assertEquals("1280x720", gpu.screenSize)
        }
    }

    @Test fun rendererWinsOverChipAndBoardHints() {
        listOf("ARM Mali-G715 MC7", "immortalis-g720", "Mali G78 MP20", "mali_g57mc2", "MaliG52",
            "Immortalis-G925", "Mali-G1 Ultra MC12").forEach { name ->
            val gpu = GpuProfile.forRenderer(name, 36, "SM8850", "sun")
            assertEquals(name, GraphicsDrivers.PANVK, gpu.driver)
            assertEquals(name, gpu.label)
        }
    }

    @Test fun oldAndroidAndOtherMaliChipsNeverGetTurnip() {
        listOf("Mali-G78" to 30, "Mali-T880" to 33, "Mali-G2-Ultra" to 36,
            "Mali-G7200" to 35, "Mali-G52X" to 33, "Mali" to 31).forEach { (renderer, api) ->
            val gpu = GpuProfile.forRenderer(renderer, api)
            assertTrue(gpu.isMali)
            assertFalse(gpu.supported)
            assertEquals(GraphicsDrivers.SYSTEM, gpu.driver)
            assertEquals(gpu, GraphicsDrivers.applyTo(temp.root, gpu, GraphicsDrivers.PANVK))
        }
    }

    @Test fun unknownRenderersCannotSelectPanVk() {
        listOf("Xclipse 940", "PowerVR", "Unknown", "", "Somali-G78", "SwiftShader").forEach {
            val gpu = GpuProfile.forRenderer(it, 35, hardware = "samsung")
            assertFalse(gpu.isMali)
            assertFalse(gpu.supported)
            assertEquals(GraphicsDrivers.SYSTEM, gpu.driver)
        }
    }

    @Test fun snapdragonProfilesAndTheirDriversArePreserved() {
        mapOf(722 to GpuProfile.ADRENO_722, 740 to GpuProfile.ADRENO_740, 750 to GpuProfile.ADRENO_750,
            825 to GpuProfile.ADRENO_8XX, 830 to GpuProfile.ADRENO_830, 840 to GpuProfile.ADRENO_840,
            850 to GpuProfile.ADRENO_85X).forEach { (model, expected) ->
            val gpu = GpuProfile.forRenderer("Adreno (TM) $model", 35)
            assertEquals(expected, gpu)
            assertEquals(gpu, GraphicsDrivers.applyTo(temp.root, gpu, GraphicsDrivers.PANVK))
        }
        assertTrue(graphicsEnvironment(GpuProfile.ADRENO_8XX, "Samsung").contains("TU_DEBUG=noconform,sysmem"))
        assertTrue(graphicsEnvironment(GpuProfile.ADRENO_740, "Samsung").contains("FD_DEV_FEATURES="))
    }

    @Test fun automaticAndInvalidPicksUseTheVendorDriverAndPanVkStaysExplicit() {
        val gpu = GpuProfile.forRenderer("Mali-G68", 33)
        assertEquals(GraphicsDrivers.PANVK, gpu.driver)
        val system = GraphicsDrivers.applyTo(temp.root, gpu, String("System".toCharArray()))
        assertEquals(GraphicsDrivers.SYSTEM, system.driver)
        listOf(null, GpuProfile.ADRENO_740.driver, "Missing", "../escape", "").forEach {
            assertEquals("$it", system, GraphicsDrivers.applyTo(temp.root, gpu, it))
        }
        val panVk = GraphicsDrivers.applyTo(temp.root, gpu, GraphicsDrivers.PANVK)
        assertEquals(gpu, panVk)
        for (profile in listOf(panVk, system)) {
            val config = KeyValueSet(graphicsDriverConfig(profile))
            assertEquals(profile.driver, config.get("version"))
            assertTrue(config.getBoolean("mali", false))
            assertEquals("Device", config.get("gpuName"))
            assertEquals("auto", config.get("bcnEmulation"))
            val env = graphicsEnvironment(profile, "samsung")
            assertFalse(env.contains("TU_DEBUG") || env.contains("FD_DEV_FEATURES") || env.contains("MESA_VK_WSI_PRESENT_MODE"))
            assertTrue(env.contains("MESA_SHADER_CACHE_DISABLE=false"))
        }
    }

    @Test fun vendorFallbackDoesNotCountAsPanVk() {
        listOf(null, "", "Unknown", "Mali-G715", "Immortalis-G925", "Adreno 740").forEach {
            assertEquals(GraphicsDrivers.SYSTEM, PanVk.verifiedDriver(it))
        }
        assertEquals(GraphicsDrivers.PANVK, PanVk.verifiedDriver("PanVK-G720 MC12"))
    }

    @Test fun brokenArchiveCannotReplaceAnExistingFolder() {
        val folder = temp.newFolder(GraphicsDrivers.PANVK)
        val marker = File(folder, "existing").apply { writeText("old") }
        assertFalse(PanVk.install(temp.root) { "bad archive".byteInputStream() })
        assertEquals("old", marker.readText())
        assertFalse(File(temp.root, ".panvk-install").exists())
    }

    @Test fun upstreamPackageSelectsTheBundledDriverOnlyOnEligibleDevices() {
        val asset = File("src/main/assets/bundled_components", PanVk.ASSET)
        assumeTrue(asset.isFile)
        val gpu = GpuProfile.forRenderer("Mali-G78", 31)
        assertEquals(GraphicsDrivers.ImportResult.OK to GraphicsDrivers.PANVK,
            GraphicsDrivers.import(temp.root, asset.inputStream(), gpu))
        assertEquals(GraphicsDrivers.ImportResult.INCOMPATIBLE,
            GraphicsDrivers.import(temp.root, asset.inputStream(), GpuProfile.ADRENO_740).first)
        assertTrue(temp.root.listFiles().orEmpty().isEmpty())
    }

    @Test fun bundledArchiveInstallsReusesAndRepairsLibrary() {
        val asset = File("src/main/assets/bundled_components", PanVk.ASSET)
        // Unit-only CI checkouts do not include the binary components.
        assumeTrue(asset.isFile)
        assertTrue(PanVk.install(temp.root) { asset.inputStream() })
        assertTrue(PanVk.install(temp.root) { error("Unexpected re-extraction") })
        val library = File(temp.root, "${GraphicsDrivers.PANVK}/${PanVk.LIBRARY}")
        val size = library.length()
        assertTrue(size > 0)
        library.writeText("truncated")
        assertTrue(PanVk.install(temp.root) { asset.inputStream() })
        assertEquals(size, library.length())
        assertFalse(GraphicsDrivers.remove(temp.root, GraphicsDrivers.PANVK))
    }
}
