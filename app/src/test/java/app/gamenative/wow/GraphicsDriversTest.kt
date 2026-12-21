package app.gamenative.wow

import app.gamenative.ui.screen.wow.GpuProfile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphicsDriversTest {
    private val dir: File = Files.createTempDirectory("drivers").toFile()

    @After
    fun cleanUp() {
        dir.deleteRecursively()
    }

    /** Entry bodies are a ByteArray or text. */
    private fun zip(vararg entries: Pair<String, Any>): ByteArrayInputStream {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            entries.forEach { (name, body) ->
                z.putNextEntry(ZipEntry(name))
                z.write(if (body is ByteArray) body else body.toString().toByteArray())
                z.closeEntry()
            }
        }
        return ByteArrayInputStream(out.toByteArray())
    }

    private fun picked(library: ByteArray, device: DriverDevice, metadata: String = meta("Picked")) = GraphicsDrivers.import(
        dir, zip("meta.json" to metadata, "libvulkan_freedreno.so" to library), GpuProfile.ADRENO_740, device,
    ).first

    private fun meta(name: String, library: String = "libvulkan_freedreno.so") =
        """{"name":"$name","libraryName":"$library","driverVersion":"25.1"}"""

    /** [fakeLibrary] followed by [payload], with its one loadable segment covering the whole file. */
    private fun elf(payload: String = "driver", change: ByteBuffer.() -> Unit = {}): ByteArray {
        val bytes = fakeLibrary() + payload.toByteArray()
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putLong(64 + 32, bytes.size.toLong()).change()
        return bytes
    }

    /** Libraries with a missing, cut off or impossible part that shows in the headers. */
    private fun damaged(): Map<String, ByteArray> = mapOf(
        "empty" to ByteArray(0),
        "text" to "elf".toByteArray(),
        "bad magic" to elf { putInt(0, 0) },
        "header only" to elf().copyOf(64),
        "cut program header" to elf().copyOf(100),
        "last byte missing" to elf().let { it.copyOf(it.size - 1) },
        "not a shared object" to elf { putShort(16, 2.toShort()) },
        "small program headers" to elf { putShort(54, 32.toShort()) },
        "no program headers" to elf { putShort(56, 0.toShort()) },
        "more program headers than fit" to elf { putShort(56, 2.toShort()) },
        "65535 program headers" to elf { putShort(56, (-1).toShort()) },
        "negative table offset" to elf { putLong(32, -1L) },
        "overflowing table offset" to elf { putLong(32, Long.MAX_VALUE) },
        "no load segment" to elf { putInt(64, 2) },
        "negative segment offset" to elf { putLong(64 + 8, -1L) },
        "overflowing segment offset" to elf { putLong(64 + 8, Long.MAX_VALUE) },
        "negative segment size" to elf { putLong(64 + 32, -1L) },
        "overflowing segment size" to elf { putLong(64 + 8, 1L).putLong(64 + 32, Long.MAX_VALUE) },
    )

    @Test
    fun mismatchedDriversAreRejectedBeforeWritingOrSelectingThem() {
        val gpu = GpuProfile.forRenderer("Mali-G715", 34)
        fun turnip() = zip("meta.json" to meta("Old-driver"), "libvulkan_freedreno.so" to elf())
        assertEquals(GraphicsDrivers.ImportResult.INCOMPATIBLE, GraphicsDrivers.import(dir, turnip(), gpu).first)
        assertFalse(File(dir, "Old-driver").exists())
        assertEquals(GraphicsDrivers.ImportResult.OK, GraphicsDrivers.import(dir, turnip()).first)
        assertEquals(GraphicsDrivers.SYSTEM, GraphicsDrivers.applyTo(dir, gpu, "Old-driver").driver)
        val panvk = zip("meta.json" to meta("Mali-driver", PanVk.LIBRARY), PanVk.LIBRARY to elf())
        assertEquals(GraphicsDrivers.ImportResult.INCOMPATIBLE, GraphicsDrivers.import(dir, panvk, GpuProfile.ADRENO_740).first)
    }

    @Test
    fun addsADriverUnderItsMetaName() {
        val (result, name) = GraphicsDrivers.import(dir, zip("meta.json" to meta("Turnip-v25"), "libvulkan_freedreno.so" to elf()))
        assertEquals(GraphicsDrivers.ImportResult.OK, result)
        assertEquals("Turnip-v25", name)
        assertTrue(File(dir, "Turnip-v25/libvulkan_freedreno.so").isFile)
        val added = GraphicsDrivers.list(dir).single { it.added }
        assertEquals("Turnip-v25", added.name)
        assertEquals("25.1", added.version)
        assertFalse(File(dir, ".import").exists())
    }

    @Test
    fun acceptsADriverInsideOneFolder() {
        val (result, name) = GraphicsDrivers.import(dir, zip("pack/meta.json" to meta("Folder-driver"), "pack/libvulkan_freedreno.so" to elf()))
        assertEquals(GraphicsDrivers.ImportResult.OK, result)
        assertTrue(File(dir, "$name/meta.json").isFile)
    }

    @Test
    fun refusesZipsThatAreNotDrivers() {
        listOf(
            zip("readme.txt" to "hi"),
            zip("meta.json" to meta("No-library")),
            zip("meta.json" to meta("../escape"), "libvulkan_freedreno.so" to elf()),
            zip("meta.json" to meta("Sub", "../lib.so"), "libvulkan_freedreno.so" to elf()),
            zip("meta.json" to meta("Nested", "sub/lib.so"), "sub/lib.so" to elf()),
            zip("meta.json" to meta("Padded", " lib.so"), " lib.so" to elf()),
            zip("../outside.so" to elf(), "meta.json" to meta("Slip"), "libvulkan_freedreno.so" to elf()),
        ).forEach { assertEquals(GraphicsDrivers.ImportResult.NOT_A_DRIVER, GraphicsDrivers.import(dir, it).first) }
        assertFalse(File(dir.parentFile, "outside.so").exists())
        assertTrue(GraphicsDrivers.list(dir).none { it.added })
    }

    @Test
    fun boundsWhatAnArchiveCanMakeTheImporterReadOrWrite() {
        val padded = """{"name":"Big","libraryName":"libvulkan_freedreno.so","pad":"${"x".repeat(100_000)}"}"""
        val big = zip("meta.json" to padded, "libvulkan_freedreno.so" to elf())
        assertEquals(GraphicsDrivers.ImportResult.TOO_LARGE, GraphicsDrivers.import(dir, big).first)
        // A folder entry carrying data, a second entry for the same path, and a very deep path.
        val into = File(dir, "unpacked")
        listOf(
            zip("pack/" to ByteArray(1000), "meta.json" to meta("Dir"), "libvulkan_freedreno.so" to elf()),
            zip("meta.json" to meta("First"), "./meta.json" to meta("Second"), "libvulkan_freedreno.so" to elf()),
            zip("meta.json" to meta("Deep"), "libvulkan_freedreno.so" to elf(), "${"d/".repeat(20)}x" to "x"),
        ).forEach {
            into.deleteRecursively()
            assertEquals(false, GraphicsDrivers.unpack(it, into.apply { mkdirs() }))
        }
    }

    @Test
    fun anInstalledDriverWithHugeMetadataIsNotRead() {
        File(dir, "Huge").mkdirs()
        File(dir, "Huge/meta.json").writeText("""{"name":"Huge","libraryName":"lib.so","pad":"${"x".repeat(100_000)}"}""")
        File(dir, "Huge/lib.so").writeBytes(elf())
        assertTrue(GraphicsDrivers.list(dir).none { it.name == "Huge" })
    }

    @Test
    fun keepsBuiltInDriversFromBeingReplacedOrRemoved() {
        val builtIn = GraphicsDrivers.BUILT_IN.first()
        assertEquals(
            GraphicsDrivers.ImportResult.NAME_TAKEN,
            GraphicsDrivers.import(dir, zip("meta.json" to meta(builtIn), "libvulkan_freedreno.so" to elf())).first,
        )
        File(dir, builtIn).mkdirs()
        assertFalse(GraphicsDrivers.remove(dir, builtIn))
        assertTrue(File(dir, builtIn).isDirectory)
    }

    @Test
    fun removesOnlyAnAddedDriverFolder() {
        GraphicsDrivers.import(dir, zip("meta.json" to meta("Gone"), "libvulkan_freedreno.so" to elf()))
        assertFalse(GraphicsDrivers.remove(dir, ".."))
        assertFalse(GraphicsDrivers.remove(dir, ""))
        assertTrue(GraphicsDrivers.remove(dir, "Gone"))
        assertFalse(File(dir, "Gone").exists())
        assertTrue(dir.isDirectory)
    }

    @Test fun sameNameKeepsDifferentVersionsAndBinariesWithoutDuplicates() {
        val name = "T".repeat(80)
        fun add(data: String, version: String = "25.1") = GraphicsDrivers.import(dir, zip(
            "meta.json" to meta(name).replace("25.1", version), "libvulkan_freedreno.so" to elf(data),
        )).second!!
        assertEquals(name, add("first"))
        val other = add("second")
        val newer = add("first", "25.2")
        assertEquals(3, setOf(name, other, newer).size)
        assertEquals(other, add("second"))
        assertEquals(3, GraphicsDrivers.list(dir).count { it.added })
        assertArrayEquals(elf("first"), File(dir, "$name/libvulkan_freedreno.so").readBytes())
        assertTrue(GraphicsDrivers.remove(dir, name))
        assertEquals(other, add("second"))
        assertEquals(other, GraphicsDrivers.applyTo(dir, GpuProfile.ADRENO_8XX, other).driver)
        assertEquals(2, GraphicsDrivers.list(dir).count { it.added })
    }

    @Test fun refusesKnownWrongGenerationEvenOnManualImport() {
        val build = "Turnip Gen8 V41"
        val input = zip("meta.json" to meta(build), "libvulkan_freedreno.so" to elf())
        assertEquals(GraphicsDrivers.ImportResult.INCOMPATIBLE, GraphicsDrivers.import(dir, input, GpuProfile.ADRENO_740).first)
        assertFalse(File(dir, build).exists())
    }

    @Test fun pickedZipsMustFitTheDevice() {
        val phone = DriverDevice(api = 34, pageSize = 4096)
        val needsNewer = meta("Picked").replace("{", """{"minApi":35,""")
        assertEquals(GraphicsDrivers.ImportResult.NEEDS_NEWER_ANDROID, picked(fakeLibrary(), phone, needsNewer))
        assertEquals(GraphicsDrivers.ImportResult.WRONG_ARCHITECTURE, picked(fakeLibrary(machine = 62), phone))
        assertEquals(GraphicsDrivers.ImportResult.WRONG_PAGE_SIZE, picked(fakeLibrary(alignment = 4096), phone.copy(pageSize = 16384)))
        assertEquals(GraphicsDrivers.ImportResult.NOT_A_DRIVER, picked("elf".toByteArray(), phone))
        assertTrue(dir.listFiles().orEmpty().isEmpty())
        assertEquals(GraphicsDrivers.ImportResult.OK, picked(fakeLibrary(alignment = 4096), phone))
    }

    @Test fun refusesADamagedLibraryWithOrWithoutADevice() {
        for ((problem, library) in damaged()) {
            for (device in listOf(null, DriverDevice(35, 16384), DriverDevice(0, 0))) {
                val input = zip("meta.json" to meta("Damaged"), "libvulkan_freedreno.so" to library)
                assertEquals(
                    "$problem on $device",
                    GraphicsDrivers.ImportResult.NOT_A_DRIVER to null,
                    GraphicsDrivers.import(dir, input, GpuProfile.ADRENO_8XX, device),
                )
            }
        }
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }

    @Test fun aLibraryDamagedAfterInstallFallsBackToAutomatic() {
        val gpu = GpuProfile.ADRENO_8XX
        GraphicsDrivers.import(dir, zip("meta.json" to meta("Turnip-v25"), "libvulkan_freedreno.so" to elf()), gpu)
        val library = File(dir, "Turnip-v25/libvulkan_freedreno.so")
        for ((problem, bytes) in damaged()) {
            library.writeBytes(bytes)
            assertEquals(problem, gpu, GraphicsDrivers.applyTo(dir, gpu, "Turnip-v25"))
            // Still listed as unusable, so the player can remove it.
            assertEquals(problem, listOf("Turnip-v25"), GraphicsDrivers.unusable(dir, gpu).map { it.name })
        }
        library.writeBytes(elf())
        assertEquals("Turnip-v25", GraphicsDrivers.applyTo(dir, gpu, "Turnip-v25").driver)
        assertTrue(GraphicsDrivers.unusable(dir, gpu).isEmpty())
        assertTrue(library.delete())
        assertEquals(gpu, GraphicsDrivers.applyTo(dir, gpu, "Turnip-v25"))
    }

    @Test fun anInstalledDriverCannotPointOutsideItsFolder() {
        val gpu = GpuProfile.ADRENO_8XX
        for (name in listOf("Good", "Edited")) {
            GraphicsDrivers.import(dir, zip("meta.json" to meta(name), "libvulkan_freedreno.so" to elf()), gpu)
            assertEquals(name, GraphicsDrivers.applyTo(dir, gpu, name).driver)
        }
        for (path in listOf("../Good/libvulkan_freedreno.so", "./libvulkan_freedreno.so", "..", ".", "")) {
            File(dir, "Edited/meta.json").writeText(meta("Edited", path))
            assertEquals(path, gpu, GraphicsDrivers.applyTo(dir, gpu, "Edited"))
        }
        File(dir, "Edited/meta.json").writeText("not json")
        assertEquals(gpu, GraphicsDrivers.applyTo(dir, gpu, "Edited"))
        assertEquals("Good", GraphicsDrivers.applyTo(dir, gpu, "Good").driver)
    }

    @Test fun patchedV32IsBundledForThe8xxAndNeverAutomatic() {
        val name = GraphicsDrivers.V32_FGFIX
        listOf(GpuProfile.ADRENO_8XX, GpuProfile.ADRENO_830, GpuProfile.ADRENO_840).forEach {
            // Nothing is unpacked until the first launch, but Settings already has to show the pick.
            assertEquals(it.label, name, GraphicsDrivers.applyTo(dir, it, name).driver)
            assertEquals(it.label, it, GraphicsDrivers.applyTo(dir, it, null))
        }
        listOf(GpuProfile.ADRENO_740, GpuProfile.ADRENO_85X, GpuProfile.QUEST, GpuProfile.forRenderer("Mali-G715", 34)).forEach {
            assertEquals(it.label, GraphicsDrivers.applyTo(dir, it, null), GraphicsDrivers.applyTo(dir, it, name))
        }
        assertTrue(GraphicsDrivers.list(dir).any { it.name == name && !it.added })
        val copy = zip("meta.json" to meta(name), "libvulkan_freedreno.so" to elf())
        assertEquals(GraphicsDrivers.ImportResult.NAME_TAKEN to name, GraphicsDrivers.import(dir, copy, GpuProfile.ADRENO_830))
    }

    @Test fun unusableDriversStayInstalledUntilRemoved() {
        GraphicsDrivers.import(dir, zip("meta.json" to meta("Turnip Gen8 V41"), "libvulkan_freedreno.so" to elf()))
        assertTrue(GraphicsDrivers.unusable(dir, GpuProfile.ADRENO_8XX).isEmpty())
        assertEquals(listOf("Turnip Gen8 V41"), GraphicsDrivers.unusable(dir, GpuProfile.ADRENO_740).map { it.name })
        assertTrue(File(dir, "Turnip Gen8 V41/meta.json").isFile)
    }

    /** Shaped like mali-panvk-27.0.0-devel-r11.zip. */
    private fun newerPanVk(library: ByteArray = elf("r11"), minApi: Int = 31) = zip(
        "meta.json" to """{"schemaVersion":1,"name":"$NEWER_PANVK","packageVersion":"14","vendor":"Mesa",""" +
            """"driverVersion":"Vulkan 1.3.370","minApi":$minApi,"libraryName":"${PanVk.LIBRARY}"}""",
        PanVk.LIBRARY to library,
        "NOTICE.txt" to "notice",
    )

    @Test fun addsANewerPanVkUnderItsOwnName() {
        val gpu = GpuProfile.forRenderer("Immortalis-G720", 34)
        val phone = DriverDevice(api = 34, pageSize = 4096)
        assertEquals(GraphicsDrivers.ImportResult.OK to NEWER_PANVK, GraphicsDrivers.import(dir, newerPanVk(), gpu, phone))
        assertArrayEquals(elf("r11"), File(dir, "$NEWER_PANVK/${PanVk.LIBRARY}").readBytes())
        assertEquals(listOf(NEWER_PANVK), GraphicsDrivers.list(dir).filter { it.added }.map { it.name })
        assertEquals(NEWER_PANVK, GraphicsDrivers.applyTo(dir, gpu, NEWER_PANVK).driver)
        assertEquals(GraphicsDrivers.SYSTEM, GraphicsDrivers.applyTo(dir, gpu, null).driver)
        assertEquals(GraphicsDrivers.ImportResult.OK to NEWER_PANVK, GraphicsDrivers.import(dir, newerPanVk(), gpu, phone))
        assertTrue(GraphicsDrivers.remove(dir, NEWER_PANVK))
    }

    @Test fun refusesANewerPanVkThatDoesNotFitAndSaysWhy() {
        val gpu = GpuProfile.forRenderer("Immortalis-G720", 34)
        val phone = DriverDevice(api = 34, pageSize = 16384)
        fun add(input: ByteArrayInputStream, on: GpuProfile = gpu) = GraphicsDrivers.import(dir, input, on, phone).first
        assertEquals(GraphicsDrivers.ImportResult.NEEDS_NEWER_ANDROID, add(newerPanVk(minApi = 35)))
        assertEquals(GraphicsDrivers.ImportResult.WRONG_ARCHITECTURE, add(newerPanVk(fakeLibrary(machine = 62))))
        assertEquals(GraphicsDrivers.ImportResult.WRONG_PAGE_SIZE, add(newerPanVk(fakeLibrary(alignment = 4096))))
        assertEquals(GraphicsDrivers.ImportResult.NOT_A_DRIVER, add(newerPanVk("elf".toByteArray())))
        // The same models as the bundled PanVK.
        for (renderer in listOf("Mali-T880", "Mali-G2-Ultra", "Xclipse 940", "Adreno (TM) 740")) {
            assertEquals(renderer, GraphicsDrivers.ImportResult.INCOMPATIBLE, add(newerPanVk(), GpuProfile.forRenderer(renderer, 34)))
        }
        // Upstream's Wayland build for another launcher, whose library is named like Turnip's.
        fun wayland() = zip("meta.json" to meta("PanVK Mali Wayland (Mesa 27.0.0-devel-f434375)", "libvulkan_freedreno_radv.so"),
            "libvulkan_freedreno_radv.so" to elf())
        for (profile in listOf(gpu, GpuProfile.ADRENO_740)) assertEquals(GraphicsDrivers.ImportResult.INCOMPATIBLE, add(wayland(), profile))
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }

    private companion object {
        const val NEWER_PANVK = "PanVK Mali Bifrost and Valhall (kbase) (Mesa 27.0.0-devel-f434375)"
    }
}
