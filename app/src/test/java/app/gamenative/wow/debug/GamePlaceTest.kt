package app.gamenative.wow.debug

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class GamePlaceTest {
    private val shared = listOf(File("/storage/emulated/0"), File("/storage/12AB-34CD"))
    private val app = shared.map { File(it, "Android/data/app/files") }

    private fun place(path: String) = GamePlace.of(File(path), shared, app).toString()

    @Test fun eachKindOfPlace() {
        assertEquals("Shared storage (default folder)", place("/storage/emulated/0/WoW Forever"))
        assertEquals("Shared storage (custom folder)", place("/storage/emulated/0/Games/Mine"))
        assertEquals("Shared storage (default folder) on the SD card", place("/storage/12AB-34CD/WoW Forever"))
        assertEquals("App storage", place("/storage/emulated/0/Android/data/app/files/WoW Forever"))
        assertEquals("App storage on the SD card", place("/storage/12AB-34CD/Android/data/app/files/WoW Forever"))
    }

    @Test fun thePathIsNotInIt() {
        val json = GamePlace.of(File("/storage/emulated/0/Games/Elmer"), shared, app).json().toString()
        assertEquals(false, "Elmer" in json || "storage/" in json)
    }
}
