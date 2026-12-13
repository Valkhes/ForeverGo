package app.gamenative.ui.screen.wow

import org.junit.Test
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse

import app.gamenative.wow.product.WowProduct

class GamePathStatusTest {

    @Test
    fun isWrongGame_unreadableBuildInfo_isNotWrongGame() {
        val status = GamePath.Status(buildInfoExists = true, product = null, productCode = "", hasStorageAccess = false)
        assertFalse(status.isWrongGame)
    }

    @Test
    fun isWrongGame_otherProduct_isWrongGame() {
        val status = GamePath.Status(buildInfoExists = true, product = null, productCode = "wow")
        assertTrue(status.isWrongGame)
    }

    @Test
    fun isWrongGame_detectedProduct_isNotWrongGame() {
        val status = GamePath.Status(product = WowProduct.FOREVER, productCode = "wowf")
        assertFalse(status.isWrongGame)
    }
}
