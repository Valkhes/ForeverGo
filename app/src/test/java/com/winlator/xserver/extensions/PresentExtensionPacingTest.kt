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

    @Test
    fun lateFramesAreReleasedWithoutVsync() {
        val ext = PresentExtension()
        val field = { name: String -> PresentExtension::class.java.getDeclaredField(name).apply { isAccessible = true }.get(ext) }
        @Suppress("UNCHECKED_CAST")
        val queue = field("vsyncQueue") as java.util.Queue<Any>
        val ctor = Class.forName("com.winlator.xserver.extensions.PresentExtension\$PendingIdle").declaredConstructors.first { it.parameterCount == 6 }
        ctor.isAccessible = true
        val now = System.nanoTime()
        queue.offer(ctor.newInstance(null, null, 1, 0, now - 1_000_000_000L, 0))
        val next = ctor.newInstance(null, null, 2, 0, now + 60_000_000_000L, 0)
        queue.offer(next)

        (field("vsyncCheck") as Runnable).run()
        assertEquals(listOf(next), queue.toList())
    }

    @Test
    fun noPacerStartsAfterClose() {
        val ext = PresentExtension()
        ext.close()
        PresentExtension::class.java.getDeclaredMethod("tryGetChoreographer", com.winlator.renderer.VulkanRenderer::class.java)
            .apply { isAccessible = true }.invoke(ext, null)
        for (name in listOf("vsyncThread", "cpuPacerThread")) {
            assertNull(PresentExtension::class.java.getDeclaredField(name).apply { isAccessible = true }.get(ext))
        }
    }

    @Test
    fun vsyncQueueRetainsMultiplePendingIdlesForSameWindow() {
        val ext = PresentExtension()
        val queueField = PresentExtension::class.java.getDeclaredField("vsyncQueue").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val queue = queueField.get(ext) as java.util.Queue<Any>
        val pendingCls = Class.forName("com.winlator.xserver.extensions.PresentExtension\$PendingIdle")
        val ctor = pendingCls.getDeclaredConstructor(
            com.winlator.xserver.Window::class.java,
            com.winlator.xserver.Pixmap::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Long::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        ).apply { isAccessible = true }

        // Queue two swapchain presents for the same window before the next VSync tick:
        // neither may overwrite/drop the other, or WSI swapchain teardown hangs waiting for PresentIdleNotify.
        queue.offer(ctor.newInstance(null, null, 1, 0, 100_000_000L, 0))
        queue.offer(ctor.newInstance(null, null, 2, 0, 133_333_333L, 0))
        assertEquals(2, queue.size)

        val flush = PresentExtension::class.java.getDeclaredMethod("flushPendingIdles").apply { isAccessible = true }
        flush.invoke(ext)
        assertEquals(0, queue.size)
    }
}
