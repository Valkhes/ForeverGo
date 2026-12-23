package app.gamenative.wow.ui

import android.app.Application
import android.content.ClipboardManager
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.core.view.children
import app.gamenative.R
import app.gamenative.ui.screen.wow.ADRENO_8XX_DRIVER
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.GraphicsOption
import app.gamenative.wow.GraphicsSetup
import app.gamenative.wow.GraphicsTuning
import app.gamenative.wow.GraphicsWrapper
import app.gamenative.wow.RecoveryChoice
import app.gamenative.wow.RecoveryPrompt
import app.gamenative.wow.debug.DeviceTestReport
import app.gamenative.wow.resolveGraphics
import app.gamenative.wow.ui.theme.ForeverGoTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowDialog

/** Composes the real graphics settings on a landscape phone and reads them back through their semantics. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w800dp-h360dp-land-mdpi")
class GraphicsUiSmokeTest {
    // One test method: Compose keeps its main-thread dispatcher for the whole process, but Robolectric resets the looper between methods.
    @Test fun graphicsSettingsAndRecoveryRender() {
        runLostComposeDispatch()
        ShadowBuild.setManufacturer("samsung")
        val adreno = GpuProfile.ADRENO_830
        checkSettings(
            adreno, driver = null, driverTitle = R.string.fw_driver_v32,
            shown = listOf(R.string.fw_tuning_lrz, R.string.fw_tuning_ubwc, R.string.fw_tuning_shader_cache),
            hidden = listOf(R.string.fw_tuning_render, R.string.fw_tuning_texture_cache),
        )
        checkSettings(
            adreno, GraphicsDrivers.SYSTEM, R.string.fw_driver_phone,
            shown = listOf(R.string.fw_tuning_bcn, R.string.fw_tuning_shader_cache, R.string.fw_tuning_shader_hud),
            hidden = listOf(R.string.fw_tuning_lrz, R.string.fw_tuning_ubwc),
        )
        checkSettings(
            GpuProfile.forRenderer("Mali-G715", 34), GraphicsDrivers.PANVK, R.string.fw_panvk_experimental,
            shown = listOf(R.string.fw_tuning_panvk, R.string.fw_tuning_texture_cache, R.string.fw_tuning_shader_cache),
            hidden = listOf(R.string.fw_tuning_lrz, R.string.fw_tuning_ubwc),
        )
        checkSettings(
            GpuProfile.forRenderer("PowerVR C-Series CXTP-48-1536 MC1", 37), driver = null, driverTitle = R.string.fw_driver_phone,
            shown = listOf(R.string.fw_tuning_dxvk_choice, R.string.fw_tuning_dxvk_patched, R.string.fw_tuning_texture_cache, R.string.fw_tuning_shader_cache),
            hidden = listOf(R.string.fw_tuning_lrz, R.string.fw_tuning_ubwc),
            memory = R.string.fw_tuning_memory_1536 to "1536",
        )
        checkRecoveryDialog()
        checkDeviceTest()
    }

    private fun checkSettings(
        gpu: GpuProfile, driver: String?, driverTitle: Int, shown: List<Int>, hidden: List<Int>,
        memory: Pair<Int, String> = R.string.fw_tuning_memory_3072 to "3072",
    ) {
        val wrapper = GraphicsWrapper.AUTO
        render({ activity ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                NextLaunchSection(
                    gpu, resolveGraphics(activity, gpu, driver, wrapper), resolveGraphics(activity, gpu, null, wrapper), wrapper, driver,
                )
                AdvancedGraphicsSection(gpu, driver, wrapper)
            }
        }) { activity ->
            val screen = activity.window.decorView
            fun assertShown(text: String, expected: Boolean = true) =
                assertEquals("${gpu.label}, $driver: $text", expected, text in screen.texts())

            assertEquals(800, screen.width)
            // The argument only matters to the PanVK title, which holds the driver name.
            assertShown(activity.getString(driverTitle, driver))
            assertShown(activity.getString(R.string.fw_wrapper_automatic))
            assertShown(activity.getString(R.string.fw_tuning_memory), expected = false)

            screen.click(activity.getString(R.string.fw_fine_tuning))
            (shown + R.string.fw_tuning_memory).forEach { assertShown(activity.getString(it)) }
            assertShown(activity.getString(R.string.fw_tuning_dxvk_patched), expected = gpu.isPowerVr)
            hidden.forEach { assertShown(activity.getString(it), expected = false) }

            screen.click(activity.getString(memory.first))
            assertEquals(mapOf(GraphicsOption.MEMORY to memory.second), GraphicsTuning.load(activity))
            assertShown(activity.getString(R.string.fw_fine_tuning_changed, 1))

            // What Reset all does to this section.
            GraphicsTuning.reset(activity)
            idle()
            assertShown(activity.getString(R.string.fw_fine_tuning_changed, 1), expected = false)
            assertShown(activity.getString(R.string.fw_tuning_memory))
        }
    }

    private fun checkRecoveryDialog() {
        val prompt = RecoveryPrompt(
            failed = GraphicsSetup(GraphicsWrapper.AUTO, null, ADRENO_8XX_DRIVER, "", "720"),
            exits = 2,
            restore = GraphicsSetup(GraphicsWrapper.STANDARD, GraphicsDrivers.SYSTEM, GraphicsDrivers.SYSTEM, "", "1080"),
        )
        val picked = mutableListOf<RecoveryChoice>()
        render({ GraphicsRecoveryDialog(prompt) { picked += it } }) { activity ->
            val dialog = ShadowDialog.getLatestDialog()
            assertTrue("dialog is showing", dialog?.isShowing == true)
            val screen = dialog.window!!.decorView
            val texts = screen.texts()
            listOf(
                activity.getString(R.string.fw_recovery_title),
                activity.getString(R.string.fw_recovery_message, 2),
                activity.getString(R.string.fw_recovery_automatic),
                activity.getString(R.string.fw_recovery_system),
                activity.getString(R.string.fw_copy_diagnostics),
            ).forEach { assertTrue("$it in $texts", it in texts) }

            screen.click(activity.getString(R.string.fw_copy_diagnostics))
            val copied = activity.getString(R.string.fw_diagnostics_copied)
            repeat(100) {
                if (copied in screen.texts()) return@repeat
                Thread.sleep(50)
                idle()
            }
            assertTrue("$copied in ${screen.texts()}", copied in screen.texts())
            val clip = activity.getSystemService(ClipboardManager::class.java).primaryClip
            assertTrue("the diagnostics are on the clipboard", clip!!.getItemAt(0).text.contains("ForeverGo"))

            screen.click(activity.getString(R.string.fw_recovery_restore))
            screen.click(activity.getString(R.string.fw_recovery_keep))
            assertEquals(listOf(RecoveryChoice.RESTORE, RecoveryChoice.KEEP), picked)
        }
    }

    /** What's shown is what's copied, and picks are announced with their question. */
    private fun checkDeviceTest() {
        render({ DeviceTestPage(onClose = {}) }) { activity ->
            val screen = activity.window.decorView
            fun text(id: Int) = activity.getString(id)
            fun report() = screen.texts().firstOrNull { it.contains("Phone, chip or GPU") }
            repeat(100) {
                if (report() != null) return@repeat
                Thread.sleep(50)
                idle()
            }
            screen.click(text(R.string.fw_device_test_partly))
            screen.click(text(R.string.fw_device_test_hot))
            val notes = screen.nodes().first { SemanticsActions.SetText in it.config }
            notes.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("It froze, mail me@example.com"))
            idle()
            val shown = report()!!
            assertTrue(shown, shown.startsWith("Result — Partly\n"))
            assertTrue(shown, shown.contains("— It froze, mail [email]\n"))
            assertTrue(shown, shown.endsWith("Heat — Hot"))
            val partly = screen.nodes().first { text(R.string.fw_device_test_partly) in it.texts() }
            assertEquals(listOf("Result, Partly"), partly.config[SemanticsProperties.ContentDescription])
            assertTrue(partly.config[SemanticsProperties.Selected])

            val clipboard = activity.getSystemService(ClipboardManager::class.java)
            fun copied() = clipboard.primaryClip!!.getItemAt(0).text.toString()
            screen.click(text(R.string.fw_device_test_copy))
            assertEquals(shown, copied())
            screen.click(text(R.string.fw_device_test_copy_ai))
            assertEquals(DeviceTestReport.ASSISTANT_PROMPT + "\n\n" + shown, copied())
            assertTrue(DeviceTestReport.ASSISTANT_PROMPT in screen.texts())
        }
    }

    private fun render(content: @Composable (ComponentActivity) -> Unit, check: (ComponentActivity) -> Unit) {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            activity.setContent { ForeverGoTheme { content(activity) } }
            idle()
            check(activity)
        }
        idle()
    }

    /** Long enough for a state change to recompose and lay out again. */
    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))

    private fun View.composeRoot(): RootForTest? =
        this as? RootForTest ?: (this as? ViewGroup)?.children?.firstNotNullOfOrNull { it.composeRoot() }

    private fun View.nodes(): List<SemanticsNode> {
        fun tree(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap { tree(it) }
        return tree(checkNotNull(composeRoot()) { "no Compose content" }.semanticsOwner.rootSemanticsNode)
    }

    private fun SemanticsNode.texts() = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    private fun View.texts() = nodes().flatMap { it.texts() }

    private fun View.click(text: String) {
        val matches = nodes().filter { text in it.texts() && SemanticsActions.OnClick in it.config }
        assertFalse("nothing to click: $text in ${texts()}", matches.isEmpty())
        matches.first().config[SemanticsActions.OnClick].action!!.invoke()
        idle()
    }
}
