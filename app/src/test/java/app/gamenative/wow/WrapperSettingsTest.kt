package app.gamenative.wow

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.ui.keepLauncherOpen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WrapperSettingsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mali = GpuProfile.forRenderer("Mali-G715", 34)

    @Test
    fun olderPanVkChoiceCannotSkipConsent() {
        GraphicsDrivers.choose(context, GraphicsDrivers.PANVK)
        WrapperSettings.clearUnconfirmedDriver(context, mali)
        assertNull(GraphicsDrivers.chosen(context))
        assertEquals(GraphicsWrapper.AUTO, WrapperSettings.chosen(context))
        assertFalse(WrapperSettings.chooseDriver(context, mali, GraphicsDrivers.PANVK))
        assertNull(GraphicsDrivers.chosen(context))
    }

    @Test
    fun confirmationSurvivesWrapperChangesAndResetRevokesIt() {
        WrapperSettings.choose(context, GraphicsWrapper.GAMENATIVE)
        assertTrue(WrapperSettings.chooseDriver(context, mali, GraphicsDrivers.PANVK, confirmed = true))
        assertEquals(GraphicsWrapper.GAMENATIVE, WrapperSettings.chosen(context))
        WrapperSettings.choose(context, GraphicsWrapper.STANDARD)
        WrapperSettings.clearUnconfirmedDriver(context, mali)
        assertEquals(GraphicsWrapper.STANDARD, WrapperSettings.chosen(context))
        assertEquals(GraphicsDrivers.PANVK, GraphicsDrivers.chosen(context))

        WrapperSettings.reset(context, mali)
        assertNull(GraphicsDrivers.chosen(context))
        assertEquals(GraphicsWrapper.AUTO, WrapperSettings.chosen(context))
        GraphicsDrivers.choose(context, GraphicsDrivers.PANVK)
        WrapperSettings.clearUnconfirmedDriver(context, mali)
        assertNull(GraphicsDrivers.chosen(context))
    }

    @Test
    fun cancellingAnImportedMaliDriverPreservesSystem() {
        assertTrue(WrapperSettings.chooseDriver(context, mali, GraphicsDrivers.SYSTEM))
        assertFalse(WrapperSettings.chooseDriver(context, mali, "Custom Mali"))
        assertEquals(GraphicsDrivers.SYSTEM, GraphicsDrivers.chosen(context))
    }

    @Test
    fun missingImportedDriverDoesNotBlockAutomaticLaunch() {
        GraphicsDrivers.choose(context, "Removed driver")
        WrapperSettings.clearUnconfirmedDriver(context, GpuProfile.ADRENO_740)
        assertNull(GraphicsDrivers.chosen(context))
    }

    @Test
    fun onlyDefaultAdrenoSettingsAllowStartupToSkipTheLauncher() {
        val adreno = GpuProfile.ADRENO_740
        assertFalse(keepLauncherOpen(adreno, GraphicsWrapper.AUTO, null))
        assertTrue(keepLauncherOpen(adreno, GraphicsWrapper.STANDARD, null))
        assertTrue(keepLauncherOpen(adreno, GraphicsWrapper.GAMENATIVE, null))
        assertTrue(keepLauncherOpen(adreno, GraphicsWrapper.AUTO, GraphicsDrivers.SYSTEM))
        assertTrue(keepLauncherOpen(mali, GraphicsWrapper.AUTO, null))
        assertTrue(keepLauncherOpen(GpuProfile.forRenderer("Xclipse 940", 34), GraphicsWrapper.AUTO, null))
    }

    @Test
    fun advancedTuningAloneKeepsTheLauncherOpenUntilReset() {
        fun keepsOpen() = keepLauncherOpen(
            GpuProfile.ADRENO_740, GraphicsWrapper.AUTO, null, GraphicsTuning.snapshot(context).isNotEmpty(),
        )
        GraphicsTuning.reset(context)
        assertFalse(keepsOpen())
        GraphicsTuning.choose(context, GraphicsOption.RENDER, "gmem")
        assertTrue(keepsOpen())
        GraphicsTuning.reset(context)
        assertFalse(keepsOpen())
    }
}
