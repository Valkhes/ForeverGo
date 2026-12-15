package app.gamenative.wow

import app.gamenative.R
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.ui.driverCaution
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DriverDetailsTest {
    @Test fun originSeparatesVerifiedDownloadsFromPlayerZips() {
        fun origin(name: String, added: Boolean, receipt: String? = null) =
            driverOrigin(GraphicsDrivers.Driver(name, "", added), receipt)
        assertEquals(DriverOrigin.SYSTEM, origin(GraphicsDrivers.SYSTEM, added = false))
        assertEquals(DriverOrigin.BUNDLED, origin(GraphicsDrivers.PANVK, added = false))
        assertEquals(DriverOrigin.DOWNLOADED, origin("Turnip Gen8 V41", added = true, receipt = "a".repeat(64)))
        assertEquals(DriverOrigin.IMPORTED, origin("Turnip Gen8 V41", added = true))
        assertEquals(DriverOrigin.BUNDLED, origin(GraphicsDrivers.V32_FGFIX, added = false))
    }

    @Test fun onlyKnownReleasesHaveADate() {
        val released = LocalDate.of(2026, 12, 13)
        assertEquals(released, releaseDate("Turnip Gen8 V41"))
        assertEquals(released, releaseDate("Turnip v27.0.0-R4"))
        listOf("Turnip Gen8 V38", "Turnip v27.0.0-R1", "Rutabaga-26.10.10").forEach { assertNull(it, releaseDate(it)) }
    }

    @Test fun cautionsCoverProfilesWithKnownTurnipProblems() {
        assertEquals(R.string.fw_selector_quest_caution, driverCaution(GpuProfile.QUEST))
        assertEquals(R.string.fw_selector_722_caution, driverCaution(GpuProfile.ADRENO_722))
        assertEquals(R.string.fw_selector_85x_caution, driverCaution(GpuProfile.ADRENO_85X))
        listOf(GpuProfile.ADRENO_740, GpuProfile.ADRENO_750, GpuProfile.ADRENO_8XX, GpuProfile.forRenderer("Mali-G715", 34))
            .forEach { assertNull(it.label, driverCaution(it)) }
    }
}
