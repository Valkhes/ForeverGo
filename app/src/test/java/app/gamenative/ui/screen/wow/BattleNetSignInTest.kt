package app.gamenative.ui.screen.wow

import app.gamenative.wow.product.WowProduct
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BattleNetSignInTest {
    private val root = Files.createTempDirectory("login").toFile()
    private val file = File(root, "${WowProduct.FOREVER.flavorDir}/login.txt")
    private val login = BattleNetSignIn.Login("player@example.com", "secret")

    @After
    fun tearDown() {
        BattleNetSignIn.removeLoginFile(root)
        BattleNetSignIn.lifetimeMs = 600_000L
        root.deleteRecursively()
    }

    @Test
    fun aSecondAttemptKeepsItsFileUntilItsOwnWatcherEnds() {
        BattleNetSignIn.lifetimeMs = 3_000L
        BattleNetSignIn.writeLoginFile(root, WowProduct.FOREVER, login)
        Thread.sleep(1_000)
        BattleNetSignIn.writeLoginFile(root, WowProduct.FOREVER, login)

        Thread.sleep(2_500)
        assertTrue("the first attempt's watcher took the second attempt's file", file.exists())
        Thread.sleep(1_500)
        assertFalse(file.exists())
    }
}
