package app.gamenative.wow.ui

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.children
import app.gamenative.PrefManager
import app.gamenative.R
import app.gamenative.utils.FakeDataStore
import app.gamenative.utils.installFakePrefManager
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

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w800dp-h360dp-land-mdpi")
class AppLanguageSectionTest {

    @Test
    fun openingLanguagePageAndSelectingLanguagePersistsBeforeApplyCallback() {
        runLostComposeDispatch()
        installFakePrefManager(FakeDataStore()).use {
            val savedAtApply = mutableListOf<String>()

            Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
                val activity = controller.setup().get()
                activity.setContent {
                    ForeverGoTheme {
                        var open by remember { mutableStateOf(false) }
                        Column(Modifier.fillMaxSize()) {
                            if (open) {
                                AppLanguagePage(
                                    onClose = { open = false },
                                    onLanguageApplied = {
                                        savedAtApply += PrefManager.appLanguage
                                    },
                                )
                            } else {
                                AppLanguageRow(onOpen = { open = true })
                            }
                        }
                    }
                }
                idle()

                val screen = activity.window.decorView
                val appLanguageTitle = activity.getString(R.string.fw_app_language)
                val systemDefaultLabel = activity.getString(R.string.fw_app_language_system)
                assertTrue(appLanguageTitle in screen.texts())
                assertTrue(systemDefaultLabel in screen.texts())
                assertFalse("Français" in screen.texts())

                // Tap compact row -> opens full-screen language picker page.
                screen.click(appLanguageTitle)
                assertTrue("Français" in screen.texts())
                assertTrue("English" in screen.texts())
                assertTrue("日本語" in screen.texts())

                // Select Français -> persists before apply callback and closes page.
                screen.click("Français")
                pumpUntil { savedAtApply.size == 1 }
                assertEquals(listOf("fr"), savedAtApply)
                assertEquals("fr", PrefManager.appLanguage)
                assertTrue("Français" in screen.texts())
                assertFalse("日本語" in screen.texts())

                // Re-open and tap already selected language -> no-op.
                screen.click(appLanguageTitle)
                screen.click("Français")
                idle()
                assertEquals(1, savedAtApply.size)

                // Switch back to System default.
                screen.click(systemDefaultLabel)
                pumpUntil { savedAtApply.size == 2 }
                assertEquals(listOf("fr", ""), savedAtApply)
                assertEquals("", PrefManager.appLanguage)
                assertTrue(systemDefaultLabel in screen.texts())
            }
            idle()
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))

    private fun pumpUntil(maxSteps: Int = 20, condition: () -> Boolean) {
        repeat(maxSteps) {
            if (condition()) return
            idle()
        }
        assertTrue("Condition was not met after $maxSteps looper ticks", condition())
    }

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
