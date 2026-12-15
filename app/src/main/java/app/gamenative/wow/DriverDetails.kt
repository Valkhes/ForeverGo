package app.gamenative.wow

import java.time.LocalDate

/** Where a driver in Settings came from. Only a verified catalog download has a receipt. */
internal enum class DriverOrigin { BUNDLED, DOWNLOADED, IMPORTED, SYSTEM }

internal fun driverOrigin(driver: GraphicsDrivers.Driver, receipt: String?): DriverOrigin = when {
    driver.name == GraphicsDrivers.SYSTEM -> DriverOrigin.SYSTEM
    !driver.added -> DriverOrigin.BUNDLED
    receipt != null -> DriverOrigin.DOWNLOADED
    else -> DriverOrigin.IMPORTED
}

/** When a catalog build was released upstream, where that's known. */
internal fun releaseDate(build: String): LocalDate? = when (build) {
    "Turnip Gen8 V41", "Turnip v27.0.0-R4" -> LocalDate.of(2026, 12, 13)
    else -> null
}
