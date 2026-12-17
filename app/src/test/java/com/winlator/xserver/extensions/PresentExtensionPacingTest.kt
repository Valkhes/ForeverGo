package com.winlator.xserver.extensions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PresentExtensionPacingTest {

    @Test
    fun computeNextIdleNsAnchorsToRecentVsyncEdge() {
        val frame30Ns = 33_333_333L
        val vsync0 = 100_000_000L
        // Frame submitted 2 ms after VSync 0 on a 60 Hz display: anchoring to vsync0 keeps target at 133.33 ms
        // so it hits VSync 2 (133.33 ms) instead of slipping to VSync 3 (150 ms).
        val first = PresentExtension.computeNextIdleNs(0L, vsync0 + 2_000_000L, vsync0, frame30Ns)
        assertEquals(vsync0 + frame30Ns, first)

        // Steady-state next frame advances by exact frameNs.
        val second = PresentExtension.computeNextIdleNs(first, first + 1_000_000L, first, frame30Ns)
        assertEquals(vsync0 + 2 * frame30Ns, second)
    }

    @Test
    fun computeNextIdleNsFallsBackToNowWhenVsyncIsStaleOrUnseen() {
        val frame30Ns = 33_333_333L
        val now = 500_000_000L
        assertEquals(now + frame30Ns, PresentExtension.computeNextIdleNs(0L, now, 0L, frame30Ns))
        assertEquals(now + frame30Ns, PresentExtension.computeNextIdleNs(0L, now, now - 100_000_000L, frame30Ns))
    }

    @Test
    fun choreographerInitializesOnDedicatedVsyncThreadAndCleansUpOnClose() {
        val ext = PresentExtension()
        val tryGet = PresentExtension::class.java.getDeclaredMethod(
            "tryGetChoreographer",
            com.winlator.renderer.VulkanRenderer::class.java,
        ).apply { isAccessible = true }

        val ch = tryGet.invoke(ext, null)
        assertNotNull("Choreographer should initialize on dedicated HandlerThread", ch)

        val threadField = PresentExtension::class.java.getDeclaredField("vsyncThread").apply { isAccessible = true }
        val vsyncThread = threadField.get(ext) as Thread
        assertEquals("PresentPacer-VSync", vsyncThread.name)
        assertTrue(vsyncThread.isAlive)

        ext.close()
        vsyncThread.join(1_000)
        assertNull(threadField.get(ext))
    }
}
