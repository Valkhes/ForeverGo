package com.winlator.core

import app.gamenative.BuildConfig
import app.gamenative.wow.install.FullDownloader
import app.gamenative.wow.install.GameData
import app.gamenative.wow.install.GameTransfer
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.regex.Pattern
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FolderDeleteTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val shared = FileUtils.shared

    @After
    fun restore() {
        FileUtils.shared = shared
    }

    @Test
    fun linksAreRemovedAndNeverFollowed() {
        val photo = File(tmp.newFolder("storage"), "photo.jpg").apply { writeText("keep") }
        val folder = tmp.newFolder("folder")
        val link = Files.createSymbolicLink(File(folder, "d:").toPath(), photo.parentFile!!.toPath()).toFile()

        assertFalse(FileUtils.clear(link))
        assertTrue(FileUtils.delete(folder))

        assertFalse(folder.exists())
        assertEquals("keep", photo.readText())
    }

    // Only the check: never a delete of a real root on the machine that runs this.
    @Test
    fun rootsAndPathsWithoutANameAreProtected() {
        val roots = listOf("/", "/storage", "/storage/BB49-0FF9", "/storage/emulated/0", "/mnt/media_rw/BB49-0FF9")
        (roots + listOf("", ".", "..", "/storage/BB49-0FF9/DCIM/.."))
            .forEach { assertTrue(it, FileUtils.isProtected(File(it))) }
        listOf("/storage/BB49-0FF9/WoW Forever", "/storage/emulated/0/Download", tmp.root.path)
            .forEach { assertFalse(it, FileUtils.isProtected(File(it))) }

        val inside = tmp.newFolder("parent", "inside")
        assertThrows(IOException::class.java) { FileUtils.deleteTree(File(inside, "..").toPath()) }
        assertTrue(inside.isDirectory)
    }

    @Test
    fun onSharedStorageOnlyTheAppsOwnFoldersAreDeleted() {
        val game = "/storage/emulated/0/WoW Forever"
        val appData = "/storage/emulated/0/Android/data/${BuildConfig.APPLICATION_ID}/files"
        listOf(
            "/storage/emulated/0/Download",
            "/storage/emulated/0/Download/Holiday/a.jpg",
            "/storage/emulated/0/Download/line\nbreak",
            "/storage/BB49-0FF9/DCIM",
            game,
            "$game/_forever_/WTF",
            "$game/_forever_/Interface/AddOns",
            appData,
            "$appData/WoW Forever/_forever_/WTF/Config.wtf",
            "/storage/emulated/0/Android/data/other.app/files/x",
            "/mnt/media_rw/BB49-0FF9/Music",
            "/sdcard/Download",
        ).forEach { assertTrue(it, FileUtils.isForeign(it)) }
        listOf(
            "$game/Data/foreverywhere-replaced",
            "/storage/BB49-0FF9/WoW Forever/_forever_/Interface/AddOns/Details",
            "$game.1a2b3c4d.copying/Data/data",
            "/storage/emulated/0/line\nbreak.1a2b3c4d.copying",
            "$appData/WoW Forever/Data/foreverywhere-cleared",
            "$appData/debug/app.log",
            "/data/user/0/${BuildConfig.APPLICATION_ID}/files/imagefs",
            tmp.root.path,
        ).forEach { assertFalse(it, FileUtils.isForeign(it)) }
    }

    @Test
    fun aDeleteThroughALinkIntoSharedStorageIsRefused() {
        val storage = sharedStorage()
        val file = File(storage, "Download/Holiday/a.jpg").apply { parentFile!!.mkdirs(); writeText("keep") }
        val folder = tmp.newFolder("folder")
        val drives = File(folder, "dosdevices").apply { mkdirs() }
        Files.createSymbolicLink(File(drives, "d:").toPath(), File(storage, "Download").toPath())

        assertFalse(FileUtils.delete(File(drives, "d:/Holiday")))
        assertEquals("keep", file.readText())

        assertTrue(FileUtils.delete(folder))
        assertEquals("keep", file.readText())
    }

    @Test
    fun aLinkedAddonFolderIsNotEmptiedIntoPhotos() {
        val storage = sharedStorage()
        val photo = File(storage, "DCIM/Camera/a.jpg").apply { parentFile!!.mkdirs(); writeText("keep") }
        val addOns = File(storage, "Game/_forever_/Interface/AddOns").apply { mkdirs() }
        val addon = Files.createSymbolicLink(File(addOns, "ForeverGo").toPath(), File(storage, "DCIM").toPath()).toFile()

        addon.listFiles()!!.forEach { FileUtils.delete(it) }
        assertEquals("keep", photo.readText())

        assertTrue(FileUtils.delete(addon))
        assertEquals("keep", photo.readText())
    }

    @Test
    fun theAllowedNamesAreTheOnesTheAppUses() {
        val data = listOf(GameData.CLEARING, FullDownloader.STAGING, FullDownloader.OLD).map { "/storage/emulated/0/Game/Data/$it" }
        (data + "/storage/emulated/0/Game.12345678${GameTransfer.SUFFIX}").forEach { assertFalse(it, FileUtils.isForeign(it)) }
    }

    @Test
    fun nothingElseDeletesFoldersRecursively() {
        val src = listOf("src", "app/src").map(::File).first { File(it, "main/java").isDirectory }
        val found = src.walk()
            .onEnter { !it.name.startsWith("test") && it.name != "androidTest" }
            .filter { it.extension in setOf("kt", "java") && it.name != "FileUtils.java" }
            .flatMap { file -> recursiveDeletes(file.readText().replace(Regex("//.*"), "")).map { "${file.name}: $it" } }
            .toList()
        val advice = "Delete folders only with com.winlator.core.FileUtils.delete or deleteTree, which never follow links"
        assertEquals(advice, emptyList<String>(), found)
    }

    @Test
    fun theScanFindsEveryKindOfRecursiveDelete() {
        listOf(
            "dir.deleteRecursively()",
            "FileUtils.deleteDirectory(dir)",
            "dir.walkBottomUp().forEach { it.delete() }",
            "Files.walk(dir).sorted(reverseOrder()).forEach(Files::delete)",
            "public FileVisitResult postVisitDirectory(Path dir, IOException e)",
            "exec(\"rm -rf \" + dir)",
            "private static boolean wipe(File dir) {\n    for (File file : dir.listFiles()) wipe(file);\n    return dir.delete();\n}",
            "fun File.wipe() {\n    listFiles()?.forEach { it.wipe() }\n    delete()\n}",
            "fun wipe(dir: File) {\n    dir.listFiles()?.forEach { wipe(it) }\n    dir.delete()\n}",
        ).forEach { assertTrue(it, recursiveDeletes(it).isNotEmpty()) }
    }

    private fun sharedStorage() = tmp.newFolder("storage").canonicalFile.also {
        FileUtils.shared = Pattern.compile(Pattern.quote(it.path) + "(/.*)?")
    }

    private val banned =
        Regex("""deleteRecursively|deleteDirectory|forceDelete|walkBottomUp|\bwalk\w*\(.*\bdelete|postVisitDirectory|\brm -|"rm"""")
    private val function = Regex("""\b(?:fun|private|public|protected|static)\b[^;={(\n]*?(\w+)\s*\(""")

    /** The banned calls in [code], and functions that list a folder, delete and call themselves. */
    private fun recursiveDeletes(code: String): List<String> {
        val starts = function.findAll(code).toList()
        val handWritten = starts.mapIndexedNotNull { i, start ->
            val name = start.groupValues[1]
            val body = code.substring(start.range.last, starts.getOrNull(i + 1)?.range?.first ?: code.length)
            val needed = listOf("""\b$name\(""", """\bdelete(IfExists)?\(""", """\b(listFiles\(|list\(\)|newDirectoryStream\()""")
            name.takeIf { needed.all { Regex(it).containsMatchIn(body) } }
        }
        return banned.findAll(code).map { it.value }.toList() + handWritten
    }
}
