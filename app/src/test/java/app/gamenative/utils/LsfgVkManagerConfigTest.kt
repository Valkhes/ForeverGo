package app.gamenative.utils

import app.gamenative.wow.touch.BatterySaver
import com.winlator.container.Container
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Which limit the guest layer gets in conf.toml: none where the host's Present pacer holds the game. */
@RunWith(RobolectricTestRunner::class)
class LsfgVkManagerConfigTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var container: Container
    private lateinit var config: File

    @Before
    fun setUp() {
        val root = tmp.newFolder("container")
        File(root, ".local/share/lsfg-vk").mkdirs()
        File(root, ".local/share/lsfg-vk/Lossless.dll").writeText("dll")
        config = File(root, ".config/lsfg-vk/conf.toml").apply { parentFile?.mkdirs() }
        container = Container("c1").apply {
            rootDir = root
            containerVariant = Container.BIONIC
            putExtra(LsfgVkManager.EXTRA_ARMED, "true")
            putExtra("fpsLimiterEnabled", "true")
            putExtra("fpsLimiterTarget", "35")
        }
    }

    private fun written(key: String) = config.readLines().single { it.startsWith("$key = ") }.substringAfter(" = ")

    private fun launch(backend: String, multiplier: Int): String {
        container.putExtra(LsfgVkManager.EXTRA_BACKEND, backend)
        container.putExtra(LsfgVkManager.EXTRA_MULTIPLIER, multiplier.toString())
        assertTrue(LsfgVkManager.writeConfig(container))
        return written("fps_limit")
    }

    private fun select(multiplier: Int): String {
        LsfgQuickMenuHelper.applySettings(container, LsfgQuickMenuHelper.Settings(multiplier, 0.8f, true))
        return written("fps_limit")
    }

    @Test
    fun launchLeavesTheLimitToTheHostOnlyAtNativeTwoTimesOrMore() {
        assertEquals("0", launch("native", 2))
        assertEquals("0", launch("native", 4))
        assertEquals("35", launch("native", 0))
        assertEquals("35", launch("legacy", 2))
        assertEquals("2", written("multiplier"))
        assertEquals("35", launch("legacy", 0))
    }

    @Test
    fun switchingGenerationInTheGameMovesTheLimitAndBack() {
        assertEquals("35", launch("native", 0))
        assertEquals("0", select(2))
        assertEquals("35", select(0))
        container.putExtra(LsfgVkManager.EXTRA_BACKEND, "legacy")
        assertEquals("35", select(2))
        // The player's own limit is never overwritten.
        assertEquals("35", container.getExtra("fpsLimiterTarget"))
    }

    @Test
    fun theLiveCapFollowsTheSameOwner() {
        val live = { LsfgVkManager.updateConfigAtRuntime(container, true, 2, 0.8f, true, fpsLimitOverride = 20) }
        launch("native", 2)
        assertTrue(live())
        assertEquals("0", written("fps_limit"))
        launch("legacy", 2)
        assertTrue(live())
        assertEquals("20", written("fps_limit"))
    }

    @Test
    fun failedInterpolationKeepsTheHostLimit() {
        assertEquals("0", launch("native", 2))
        // A DLL without usable shaders: native generation can't start.
        assertNull(LsfgVkManager.prepareNativeCache(RuntimeEnvironment.getApplication(), container))
        assertEquals("0", select(2))
        val native = LsfgVkManager.isNativeBackend(container)
        val route = BatterySaver.route(LsfgVkManager.fpsLimit(container), 0, true, LsfgVkManager.multiplier(container), native)
        assertEquals(BatterySaver.CapRoute(present = 35, shm = 35, hint = 0), route)
    }
}
