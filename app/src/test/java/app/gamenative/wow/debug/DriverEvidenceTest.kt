package app.gamenative.wow.debug

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.gamenative.ui.screen.wow.ADRENO_8XX_DRIVER
import app.gamenative.ui.screen.wow.DEFAULT_DRIVER
import app.gamenative.wow.DriverKind
import app.gamenative.wow.GraphicsDrivers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DriverEvidenceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("driver_evidence", Context.MODE_PRIVATE)

    @Before
    fun clear() {
        prefs.edit().clear().commit()
    }

    private fun launch(driver: String, vararg lines: String) = launchOn(true, driver, *lines)

    private fun launchOn(adreno: Boolean, driver: String, vararg lines: String): String {
        DriverEvidence.start(context, driver, adreno)
        lines.forEach(DriverEvidence::observe)
        return DriverEvidence.summary(context).removePrefix("Vulkan driver in the last launch: ")
    }

    @Test
    fun reportsTheExpectedDriver() {
        assertEquals(
            "Mesa Turnip, as reported by DXVK (as expected)",
            launch(DEFAULT_DRIVER, "info:  DXVK: v2.4.1", "info:  Adreno (TM) 740:", "info:    Driver : turnip Mesa driver 26.3.2", "info:    Memory Heap[0]: "),
        )
        assertEquals("Mesa Turnip, as reported by DXVK (as expected)", launch(ADRENO_8XX_DRIVER, "Driver : turnip"))
        assertEquals("Mesa PanVK, as reported by DXVK (as expected)", launch(GraphicsDrivers.PANVK, "info:    Driver : panvk 27.0.0"))
        assertEquals("Mesa Turnip, as reported by DXVK (as expected)", launch(DEFAULT_DRIVER, "info:    Driver version : Turnip 26.3.2"))
    }

    @Test
    fun reportsAFallbackToTheDevicesDriver() {
        assertEquals(
            "Qualcomm Adreno, as reported by DXVK (expected Mesa Turnip)",
            launch(DEFAULT_DRIVER, "info:    Driver : Qualcomm Technologies Inc. Adreno Vulkan Driver 512.800.0"),
        )
        assertEquals("Arm Mali, as reported by DXVK (expected Mesa PanVK)", launch(GraphicsDrivers.PANVK, "info:    Driver : Mali-G715 44.1.0"))
    }

    /** Lines from a Galaxy S26 Ultra (Adreno 840), 2026-12-15: System, then Turnip Gen8 V41. */
    @Test
    fun seesThroughTheWrapperOnAdreno() {
        val system = "info:    Driver : Wrapper driver 0.842.19"
        val turnip = "info:    Driver : Wrapper driver 26.99.99"
        assertEquals("Qualcomm Adreno 0.842.19, as reported by DXVK (as expected)", launch(GraphicsDrivers.SYSTEM, system, system))
        assertEquals("Mesa Turnip 26.99.99, as reported by DXVK (as expected)", launch(GraphicsDrivers.V32_FGFIX, turnip, turnip))
        assertEquals("Qualcomm Adreno 0.842.19, as reported by DXVK (expected Mesa Turnip)", launch(ADRENO_8XX_DRIVER, system))
        assertEquals(
            "Mesa Turnip 26.99.99, as reported by DXVK (selected driver's family not known, so not compared)",
            launch("Turnip Gen8 V41", turnip),
        )
        // Arm's version numbers overlap Mesa's, so off Adreno the number is shown but not judged.
        assertEquals(
            "unverified (DXVK listed an unrecognized driver 26.99.99), expected Mesa PanVK",
            launchOn(false, GraphicsDrivers.PANVK, turnip),
        )
        assertEquals("unverified (DXVK listed an unrecognized driver)", launch("", "info:    Driver : Wrapper driver player@example.com"))
    }

    /** An added PanVK r11 on a Xiaomi 14T Pro, 2026-12-20; the launch had checked it. */
    @Test
    fun namesAnAddedPanVkBehindTheWrapper() {
        fun launch(adapter: String, version: String): String {
            DriverEvidence.start(context, "PanVK Mali (Mesa 27.0.0-devel)", false, DriverKind.PANVK)
            repeat(2) { listOf("info:  Wrapper($adapter):", "info:    Driver : Wrapper driver $version").forEach(DriverEvidence::observe) }
            return DriverEvidence.summary(context).removePrefix("Vulkan driver in the last launch: ")
        }
        assertEquals("Mesa PanVK 26.99.99, as reported by DXVK (as expected)", launch("PanVK-G720-Immortalis MC12", "26.99.99"))
        assertEquals("Mesa PanVK 26.99.99", DriverEvidence.observed(context))
        assertEquals("unverified (DXVK listed an unrecognized driver 44.1.0), expected Mesa PanVK", launch("Mali-G720-Immortalis MC12", "44.1.0"))
    }

    @Test
    fun comparesOnlyWithAKnownDriver() {
        for (driver in listOf("Turnip of unknown origin", "")) {
            assertEquals(
                "Mesa Turnip, as reported by DXVK (selected driver's family not known, so not compared)",
                launch(driver, "info:    Driver : turnip Mesa driver 26.3.2"),
            )
            assertEquals("unverified (no driver line from DXVK)", launch(driver))
        }
    }

    @Test
    fun missingEvidenceIsUnverified() {
        assertEquals("Vulkan driver in the last launch: unverified (no launch recorded)", DriverEvidence.summary(context))
        assertEquals("unverified (no driver line from DXVK), expected Mesa Turnip", launch(DEFAULT_DRIVER))
    }

    @Test
    fun adapterNamesAndBareVersionsAreNotEvidence() {
        assertEquals(
            "unverified (no driver line from DXVK), expected Mesa Turnip",
            launch(
                DEFAULT_DRIVER,
                "info:  Turnip Adreno (TM) 740:",
                "info:    Device name : turnip Adreno (TM) 740",
                "info:    Device name:     : NVIDIA GeForce GTX 480",
                "info:    Driver version : 26.3.2",
                "info:  Found device: PanVK-G715",
            ),
        )
        assertEquals(
            "Qualcomm Adreno, as reported by DXVK (expected Mesa Turnip)",
            launch(DEFAULT_DRIVER, "info:  Turnip Adreno (TM) 740:", "info:    Driver : Qualcomm Technologies Inc. Adreno Vulkan Driver 512.800.0"),
        )
    }

    @Test
    fun otherOutputIsIgnored() {
        assertEquals(
            "unverified (no driver line from DXVK), expected Mesa Turnip",
            launch(
                DEFAULT_DRIVER, "", "   ", "info:", "Driver", "Driver version", "Driver turnip", "Drivers : turnip",
                "say: Driver : turnip", "err:module:load Driver : turnip", "version=Turnip-WoW-26.3.2-kgsl",
            ),
        )
    }

    @Test
    fun unrecognizedDriversAreUnverified() {
        val expected = "unverified (DXVK listed an unrecognized driver), expected Mesa Turnip"
        for (name in listOf("", "NVIDIA 535.98", "turnipish 1.0", "not turnip", "26.3.2")) {
            assertEquals(name, expected, launch(DEFAULT_DRIVER, "info:    Driver : $name"))
        }
    }

    @Test
    fun severalDriversAreUnverified() {
        val turnip = "info:    Driver : turnip Mesa driver 26.3.2"
        assertEquals(
            "unverified (DXVK listed Mesa Turnip and software rendering), expected Mesa Turnip",
            launch(DEFAULT_DRIVER, turnip, "info:    Driver : llvmpipe 26.3.2", turnip),
        )
        assertEquals("Mesa Turnip, as reported by DXVK (as expected)", launch(DEFAULT_DRIVER, turnip, turnip))
    }

    @Test
    fun aNewLaunchClearsTheOldEvidence() {
        launch(DEFAULT_DRIVER, "info:    Driver : turnip Mesa driver 26.3.2")
        assertEquals("unverified (no driver line from DXVK), expected Mesa PanVK", launch(GraphicsDrivers.PANVK))
        assertEquals("unverified (no driver line from DXVK)", launchOn(false, GraphicsDrivers.SYSTEM))
    }

    @Test
    fun keepsAndShowsNothingFromTheLogOrTheDriversName() {
        val summary = launch(
            "Turnip player@example.com",
            "info:    Driver : turnip Mesa driver 26.3.2 player@example.com WTF/Account/126809765#1",
            "info:    Driver : hunter22 player@example.com",
            "info:    Device name : hunter22",
        )
        assertEquals("unverified (DXVK listed Mesa Turnip and an unrecognized driver)", summary)
        assertEquals(mapOf("launched" to true, "seen" to "TURNIP,UNRECOGNIZED"), prefs.all)
        val shown = summary + prefs.all
        for (secret in listOf("player", "126809765", "hunter22", "26.3.2")) assertFalse(secret, shown.contains(secret))
    }
}
