package app.gamenative.wow.ui

import android.Manifest
import android.app.Application
import app.gamenative.ui.screen.wow.DXVK_STANDARD
import app.gamenative.ui.screen.wow.containerConfig
import app.gamenative.wow.GraphicsPlan
import app.gamenative.wow.product.WowProduct
import com.winlator.container.Container
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class GameMicrophoneTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun offUntilThePlayerTurnsItOn() = assertFalse(GameMicrophone.isOn(context))

    @Test fun theGameSeesOnlyItsOwnFolder() {
        val plan = GraphicsPlan("System", "wrapper", DXVK_STANDARD, "", "", "")
        assertEquals("G:/game", containerConfig(File("/game"), WowProduct.FOREVER, plan, "1280x720", false).getString("drives"))
    }

    @Test fun containerGetsTheMicrophoneOnlyWithTheSettingOnAndThePermission() {
        val plan = GraphicsPlan("System", "wrapper", DXVK_STANDARD, "", "", "")
        for ((on, granted) in listOf(true to true, true to false, false to true, false to false)) {
            GameMicrophone.setOn(context, on)
            shadowOf(context).run {
                if (granted) grantPermissions(Manifest.permission.RECORD_AUDIO) else denyPermissions(Manifest.permission.RECORD_AUDIO)
            }

            val micEnabled = GameMicrophone.opensAtLaunch(context)
            val config = containerConfig(File("/game"), WowProduct.FOREVER, plan, "1280x720", micEnabled)
            // A container from an earlier launch that had it on.
            val container = Container("wow_forever").apply { setMicEnabled(true) }
            container.loadData(config)

            assertEquals("on=$on granted=$granted", on && granted, config.getBoolean("micEnabled"))
            assertEquals("on=$on granted=$granted", on && granted, container.micEnabled)
        }
    }
}
