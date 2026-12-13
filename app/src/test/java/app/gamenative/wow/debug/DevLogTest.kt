package app.gamenative.wow.debug

import app.gamenative.BuildConfig
import com.winlator.core.envvars.EnvVars
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DevLogTest {

    @Test
    fun masksCredentialLikeEnvValues() {
        val env = EnvVars().apply {
            put("WINEDEBUG", "-all")
            put("BNET_TOKEN", "t0ken")
            put("WOW_PASSWORD", "hunter2")
            put("api_key", "k3y")
            put("STEAMHOST_ACCOUNT", "acc")
            put("TU_DEBUG", "noconform")
        }
        val text = DevLog.masked(env)

        listOf("t0ken", "hunter2", "k3y", "acc").forEach { assertFalse("$it leaked: $text", text.contains(it)) }
        assertTrue(text.contains("BNET_TOKEN=<masked>"))
        assertTrue(text.contains("WOW_PASSWORD=<masked>"))
        assertTrue(text.contains("WINEDEBUG=-all"))
        assertTrue(text.contains("TU_DEBUG=noconform"))
    }

    @Test
    fun onlyTheDevBuildLogs() {
        // The normal build (app.wowforeverytouch) must have DEV off; only -Pdev (the .dev package) turns it on.
        assertEquals(BuildConfig.APPLICATION_ID.endsWith(".dev"), BuildConfig.DEV)
    }

    @Test
    fun wineLinesAreCutAtTheRateLimit() {
        val limit = DevLog.RateLimit(3)

        assertEquals(listOf(0, 0, 0, null, null), List(5) { limit.take(100L) })
        assertEquals(2, limit.take(1_100L))
    }
}
