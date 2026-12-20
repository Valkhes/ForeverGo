package app.gamenative.wow.addons

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AddonArchiveTest {
    private lateinit var root: File
    private lateinit var addons: File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("archive").toFile()
        addons = File(root, "Interface/AddOns").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun zip(bytes: ByteArray) = TestZips.write(File(root, "in.zip"), bytes)

    /** Everything under [root] except the input zip. */
    private fun allFiles(): Set<String> = root.walkTopDown()
        .filter { it.isFile && it.name != "in.zip" }
        .map { it.relativeTo(root).invariantSeparatorsPath }
        .toSet()

    private fun assertNoLeftovers() {
        assertTrue(addons.listFiles()!!.none { it.name.startsWith(".") })
    }

    @Test
    fun rejectsZipSlip() {
        for (evil in listOf("../evil.lua", "Foo/../../evil.lua", "/abs/evil.lua", "C:/evil.lua", "Foo\\..\\..\\evil.lua")) {
            val before = allFiles()
            val file = zip(TestZips.text("Foo/Foo.toc" to "## Title: Foo", evil to "pwned"))
            val error = assertThrows(IOException::class.java) { AddonArchive.install(file, addons) }
            assertEquals("unsafe path", error.message)
            assertEquals("for $evil", before, allFiles())
            assertFalse(File(root, "evil.lua").exists())
            assertNoLeftovers()
        }
    }

    @Test
    fun unwrapsSingleRootFolder() {
        val file = zip(
            TestZips.text(
                "Questie-10.0/" to "",
                "Questie-10.0/Questie/Questie.toc" to "## Title: Questie",
                "Questie-10.0/Questie/core.lua" to "x",
                "Questie-10.0/Questie-Data/Questie-Data.toc" to "## Title: Data",
                "Questie-10.0/README.md" to "readme",
            ),
        )
        val folders = AddonArchive.install(file, addons)
        assertEquals(listOf("Questie", "Questie-Data"), folders)
        assertTrue(File(addons, "Questie/Questie.toc").isFile)
        assertTrue(File(addons, "Questie-Data/Questie-Data.toc").isFile)
        assertFalse(File(addons, "Questie-10.0").exists())
        assertNoLeftovers()
    }

    @Test
    fun singleAddonFolderIsNotUnwrapped() {
        val folders = AddonArchive.install(zip(TestZips.addon("Foo")), addons)
        assertEquals(listOf("Foo"), folders)
        assertTrue(File(addons, "Foo/Foo.toc").isFile)
    }

    @Test
    fun multiFolderZipReturnsAllFolders() {
        val file = zip(
            TestZips.text(
                "DBM-Core/DBM-Core.toc" to "## Title: DBM",
                "DBM-StatusBarTimers/DBM-StatusBarTimers.toc" to "## Title: Bars",
                "DBM-GUI/DBM-GUI.toc" to "## Title: GUI",
                "__MACOSX/DBM-Core/._DBM-Core.toc" to "junk",
            ),
        )
        assertEquals(listOf("DBM-Core", "DBM-GUI", "DBM-StatusBarTimers"), AddonArchive.install(file, addons))
        assertFalse(File(addons, "__MACOSX").exists())
        assertNoLeftovers()
    }

    @Test
    fun replacesExistingFolderAtomically() {
        val old = File(addons, "Foo").apply { mkdirs() }
        File(old, "Foo.toc").writeText("## Version: old")
        File(old, "stale.lua").writeText("stale")

        // A zip that breaks mid-extract: the second entry is truncated.
        val big = Random(1).nextBytes(200_000)
        val whole = TestZips.bytes(mapOf("Foo/Foo.toc" to "## Version: new".toByteArray(), "Foo/big.bin" to big))
        val broken = zip(whole.copyOf(whole.size / 2))
        assertThrows(IOException::class.java) { AddonArchive.install(broken, addons) }
        assertEquals("## Version: old", File(old, "Foo.toc").readText())
        assertTrue(File(old, "stale.lua").exists())
        assertNoLeftovers()

        // A good zip replaces the whole folder, dropping stale files.
        AddonArchive.install(zip(TestZips.text("Foo/Foo.toc" to "## Version: new")), addons)
        assertEquals("## Version: new", File(old, "Foo.toc").readText())
        assertFalse(File(old, "stale.lua").exists())
        assertNoLeftovers()
    }

    @Test
    fun emptyZipFails() {
        assertThrows(IOException::class.java) { AddonArchive.install(zip(TestZips.text("readme.txt" to "hi")), addons) }
        assertNoLeftovers()
    }

    @Test
    fun gitHubDownloadIsRenamedToItsToc() {
        // GitHub's "Download ZIP" wraps the add-on in "<repo>-<branch>", a folder name WoW won't load
        val file = zip(TestZips.text("HelloForever-main/HelloForever.toc" to "## Title: Hello", "HelloForever-main/core.lua" to "--"))
        assertEquals(listOf("HelloForever"), AddonArchive.install(file, addons))
        assertTrue(File(addons, "HelloForever/HelloForever.toc").isFile)
        assertTrue(File(addons, "HelloForever/core.lua").isFile)
        assertNoLeftovers()
    }

    @Test
    fun folderMatchingAFlavorTocKeepsItsName() {
        val file = zip(TestZips.text("Details/Details_Mainline.toc" to "## Title: Details", "Details/Details_Vanilla.toc" to "## Title: Details"))
        assertEquals(listOf("Details"), AddonArchive.install(file, addons))
    }

    @Test
    fun flavorSuffixIsDroppedWhenRenaming() {
        val file = zip(TestZips.text("Details-v1.2/Details_Mainline.toc" to "## Title: Details", "Details-v1.2/Details_Vanilla.toc" to "## Title: Details"))
        assertEquals(listOf("Details"), AddonArchive.install(file, addons))
    }

    @Test
    fun foreverOnlyTocKeepsTheFolderName() {
        // QuestieDB's Forever package ships only QuestieDB/QuestieDB_Forever.toc; Questie looks the addon up as "QuestieDB"
        val file = zip(TestZips.text("QuestieDB/QuestieDB_Forever.toc" to "## Title: QuestieDB", "QuestieDB/db.lua" to "--"))
        assertEquals(listOf("QuestieDB"), AddonArchive.install(file, addons))
        assertTrue(File(addons, "QuestieDB/QuestieDB_Forever.toc").isFile)
        assertFalse(File(addons, "QuestieDB_Forever").exists())
    }

    @Test
    fun addonNamedWithAVersionWordKeepsItsName() {
        // Real addons whose name ends in a version word (Bagnon_Forever, GridStatusRD_MoP) must not be cut
        val file = zip(
            TestZips.text(
                "Bagnon_Forever/Bagnon_Forever.toc" to "## Title: Bagnon Forever",
                "GridStatusRD_MoP/GridStatusRD_MoP.toc" to "## Title: GridStatusRD",
            ),
        )
        assertEquals(listOf("Bagnon_Forever", "GridStatusRD_MoP"), AddonArchive.install(file, addons))
    }

    @Test
    fun gitHubDownloadOfAnAddonNamedWithAVersionWordKeepsTheTocName() {
        val file = zip(TestZips.text("BLU_Forever-main/BLU_Forever.toc" to "## Title: BLU", "BLU_Forever-main/core.lua" to "--"))
        assertEquals(listOf("BLU_Forever"), AddonArchive.install(file, addons))
    }

    @Test
    fun tocAtTheRootIsInstalledUnderItsName() {
        val file = zip(TestZips.text("Foo.toc" to "## Title: Foo", "core.lua" to "--", "libs/Lib.lua" to "--"))
        assertEquals(listOf("Foo"), AddonArchive.install(file, addons))
        assertTrue(File(addons, "Foo/Foo.toc").isFile)
        assertTrue(File(addons, "Foo/libs/Lib.lua").isFile)
        assertNoLeftovers()
    }

    @Test
    fun macMetadataIsSkipped() {
        val file = zip(TestZips.text("Foo/Foo.toc" to "## Title: Foo", "Foo/._Foo.toc" to "x", "__MACOSX/Foo/._Foo.toc" to "x"))
        assertEquals(listOf("Foo"), AddonArchive.install(file, addons))
        assertEquals(setOf("Foo.toc"), File(addons, "Foo").list()!!.toSet())
        assertFalse(File(addons, "__MACOSX").exists())
    }

    /** [whole] with each central directory record changed by [change], which gets the record's offset. */
    private fun patchCentral(whole: ByteArray, change: ByteBuffer.(Int) -> Unit): ByteArray {
        val buffer = ByteBuffer.wrap(whole.copyOf()).order(ByteOrder.LITTLE_ENDIAN)
        (0 until whole.size - 4).filter { buffer.getInt(it) == 0x02014b50 }.forEach { buffer.change(it) }
        return buffer.array()
    }

    private fun installedFoo(): File = File(addons, "Foo").apply {
        mkdirs()
        File(this, "Foo.toc").writeText("## Version: old")
        File(this, "old.lua").writeText("works")
    }

    @Test
    fun anIncompleteOrDamagedArchiveNeverReplacesAWorkingAddon() {
        val old = installedFoo()
        val whole = TestZips.text("Foo/Foo.toc" to "## Version: new", "Foo/core.lua" to "-- new")
        val secondHeader = (1 until whole.size - 4).first { ByteBuffer.wrap(whole, it, 4).order(ByteOrder.LITTLE_ENDIAN).int == 0x04034b50 }
        listOf(
            "cut before its second entry" to whole.copyOf(secondHeader),
            "wrong CRC" to patchCentral(whole) { putInt(it + 16, getInt(it + 16) xor 1) },
            "shorter than it says" to patchCentral(whole) { putInt(it + 24, getInt(it + 24) + 1) },
            "longer than it says" to patchCentral(whole) { putInt(it + 24, getInt(it + 24) - 1) },
            "too large" to patchCentral(whole) { putInt(it + 24, Int.MAX_VALUE) },
            "too many entries" to TestZips.bytes((0..20_000).associate { "Foo/$it.lua" to ByteArray(0) } + ("Foo/Foo.toc" to ByteArray(0))),
        ).forEach { (case, bytes) ->
            assertThrows(case, IOException::class.java) { AddonArchive.install(zip(bytes), addons) }
            assertEquals(case, setOf("Foo.toc", "old.lua"), old.list()!!.toSet())
            assertNoLeftovers()
        }
    }

    @Test
    fun onlyFoldersWithATocAreInstalled() {
        val old = installedFoo()
        assertThrows(IOException::class.java) { AddonArchive.install(zip(TestZips.text("Foo/readme.txt" to "no addon")), addons) }
        assertEquals(setOf("Foo.toc", "old.lua"), old.list()!!.toSet())
        // A folder without a TOC next to an addon is extra content, never a replacement for an installed folder.
        val file = zip(TestZips.text("Bar/Bar.toc" to "## Title: Bar", "Foo/notes.txt" to "extra", "docs/readme.md" to "extra"))
        assertEquals(listOf("Bar"), AddonArchive.install(file, addons))
        assertEquals(setOf("Foo.toc", "old.lua"), old.list()!!.toSet())
        assertFalse(File(addons, "docs").exists())
        assertNoLeftovers()
    }
}
