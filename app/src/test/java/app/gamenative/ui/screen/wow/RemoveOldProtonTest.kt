package app.gamenative.ui.screen.wow

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RemoveOldProtonTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var storage: File
    private lateinit var proton: File
    private lateinit var old: File

    @Before
    fun setUp() {
        storage = tmp.newFolder("storage")
        write(File(storage, "DCIM/photo.jpg"))
        write(File(storage, "Download/Holiday/a.jpg"))
        proton = File(storage, "app/proton")
        old = File(proton, "proton-11.0-90624-arm64ec")
        write(File(proton, "proton-11.0-3-arm64ec/profile.json"))
    }

    @Test
    fun removesOldProtonFoldersWithoutFollowingTheirLinks() {
        plantOldProton()

        removeOldProton(proton)

        assertOnlyTheOldFolderIsGone()
    }

    @Test
    fun aDeleteStoppedAnywhereCanStartAgain() {
        plantOldProton()
        val total = deleteOrder().size
        for (stoppedAfter in 1 until total) {
            plantOldProton()
            deleteOrder().take(stoppedAfter).forEach { Files.delete(it.toPath()) }

            removeOldProton(proton)

            assertOnlyTheOldFolderIsGone()
        }
    }

    /** Links as in a Wine base. [storage] stands in for `/`: a link to the real one would put this machine at risk if the code broke. */
    private fun plantOldProton() {
        for (wine in listOf("base_prefix/.wine", "base_prefix/.staging/.wine")) {
            write(File(old, "$wine/drive_c/windows/win.ini"))
            val drives = File(old, "$wine/dosdevices").apply { mkdirs() }
            val links = mapOf(
                "c:" to File("../drive_c"),
                "d:" to File(storage, "Download"),
                "e:" to File(storage, "missing"),
                "f:" to File(".."),
                "g:" to proton,
                "l:" to File("l:"),
                "z:" to storage,
            )
            for ((name, target) in links) {
                val link = File(drives, name).toPath()
                if (!Files.isSymbolicLink(link)) Files.createSymbolicLink(link, target.toPath())
            }
        }
        write(File(old, "bin/wine"))
    }

    /** Everything in [old], children first. */
    private fun deleteOrder() = Files.walk(old.toPath()).use { paths -> paths.map { it.toFile() }.toList().reversed() }

    private fun assertOnlyTheOldFolderIsGone() {
        assertFalse(old.exists())
        assertTrue(File(proton, "proton-11.0-3-arm64ec/profile.json").isFile)
        listOf("DCIM/photo.jpg", "Download/Holiday/a.jpg").forEach { assertEquals("keep", File(storage, it).readText()) }
    }

    private fun write(file: File) = file.apply { parentFile!!.mkdirs() }.writeText("keep")
}
