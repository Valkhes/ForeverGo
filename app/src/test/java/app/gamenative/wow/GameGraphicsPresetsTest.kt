package app.gamenative.wow

import android.app.Application
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.ui.screen.wow.buildConfigWtf
import app.gamenative.wow.product.RenderSize
import app.gamenative.wow.product.RenderSizes
import app.gamenative.wow.product.WowProduct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class GameGraphicsPresetsTest {

    @Test
    fun recommendsMinimumFor8GbOrLessAndNonAdrenoAndLowFor12GbPlusAdreno() {
        val gib = 1024L * 1024L * 1024L
        val adreno740 = GpuProfile.ADRENO_740
        val adreno840 = GpuProfile.ADRENO_840
        val mali = GpuProfile.forRenderer("Mali-G715", 34)
        val powerVr = GpuProfile.forRenderer("PowerVR C-Series CXTP-48-1536 MC1", 37)

        // 12 GB+ Adreno stays on Low (ForeverGo's standard handheld defaults).
        assertEquals(GraphicsPreset.LOW, GameGraphicsPresets.recommended(adreno740, (11.2 * gib).toLong()))
        assertEquals(GraphicsPreset.LOW, GameGraphicsPresets.recommended(adreno840, (15.2 * gib).toLong()))
        // 8 GB, 6 GB, 4 GB Adreno get Minimum optimization.
        assertEquals(GraphicsPreset.MINIMUM, GameGraphicsPresets.recommended(adreno740, (7.5 * gib).toLong()))
        assertEquals(GraphicsPreset.MINIMUM, GameGraphicsPresets.recommended(adreno740, (5.6 * gib).toLong()))
        assertEquals(GraphicsPreset.MINIMUM, GameGraphicsPresets.recommended(adreno740, (3.3 * gib).toLong()))
        // Non-Adreno / experimental GPUs get Minimum even with 16 GB RAM.
        assertEquals(GraphicsPreset.MINIMUM, GameGraphicsPresets.recommended(mali, (11.5 * gib).toLong()))
        assertEquals(GraphicsPreset.MINIMUM, GameGraphicsPresets.recommended(powerVr, (15.2 * gib).toLong()))
    }

    @Test
    fun applyToConfigLinesReplacesGraphicsCvarsAndPreservesEverythingElse() {
        val existing = listOf(
            "SET portal \"EU\"",
            "SET gxApi \"D3D11\"",
            "SET accountList \"!WoW1|\"",
            "SET RenderScale \"1\"",
            "SET graphicsTextureResolution \"2\"",
            "SET worldBaseMip \"0\"",
            "SET Sound_MasterVolume \"0.5\"",
        )
        val updated = GameGraphicsPresets.applyToConfigLines(existing, GraphicsPreset.MINIMUM)

        assertTrue(updated.contains("SET portal \"EU\""))
        assertTrue(updated.contains("SET gxApi \"D3D11\""))
        assertTrue(updated.contains("SET accountList \"!WoW1|\""))
        assertTrue(updated.contains("SET Sound_MasterVolume \"0.5\""))
        assertTrue(updated.contains("SET RenderScale \"0.75\""))
        assertTrue(updated.contains("SET graphicsTextureResolution \"0\""))
        assertTrue(updated.contains("SET worldBaseMip \"2\""))
        // Old graphics values must be replaced, not duplicated.
        assertEquals(1, updated.count { it.startsWith("SET RenderScale ") })
        assertEquals(1, updated.count { it.startsWith("SET worldBaseMip ") })
        assertEquals(1, updated.count { it.startsWith("SET graphicsTextureResolution ") })
    }

    @Test
    fun switchingFromMinimumToLowClearsMinimumOnlyOverrides() {
        val afterMinimum = GameGraphicsPresets.applyToConfigLines(
            listOf("SET portal \"US\""),
            GraphicsPreset.MINIMUM,
        )
        assertTrue(afterMinimum.contains("SET graphicsSSAO \"0\""))
        assertTrue(afterMinimum.contains("SET graphicsViewDistance \"0\""))

        val afterLow = GameGraphicsPresets.applyToConfigLines(afterMinimum, GraphicsPreset.LOW)
        assertTrue(afterLow.contains("SET portal \"US\""))
        assertTrue(afterLow.contains("SET RenderScale \"1\""))
        assertTrue(afterLow.contains("SET farclip \"1200\""))
        assertFalse(afterLow.any { it.startsWith("SET graphicsSSAO ") })
        assertFalse(afterLow.any { it.startsWith("SET graphicsViewDistance ") })
    }

    @Test
    fun aPresetMatchesUntilTheGraphicsChange() {
        val app = RuntimeEnvironment.getApplication()
        val gameRoot = createTempDirectory("forevergo-preset-match").toFile()
        try {
            val product = WowProduct.FOREVER
            val config = File(gameRoot, "${product.flavorDir}/WTF/Config.wtf").apply { parentFile!!.mkdirs() }
            config.writeText("SET portal \"EU\"\n")
            fun matches(preset: GraphicsPreset = GraphicsPreset.LOW) = GameGraphicsPresets.matches(app, gameRoot, product, preset)
            assertFalse(matches())

            GameGraphicsPresets.apply(app, gameRoot, product, GraphicsPreset.LOW)
            assertTrue(matches())
            assertFalse(matches(GraphicsPreset.MINIMUM))

            config.writeText(config.readText().replace("SET farclip \"1200\"", "SET farclip \"1200.0\""))
            assertTrue("the game writes numbers its own way", matches())
            config.writeText(config.readText().replace("SET farclip \"1200.0\"", "SET farclip \"900\""))
            assertFalse("changed in the game", matches())

            GameGraphicsPresets.apply(app, gameRoot, product, GraphicsPreset.LOW)
            GameGraphicsPresets.applyScale(app, gameRoot, product, 0.75f, gameRunning = false)
            assertFalse("another render scale", matches())

            GameGraphicsPresets.apply(app, gameRoot, product, GraphicsPreset.LOW, gameRunning = true)
            assertTrue("waiting for the next start", matches())
        } finally {
            gameRoot.deleteRecursively()
        }
    }

    @Test
    fun pendingPresetAppliesOnceAfterInitialConfigWtfCreationAndLeavesResolutionUntouched() {
        val app = RuntimeEnvironment.getApplication()
        val gameRoot = createTempDirectory("forevergo-preset-test").toFile()
        try {
            val product = WowProduct.FOREVER
            val configWtf = File(gameRoot, "${product.flavorDir}/WTF/Config.wtf")

            RenderSizes.save(app, RenderSize.P900)
            assertTrue(GameGraphicsPresets.shouldPromptOnLaunch(app, gameRoot, product))

            // Before first boot, Config.wtf does not exist: apply() must not create a partial file
            // and must leave the user's Resolution choice untouched.
            assertEquals(GameGraphicsPresets.Result.QUEUED, GameGraphicsPresets.apply(app, gameRoot, product, GraphicsPreset.MINIMUM))
            assertFalse(configWtf.exists())
            assertEquals(RenderSize.P900, RenderSizes.selected)
            assertTrue(GameGraphicsPresets.promptSeen(app))
            assertEquals(GraphicsPreset.MINIMUM, GameGraphicsPresets.lastApplied(app))

            // Simulate ensureGameConfig() creating the full initial Config.wtf with portal/locale/defaults.
            configWtf.parentFile?.mkdirs()
            configWtf.writeText("SET portal \"EU\"\nSET textLocale \"frFR\"\nSET RenderScale \"1\"\n")

            // applyPendingIfAny() merges the queued preset once and clears pending.
            assertEquals(GameGraphicsPresets.Result.APPLIED, GameGraphicsPresets.applyPendingIfAny(app, gameRoot, product))
            val lines = configWtf.readLines()
            assertTrue(lines.contains("SET portal \"EU\""))
            assertTrue(lines.contains("SET textLocale \"frFR\""))
            assertTrue(lines.contains("SET RenderScale \"0.75\""))
            assertTrue(lines.contains("SET worldBaseMip \"2\""))

            // Subsequent launches must not overwrite player edits made inside WoW.
            configWtf.writeText("SET portal \"EU\"\nSET RenderScale \"0.9\"\n")
            assertNull(GameGraphicsPresets.applyPendingIfAny(app, gameRoot, product))
            assertTrue(configWtf.readLines().contains("SET RenderScale \"0.9\""))
        } finally {
            RenderSizes.save(app, RenderSize.DEFAULT)
            gameRoot.deleteRecursively()
        }
    }

    @Test
    fun skipsAutoPromptWhenConfigWtfAlreadyExists() {
        val app = RuntimeEnvironment.getApplication()
        val gameRoot = createTempDirectory("forevergo-preset-existing").toFile()
        try {
            val product = WowProduct.FOREVER
            val configWtf = File(gameRoot, "${product.flavorDir}/WTF/Config.wtf")
            assertTrue(GameGraphicsPresets.shouldPromptOnLaunch(app, gameRoot, product))

            configWtf.parentFile?.mkdirs()
            configWtf.writeText("SET portal \"US\"\n")
            assertFalse(GameGraphicsPresets.shouldPromptOnLaunch(app, gameRoot, product))
        } finally {
            gameRoot.deleteRecursively()
        }
    }

    private fun withConfig(text: String = "SET portal \"EU\"\nSET RenderScale \"1\"\n", test: (app: Application, root: File, config: File) -> Unit) {
        val root = createTempDirectory("forevergo-preset").toFile()
        val config = File(root, "${WowProduct.FOREVER.flavorDir}/WTF/Config.wtf").apply { parentFile?.mkdirs(); writeText(text) }
        try {
            test(RuntimeEnvironment.getApplication(), root, config)
        } finally {
            config.parentFile?.setWritable(true)
            root.deleteRecursively()
        }
    }

    @Test
    fun aFailedWriteIsNotRecordedAndKeepsTheConfig() = withConfig { app, root, config ->
        config.parentFile?.setWritable(false)
        assertEquals(GameGraphicsPresets.Result.FAILED, GameGraphicsPresets.apply(app, root, WowProduct.FOREVER, GraphicsPreset.MEDIUM))
        assertNull(GameGraphicsPresets.lastApplied(app))
        assertEquals("SET portal \"EU\"\nSET RenderScale \"1\"\n", config.readText())

        config.parentFile?.setWritable(true)
        assertEquals(GameGraphicsPresets.Result.APPLIED, GameGraphicsPresets.apply(app, root, WowProduct.FOREVER, GraphicsPreset.MEDIUM))
        assertEquals(GraphicsPreset.MEDIUM, GameGraphicsPresets.lastApplied(app))
        assertEquals(listOf("Config.wtf"), config.parentFile?.list()?.toList())
    }

    @Test
    fun aPresetPickedWhileTheGameRunsWaitsForTheNextStart() = withConfig { app, root, config ->
        val before = config.readText()
        assertEquals(GameGraphicsPresets.Result.QUEUED, GameGraphicsPresets.apply(app, root, WowProduct.FOREVER, GraphicsPreset.MINIMUM, gameRunning = true))
        assertEquals(before, config.readText())

        // A write that fails at the start is tried again at the next one.
        config.parentFile?.setWritable(false)
        assertEquals(GameGraphicsPresets.Result.FAILED, GameGraphicsPresets.applyPendingIfAny(app, root, WowProduct.FOREVER))
        config.parentFile?.setWritable(true)
        assertEquals(GameGraphicsPresets.Result.APPLIED, GameGraphicsPresets.applyPendingIfAny(app, root, WowProduct.FOREVER))
        assertTrue(config.readLines().contains("SET RenderScale \"0.75\""))
    }

    @Test
    fun aQueuedPresetLeavesAnotherInstallAlone() = withConfig { app, root, config ->
        val before = config.readText()
        GameGraphicsPresets.apply(app, File(root, "elsewhere"), WowProduct.FOREVER, GraphicsPreset.MINIMUM)
        assertNull(GameGraphicsPresets.applyPendingIfAny(app, root, WowProduct.FOREVER))
        assertEquals(before, config.readText())
    }

    @Test
    fun aRenderScaleChangesOnlyThatLineAndWaitsForARunningGame() = withConfig("SET portal \"EU\"\nSET farclip \"900\"\n") { app, root, config ->
        val product = WowProduct.FOREVER
        fun pick(scale: Float, gameRunning: Boolean = false) = GameGraphicsPresets.applyScale(app, root, product, scale, gameRunning)
        fun shown() = GameGraphicsPresets.renderScale(app, root, product)
        assertEquals("the game's default", 1f, shown())

        assertEquals(GameGraphicsPresets.Result.APPLIED, pick(0.85f))
        assertEquals("SET portal \"EU\"\nSET farclip \"900\"\nSET RenderScale \"0.85\"\n", config.readText())
        assertEquals(0.85f, shown())

        assertEquals(GameGraphicsPresets.Result.QUEUED, pick(0.75f, gameRunning = true))
        assertEquals(0.75f, shown())
        assertTrue(config.readText().endsWith("SET RenderScale \"0.85\"\n"))
        assertEquals(GameGraphicsPresets.Result.APPLIED, GameGraphicsPresets.applyPendingIfAny(app, root, product))
        assertTrue(config.readText().endsWith("SET RenderScale \"0.75\"\n"))
        assertNull(GameGraphicsPresets.applyPendingIfAny(app, root, product))

        // A pick stands on top of a queued preset, and a later preset takes it back.
        GameGraphicsPresets.apply(app, root, product, GraphicsPreset.LOW, gameRunning = true)
        assertEquals(1f, shown())
        pick(0.85f, gameRunning = true)
        GameGraphicsPresets.applyPendingIfAny(app, root, product)
        assertEquals(listOf("SET RenderScale \"0.85\""), config.readLines().filter { it.startsWith("SET RenderScale") })
        assertTrue("SET farclip \"1200\"" in config.readLines())
        pick(0.75f, gameRunning = true)
        GameGraphicsPresets.apply(app, root, product, GraphicsPreset.LOW)
        assertEquals(1f, shown())
    }

    @Test
    fun retailIsNeitherAskedNorChanged() {
        val app = RuntimeEnvironment.getApplication()
        assertFalse(GameGraphicsPresets.shouldPromptOnLaunch(app, File("missing"), WowProduct.RETAIL))
    }

    /** Low is described as the defaults ForeverGo has always written. */
    @Test
    fun lowIsTheFirstBootConfig() {
        val firstBoot = buildConfigWtf(null, WowProduct.FOREVER, "1280x720")!!
        assertEquals(firstBoot.sorted(), GameGraphicsPresets.applyToConfigLines(firstBoot, GraphicsPreset.LOW).sorted())
        assertTrue("SET hwDetect \"0\"" in firstBoot)
    }

    @Test
    fun disablesFirstBootAutoDetectAndClearsRaidOverrides() {
        GraphicsPreset.entries.forEach { preset ->
            val lines = GameGraphicsPresets.applyToConfigLines(emptyList(), preset)
            assertTrue("${preset.key} must set hwDetect 0", "SET hwDetect \"0\"" in lines)
            assertTrue("${preset.key} must set RAIDshadowMode 0", "SET RAIDshadowMode \"0\"" in lines)
        }
        val autoDetected = listOf(
            "SET hwDetect \"1\"",
            "SET RAIDshadowMode \"2\"",
            "SET raidGraphicsComputeEffects \"1\"",
            "SET raidGraphicsViewDistance \"2\"",
        )
        val afterMin = GameGraphicsPresets.applyToConfigLines(autoDetected, GraphicsPreset.MINIMUM)
        assertTrue("SET hwDetect \"0\"" in afterMin)
        assertTrue("SET RAIDshadowMode \"0\"" in afterMin)
        assertTrue("SET raidGraphicsComputeEffects \"0\"" in afterMin)
        assertTrue("SET raidGraphicsViewDistance \"0\"" in afterMin)
    }

    @Test
    fun presetsOnlyHoldGraphicsDetail() {
        val keys = GraphicsPreset.entries.flatMap { it.cvars.keys }.map { it.lowercase() }
        assertTrue(keys.none { key -> listOf("gx", "maxfps", "vsync", "windowsize", "fullscreen").any(key::startsWith) })
    }

    @Test
    fun promptSeenPersists() {
        val app = RuntimeEnvironment.getApplication()
        assertFalse(GameGraphicsPresets.promptSeen(app))
        GameGraphicsPresets.markPromptSeen(app)
        assertTrue(GameGraphicsPresets.promptSeen(app))
    }

    @Test
    fun smartGraphicsOverridesAPresetUnlessItIsOffForEveryCharacter() {
        val game = createTempDirectory("smart-graphics").toFile()
        fun character(name: String) = File(game, "WTF/Account/123#1/93/$name/AddOns.txt").apply { parentFile!!.mkdirs() }
        val overridden = { GameGraphicsPresets.overriddenByAddon(game) }
        try {
            assertFalse("no game", GameGraphicsPresets.overriddenByAddon(null))
            character("One").writeText("DBM-Core: enabled\r\nForeverSmartGraphics: enabled\r\n")
            assertFalse("addon missing", overridden())

            File(game, "Interface/AddOns/ForeverSmartGraphics").mkdirs()
            assertTrue("on", overridden())
            character("One").writeText("DBM-Core: enabled\r\nForeverSmartGraphics: disabled\r\n")
            assertFalse("off for the only character", overridden())
            character("Two").writeText("ForeverSmartGraphics: enabled\r\n")
            assertTrue("off for one of two", overridden())
            character("Two").writeText("ForeverSmartGraphics: disabled\r\n")
            assertFalse("off for both", overridden())
            character("Two").writeText("DBM-Core: disabled\r\n")
            assertTrue("no line for it", overridden())
            character("Two").delete()
            assertTrue("no file", overridden())
            // A folder in its place can't be read as a file.
            character("Two").mkdirs()
            assertTrue("unreadable", overridden())
            File(game, "WTF").deleteRecursively()
            assertTrue("never started", overridden())
        } finally {
            game.deleteRecursively()
        }
    }
}
