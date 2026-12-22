package app.gamenative.utils

import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.FrameGeneration
import app.gamenative.wow.touch.BatterySaver
import com.winlator.container.Container
import com.winlator.core.envvars.EnvVars
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private fun setLimit(limit: Int) {
        container.putExtra("fpsLimiterTarget", limit)
        LsfgQuickMenuHelper.applySettings(container, LsfgQuickMenuHelper.readSettings(container))
    }

    /** At 2x or more one side paces: the layer on legacy, the Present pacer on native. */
    private fun assertOneOwner(limit: Int) {
        val native = LsfgVkManager.isNativeBackend(container)
        val route = BatterySaver.route(LsfgVkManager.fpsLimit(container), 0, true, LsfgVkManager.multiplier(container), native)
        assertEquals(if (native) "0" else "$limit", written("fps_limit"))
        assertEquals(if (native) limit else 0, route.present)
        assertEquals(if (native) "1" else LsfgVkManager.multiplier(container).toString(), written("multiplier"))
    }

    @Test
    fun switchingTheBackendInTheGameMovesTheLimit() {
        launch("native", 2)
        LsfgQuickMenuHelper.applyMode(container, backend = "legacy")
        assertOneOwner(35)
        setLimit(20)
        assertOneOwner(20)
        select(3)
        assertOneOwner(20)
        LsfgQuickMenuHelper.applyMode(container, backend = "native")
        assertOneOwner(20)
        setLimit(45)
        assertOneOwner(45)
        assertEquals(3, LsfgVkManager.multiplier(container))
    }

    private val manifest get() = File(container.rootDir, ".local/share/vulkan/implicit_layer.d/VkLayer_LS_frame_generation.json")

    private fun launchEnv(): EnvVars {
        manifest.apply { parentFile?.mkdirs() }.writeText("{}")
        return EnvVars().also { LsfgVkManager.applyLaunchEnv(container, it) }
    }

    @Test
    fun offAdrenoTheLayerIsOnlyLoadedForAStartOnLegacy() {
        launch("native", 2)
        assertTrue("Adreno loads it on native too", launchEnv().has("LSFG_CONFIG"))
        assertTrue(LsfgVkManager.layerLoaded)

        container.putExtra(LsfgVkManager.EXTRA_OTHER_GPU, "true")
        assertFalse(launchEnv().has("LSFG_CONFIG"))
        assertFalse(manifest.exists())
        assertFalse(LsfgVkManager.layerLoaded)

        launch("legacy", 2)
        assertTrue(launchEnv().has("LSFG_CONFIG"))
        assertTrue(manifest.exists())
        assertTrue(LsfgVkManager.runsLegacy(container))
        assertOneOwner(35)
    }

    @Test
    fun legacyPickedWithoutTheLayerWaitsForTheNextStartAndNativeKeepsRunning() {
        val context = RuntimeEnvironment.getApplication()
        container.putExtra(LsfgVkManager.EXTRA_OTHER_GPU, "true")
        launch("native", 2)
        launchEnv()
        LsfgQuickMenuHelper.applyBackend(context, container, "legacy")
        assertEquals("legacy", FrameGeneration.backend(context))
        assertFalse(LsfgVkManager.runsLegacy(container))
        assertTrue(LsfgVkManager.isNativeBackend(container))
        select(3)
        assertOneOwner(35)

        // The next start takes it over, and from there the game changes both ways.
        container.putExtra(LsfgVkManager.EXTRA_BACKEND, FrameGeneration.backendForStart(context, GpuProfile.forRenderer("Mali-G715", 34), "native"))
        LsfgVkManager.writeConfig(container)
        launchEnv()
        assertTrue(LsfgVkManager.runsLegacy(container))
        assertOneOwner(35)
        LsfgQuickMenuHelper.applyBackend(context, container, "native")
        assertFalse(LsfgVkManager.runsLegacy(container))
        assertOneOwner(35)
        LsfgQuickMenuHelper.applyBackend(context, container, "legacy")
        assertTrue(LsfgVkManager.runsLegacy(container))
        assertOneOwner(35)
    }

    @Test
    fun nativePickedWhileLegacyLsfgWaitsStartsLsfgInTheRunningGame() {
        val context = RuntimeEnvironment.getApplication()
        launch("legacy", 2)
        container.putExtra(LsfgVkManager.EXTRA_ENGINE, "zerofg")
        launchEnv()
        LsfgQuickMenuHelper.applyEngine(context, container, FrameGenEngine.LSFG)
        assertEquals(FrameGenEngine.ZEROFG, LsfgVkManager.engine(container))
        LsfgQuickMenuHelper.applyBackend(context, container, "native")
        assertEquals(FrameGenEngine.LSFG, LsfgVkManager.engine(container))
        assertOneOwner(35)
    }

    @Test
    fun theOtherEnginesRunInTheHostRendererWithoutTheDllOrTheLayer() {
        val context = RuntimeEnvironment.getApplication()
        val manifest = File(container.rootDir, ".local/share/vulkan/implicit_layer.d/VkLayer_LS_frame_generation.json")
        File(container.rootDir, ".local/share/lsfg-vk/Lossless.dll").delete()
        assertFalse(LsfgVkManager.isArmed(container))

        listOf(FrameGenEngine.ZEROFG, FrameGenEngine.WFG).forEach {
            container.putExtra(LsfgVkManager.EXTRA_ENGINE, it.key)
            assertTrue(LsfgVkManager.isArmed(container))
            assertFalse(LsfgVkManager.ensureRuntimeInstalled(context, container))
            container.putExtra(LsfgVkManager.EXTRA_BACKEND, "legacy")
            manifest.apply { parentFile?.mkdirs() }.writeText("{}")
            assertFalse(LsfgVkManager.applyLaunchEnv(container, EnvVars()))
            assertFalse(manifest.exists())
            assertTrue(LsfgVkManager.isNativeBackend(container))
            assertNull(LsfgVkManager.prepareNativeCache(context, container))
        }
    }

    @Test
    fun switchingTheEngineInTheGameSilencesTheLayerAndOnlyWaitsForOneThatIsNotLoaded() {
        val context = RuntimeEnvironment.getApplication()
        launch("legacy", 3)
        LsfgVkManager.applyLaunchEnv(container, EnvVars())
        LsfgQuickMenuHelper.applyEngine(context, container, FrameGenEngine.ZEROFG)
        assertEquals(FrameGenEngine.ZEROFG, LsfgVkManager.engine(container))
        assertEquals("1", written("multiplier"))
        assertOneOwnerIsTheHost()
        LsfgQuickMenuHelper.applyEngine(context, container, FrameGenEngine.LSFG)
        assertEquals("3", written("multiplier"))

        // Started with ZeroFG the layer isn't there, so legacy LSFG is saved for the next start.
        container.putExtra(LsfgVkManager.EXTRA_ENGINE, "zerofg")
        LsfgVkManager.applyLaunchEnv(container, EnvVars())
        LsfgQuickMenuHelper.applyEngine(context, container, FrameGenEngine.LSFG)
        assertEquals(FrameGenEngine.ZEROFG, LsfgVkManager.engine(container))
        assertEquals(FrameGenEngine.LSFG, FrameGeneration.engine(context))
        container.putExtra(LsfgVkManager.EXTRA_BACKEND, "native")
        LsfgQuickMenuHelper.applyEngine(context, container, FrameGenEngine.LSFG)
        assertEquals(FrameGenEngine.LSFG, LsfgVkManager.engine(container))
    }

    private fun assertOneOwnerIsTheHost() {
        assertEquals("0", written("fps_limit"))
        val native = LsfgVkManager.isNativeBackend(container)
        assertEquals(35, BatterySaver.route(35, 0, true, LsfgVkManager.multiplier(container), native).present)
    }

    @Test
    fun theBackendAndThePresentModeLeaveEachOtherAlone() {
        launch("legacy", 2)
        LsfgQuickMenuHelper.applyMode(container, presentMode = "fifo")
        assertEquals("\"fifo\"", written("experimental_present_mode"))
        assertEquals("legacy", LsfgVkManager.backend(container))
        LsfgQuickMenuHelper.applyMode(container, backend = "native")
        assertEquals("fifo", LsfgVkManager.presentMode(container))
    }

    @Test
    fun aFailedWriteKeepsTheBackendAndThePresentMode() {
        launch("legacy", 2)
        // The rename can't replace a directory that isn't empty.
        config.delete()
        File(config, "blocked").apply { parentFile?.mkdirs() }.writeText("")
        LsfgQuickMenuHelper.applyMode(container, backend = "native")
        LsfgQuickMenuHelper.applyMode(container, presentMode = "fifo")
        assertEquals("legacy", LsfgVkManager.backend(container))
        assertEquals("unset", container.getExtra(LsfgVkManager.EXTRA_PRESENT_MODE, "unset"))
    }
}
