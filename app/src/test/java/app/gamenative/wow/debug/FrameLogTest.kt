package app.gamenative.wow.debug

import app.gamenative.wow.debug.FrameLog.Picture
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FrameLogTest {
    private fun frame(order: ByteOrder, red: Int) = ByteBuffer.allocate(32 * 16 * 4).apply {
        repeat(32 * 16) { put(0).put(0).put(red.toByte()).put(255.toByte()) }
        order(order)
    }

    @Test fun anOpaqueBlackPictureIsBlackInBothByteOrders() {
        for (order in listOf(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
            FrameLog.start()
            FrameLog.look(frame(order, 0), 32, 32, 16)
            assertEquals(Picture.BLACK, FrameLog.picture)
            FrameLog.look(frame(order, 90), 32, 32, 16)
            assertEquals(Picture.FINE, FrameLog.picture)
        }
    }

    @Test fun aPictureThatStaysTheSameIsFrozen() {
        FrameLog.start()
        repeat(11) { FrameLog.look(frame(ByteOrder.BIG_ENDIAN, 91), 32, 32, 16) }
        assertEquals(Picture.FROZEN, FrameLog.picture)
        FrameLog.look(frame(ByteOrder.BIG_ENDIAN, 92), 32, 32, 16)
        assertEquals(Picture.FINE, FrameLog.picture)
    }
}
