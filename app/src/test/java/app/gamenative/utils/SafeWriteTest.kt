package app.gamenative.utils

import app.gamenative.wow.touch.TouchCVars
import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SafeWriteTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val folder by lazy { temp.newFolder("WTF") }
    private val file by lazy { File(folder, "Config.wtf").apply { writeText("old") } }

    @Test
    fun replacesTheFileAndLeavesNoSecondFile() {
        file.writeTextSafely("SET name \"é\"\n")
        assertEquals("SET name \"é\"\n", file.readText())

        File(folder, "new.txt").writeTextSafely("new")
        assertEquals(setOf("Config.wtf", "new.txt"), folder.list()!!.toSet())
    }

    @Test
    fun aWriteThatFailsLeavesTheOldFileWhole() {
        assertThrows(IOException::class.java) {
            file.writeSafely {
                it.write(1)
                throw IOException("full")
            }
        }
        assertEquals("old", file.readText())
        assertEquals(listOf("Config.wtf"), folder.list()!!.toList())
    }

    @Test
    fun copySafelyFromCopiesTheBytes() {
        val bytes = ByteArray(100_000) { it.toByte() }
        file.copySafelyFrom(temp.newFile("source").apply { writeBytes(bytes) })
        assertArrayEquals(bytes, file.readBytes())
    }

    @Test
    fun playerFilesAreNeverWrittenInPlace() {
        val src = listOf("src", "app/src").map { File(it, "main/java/app/gamenative") }.first { it.isDirectory }
        mapOf(
            "ui/screen/wow/WoWForeverScreen.kt" to "configWtf.writeText(",
            "wow/ui/AccountSettingsScreens.kt" to "configWtf.writeText(",
            "wow/touch/TouchAddonInstaller.kt" to "file.writeText(after",
            "wow/product/ProductConverter.kt" to "config.writeText(",
            "wow/LayoutBackup.kt" to "copyTo(File(wtf",
        ).forEach { (path, call) -> assertFalse("$path: $call", call in File(src, path).readText()) }
    }

    @Test
    fun cvarsGoThroughASecondFile() {
        val before = "SET maxFPSBk \"30\"\n"
        file.writeText(before)
        try {
            folder.setWritable(false)
            assumeTrue(runCatching { File(folder, "probe").createNewFile() }.isFailure)
            TouchCVars.override(folder, TouchCVars.ALWAYS, emptyMap())
            assertEquals(before, file.readText())
        } finally {
            folder.setWritable(true)
        }
    }
}
