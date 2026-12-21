package app.gamenative.wow.debug

import android.Manifest
import android.app.Application
import android.os.Process
import app.gamenative.wow.debug.DevStatus.Light
import app.gamenative.wow.debug.DevTest.State
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

/** Runs with -Pdev only, like the code it tests. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class DevTestTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun provider(): DevControlProvider {
        ShadowBinder.setCallingUid(Process.SHELL_UID)
        shadowOf(app).grantPermissions(Manifest.permission.DUMP)
        return Robolectric.buildContentProvider(DevControlProvider::class.java).create().get()
    }

    @Test
    fun theButtonPausesWithTheProgressAndPlays() {
        val status = DevStatus(Light.RED, "Comparing ZeroFG", 0, 3, 8)
        val paused = DevTest(State.RUNNING).pressed(5, status)
        assertEquals(DevTest(State.PAUSED, 5, 3, 8), paused)
        assertEquals(DevStatus(Light.YELLOW, DevTest.PAUSED, 5, 3, 8), paused.shown(status.copy(text = "Next", step = 4)))
        assertEquals(DevTest(State.RUNNING, 9), paused.pressed(9, status))
        assertEquals(State.RUNNING, DevTest(State.READY).pressed(9, null).state)
    }

    @Test
    fun readyIsYellowAndRunningShowsTheScript() {
        val status = DevStatus(Light.RED, "Waiting", 0)
        assertEquals(status.copy(light = Light.YELLOW), DevTest(State.READY).shown(status))
        assertEquals(DevTest.READY, DevTest(State.READY).shown(null)?.text)
        assertEquals(status, DevTest(State.RUNNING).shown(status))
        assertNull(DevTest(State.RUNNING).shown(null))
    }

    @Test
    fun scriptsOnlyAskForAGoOrStart() {
        assertEquals(State.READY, DevTest.forScript(" ready", 0).state)
        assertEquals(State.RUNNING, DevTest.forScript("running", 0).state)
        listOf("paused", "RUNNING", "").forEach { assertThrows(it, IllegalArgumentException::class.java) { DevTest.forScript(it, 0) } }
    }

    @Test
    fun providerReadsAndSetsTheTestState() {
        val provider = provider()
        fun call(arg: String? = null) = provider.call("test_state", arg, null)

        assertEquals("running", call().getString("test_state"))
        assertEquals("ready", call("ready").getString("test_state"))
        assertEquals("ready", JSONObject(call().getString("json")!!).getString("test_state"))

        DevTest.press(app, 0)
        assertEquals("running", call().getString("test_state"))
        DevTest.press(app, 0)
        val refused = JSONObject(call("paused").getString("json")!!)
        assertEquals(false, refused.getBoolean("ok"))
        assertEquals("paused", refused.getString("test_state"))
    }

    @Test
    fun aStatusWhilePausedKeepsTheBoxPaused() {
        DevStatus.save(app, DevStatus(Light.RED, "One", 0, 1, 4))
        DevTest.press(app, 0)
        DevStatus.save(app, DevStatus(Light.RED, "Two", 0, 2, 4))

        val test = DevTest.load(app)
        assertEquals(DevStatus(Light.YELLOW, DevTest.PAUSED, 0, 1, 4), test.shown(DevStatus.load(app)))
        assertEquals("Two", test.pressed(1, DevStatus.load(app)).shown(DevStatus.load(app))?.text)
    }
}
