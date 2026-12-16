package app.gamenative.wow.touch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeaconV2UseTest {
    @Test fun liveUseTracksWheelAndKeepsKeyboardPriority() {
        val bytes = byteArrayOf(4, 64, 0, 32, 0, -64, 0, -32, 0)
        val ui = BeaconUi.of(bytes)
        assertNull(ui.edit)
        val rect = ui.use!!
        assertArrayEquals(intArrayOf(500, 125, 1500, 875), WowTouchLayer.useBounds(rect, 2000, 1000, 1000, 1000, true))
        assertArrayEquals(intArrayOf(750, 125, 1250, 875), WowTouchLayer.useBounds(rect, 2000, 1000, 1000, 1000, false))
        bytes[0] = 2
        assertEquals(rect, BeaconUi.of(bytes).edit)
        assertNull(BeaconUi.of(bytes).use)
        bytes[0] = 4
        bytes[5] = 0
        assertNull(BeaconUi.of(bytes).use)
        assertNull(BeaconUi.of(ByteArray(12)).use)
    }

    @Test fun movieTapSendsEscapeOnce() {
        val tap = MovieTap()
        assertTrue(tap.down(movie = true))
        assertTrue(tap.active)
        assertTrue("lift sends Escape", tap.up())
        assertFalse(tap.active)
        assertFalse("nothing left to send", tap.up())
    }

    @Test fun noMovieIsAMouseGesture() {
        val tap = MovieTap()
        assertFalse(tap.down(movie = false))
        assertFalse(tap.active)
        assertFalse(tap.up())
    }

    @Test fun cancelledSkipTapSendsNothing() {
        val tap = MovieTap()
        tap.down(movie = true)
        tap.cancel()
        assertFalse(tap.up())
    }

    private val chat = BeaconUi.Box(0.05f, 0.85f, 0.3f, 0.9f)

    @Test fun panLiftsTheBoxAboveTheKeyboard() {
        // 1000 px view, keyboard over the bottom 400: the box bottom (900) + 10 margin must reach 600.
        assertEquals(310f, KeyboardPan.shift(chat, 1000f, 400f, 10f), 0.01f)
    }

    @Test fun noPanWhenTheBoxIsAlreadyClear() {
        assertEquals(0f, KeyboardPan.shift(BeaconUi.Box(0f, 0.2f, 1f, 0.3f), 1000f, 400f, 10f), 0f)
        assertEquals(0f, KeyboardPan.shift(chat, 1000f, 0f, 10f), 0f)
        assertEquals(0f, KeyboardPan.shift(null, 1000f, 400f, 10f), 0f)
    }

    @Test fun panNeverExceedsTheKeyboardOrPushesTheBoxTopOff() {
        assertEquals(400f, KeyboardPan.shift(BeaconUi.Box(0f, 0.99f, 1f, 1f), 1000f, 400f, 50f), 0f)
        assertEquals(100f, KeyboardPan.shift(BeaconUi.Box(0f, 0.1f, 1f, 0.95f), 1000f, 400f, 10f), 0.01f)
    }
}
