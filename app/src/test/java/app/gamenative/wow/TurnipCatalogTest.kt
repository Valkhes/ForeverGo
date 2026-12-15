package app.gamenative.wow

import app.gamenative.ui.screen.wow.GpuProfile
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TurnipCatalogTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun offersOnlyMatchingFamiliesAndPageSizes() {
        fun names(profile: GpuProfile, size: Long = 4096) = TurnipCatalog.options(profile, size).map { it.name }
        assertEquals(listOf("arusiasotto", "StevenMXZ", "StevenMXZ"),
            TurnipCatalog.options(GpuProfile.ADRENO_8XX, 4096).map { it.source })
        val recent = listOf("Turnip Gen8 V38", "Turnip Gen8 V41")
        assertEquals(listOf("Turnip-V32-RP6sched") + recent, names(GpuProfile.ADRENO_8XX))
        assertEquals(recent, names(GpuProfile.ADRENO_8XX, 16384))
        assertEquals(recent, names(GpuProfile.ADRENO_8XX, -1))
        assertEquals(listOf("Rutabaga-26.10.10"), names(GpuProfile.ADRENO_85X))
        assertEquals(listOf("Turnip v27.0.0-R1", "Turnip v27.0.0-R4"), names(GpuProfile.ADRENO_740))
        assertEquals(names(GpuProfile.ADRENO_740), names(GpuProfile.ADRENO_750))
        // Other Adrenos run on the 740's settings, so they keep its builds too.
        listOf("Adreno", "Adreno (TM) 710", "Adreno (TM) 720", "Adreno (TM) 732").forEach {
            assertEquals(it, names(GpuProfile.ADRENO_740), names(GpuProfile.forRenderer(it, 34)))
        }
        listOf(GpuProfile.QUEST, GpuProfile.ADRENO_722, GpuProfile.forRenderer("Mali-G715", 34),
            GpuProfile.forRenderer("Xclipse 940", 34), GpuProfile.forRenderer("PowerVR", 34),
            GpuProfile.forRenderer("", 34)).forEach { assertTrue(names(it).isEmpty()) }
    }

    @Test fun gen8BuildsAreOnlyAcceptedOn8xx() {
        listOf(GpuProfile.ADRENO_8XX, GpuProfile.ADRENO_830, GpuProfile.ADRENO_840).forEach {
            assertTrue(it.label, TurnipCatalog.matchesProfile("Turnip Gen8 V41", it))
            assertFalse(it.label, TurnipCatalog.matchesProfile("Turnip v27.0.0-R4", it))
        }
    }

    @Test fun renderModesNeedTheReceiptOfTheSameBuild() {
        val gpu = GpuProfile.ADRENO_740
        val (r1, r4) = TurnipCatalog.options(gpu, 4096)
        fun supported(id: String, profile: GpuProfile = gpu) = TurnipCatalog.supportsRenderModes(temp.root, profile, id)
        fun receipt(id: String, text: String) =
            File(temp.root, id).apply { mkdirs() }.resolve(".forevergo-archive-sha256").writeText(text)

        // The bundled driver needs no receipt.
        assertTrue(supported(gpu.driver))
        for (id in listOf(r4.name, "${r4.name}-0123456789ab")) {
            assertFalse(id, supported(id))
            for (wrong in listOf("", "0".repeat(64), r1.sha256)) {
                receipt(id, wrong)
                assertFalse("$id $wrong", supported(id))
            }
            receipt(id, r4.sha256)
            assertTrue(id, supported(id))
            assertTrue(id, supported(id, GpuProfile.ADRENO_750))
            assertFalse(id, supported(id, GpuProfile.ADRENO_840))
        }
        // One install's receipt doesn't cover another, and a receipt doesn't make an unknown name a catalog build.
        assertFalse(supported("${r4.name}-ba9876543210"))
        receipt("My Turnip", r4.sha256)
        assertFalse(supported("My Turnip"))
    }

    @Test fun verifiesBeforeInstallingAndLimitsChunkedDownloads() {
        val expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertArrayEquals("abc".toByteArray(), TurnipCatalog.verified("abc".byteInputStream(), expected))
        assertNull(TurnipCatalog.verified("abd".byteInputStream(), expected))
        assertNull(TurnipCatalog.verified(ByteArrayInputStream(ByteArray(8388609)), expected))
        val bad = TurnipCatalog.options(GpuProfile.ADRENO_8XX, 4096).first().copy(url = "https://invalid.invalid")
        assertNull(TurnipCatalog.download(temp.root, GpuProfile.ADRENO_8XX, bad, 4096))
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    @Test fun realOneUiAndStandardBuildsHaveSameMetadataButRemainSelectable() {
        val path = System.getenv("FOREVERGO_DRIVER_FIXTURES")
        assumeTrue(!path.isNullOrBlank())
        val dir = temp.root
        val gpu = GpuProfile.ADRENO_750
        fun add(variant: String): String {
            val file = File(path, "Turnip_v27.0.0-R4$variant.zip")
            return file.inputStream().use { GraphicsDrivers.import(dir, it, gpu).second!! }
        }
        val base = add("")
        val samsung = add("-Oneui")
        assertNotEquals(base, samsung)
        assertEquals(base, add(""))
        assertEquals(samsung, add("-Oneui"))
        assertEquals(2, GraphicsDrivers.list(dir).count { it.added })
        assertEquals(samsung, GraphicsDrivers.applyTo(dir, gpu, samsung).driver)
        assertTrue(GraphicsDrivers.remove(dir, samsung))
        assertEquals(base, GraphicsDrivers.applyTo(dir, gpu, base).driver)
    }

    /** Optional offline fixture run. Point FOREVERGO_DRIVER_FIXTURES at the original GitHub assets. */
    @Test fun realArchivesCanBeInstalledSelectedAndRemovedIndependently() {
        val path = System.getenv("FOREVERGO_DRIVER_FIXTURES")
        assumeTrue(!path.isNullOrBlank())
        val dir = temp.root
        for (profile in listOf(GpuProfile.ADRENO_740, GpuProfile.ADRENO_8XX, GpuProfile.ADRENO_85X)) {
            val builds = TurnipCatalog.options(profile, 4096)
            for (build in builds) {
                val archive = File(path, build.url.substringAfterLast('/'))
                val data = archive.inputStream().use { TurnipCatalog.verified(it, build.sha256) }!!
                assertEquals(GraphicsDrivers.ImportResult.OK to build.name, GraphicsDrivers.import(dir, data.inputStream(), profile))
            }
            assertEquals(profile, GraphicsDrivers.applyTo(dir, profile, null))
            for (build in builds) {
                assertEquals(build.name, GraphicsDrivers.applyTo(dir, profile, build.name).driver)
                assertTrue(GraphicsDrivers.remove(dir, build.name))
                assertEquals(profile, GraphicsDrivers.applyTo(dir, profile, build.name))
            }
        }
    }

    @Test fun optionalLiveDownloadsMatchCatalogAndIssueReceipts() {
        assumeTrue(System.getenv("FOREVERGO_TEST_DRIVER_DOWNLOADS") == "1")
        for (profile in listOf(GpuProfile.ADRENO_740, GpuProfile.ADRENO_8XX, GpuProfile.ADRENO_85X)) {
            for (build in TurnipCatalog.options(profile, 4096)) {
                val name = TurnipCatalog.download(temp.root, profile, build, 4096)
                assertEquals(build.name, name)
                assertEquals(build.sha256, TurnipCatalog.installed(temp.root, name!!))
                assertEquals(profile, GraphicsDrivers.applyTo(temp.root, profile, null))
            }
        }
    }
}
