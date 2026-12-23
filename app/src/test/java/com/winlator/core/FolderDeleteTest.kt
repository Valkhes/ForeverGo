package com.winlator.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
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
