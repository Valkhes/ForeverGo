package com.winlator.xserver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class XInputDispatcherTest {

    @Test
    fun preservesStrictFifoOrderAcrossPointerAndKeyEvents() {
        val log = Collections.synchronizedList(mutableListOf<String>())
        val done = CountDownLatch(5)
        val dispatcher = XInputDispatcher(object : XInputDispatcher.Consumer {
            override fun onPointerMove(x: Int, y: Int) { log.add("move:$x,$y"); done.countDown() }
            override fun onPointerMoveDelta(dx: Int, dy: Int) { log.add("delta:$dx,$dy"); done.countDown() }
            override fun onPointerButton(button: Pointer.Button, pressed: Boolean) { log.add("btn:$button:$pressed"); done.countDown() }
            override fun onKeyPress(keycode: XKeycode, keysym: Int, shiftedKeysym: Int, hasShiftedKeysym: Boolean, autoRepeat: Boolean) {
                log.add("keyDown:$keycode"); done.countDown()
            }
            override fun onKeyRelease(keycode: XKeycode) { log.add("keyUp:$keycode"); done.countDown() }
            override fun onRawKeyPress(keycode: Byte, keysym: Int) {}
            override fun onRawKeyRelease(keycode: Byte) {}
        })

        try {
            dispatcher.enqueuePointerMove(100, 200)
            dispatcher.enqueuePointerButton(Pointer.Button.BUTTON_LEFT, true)
            dispatcher.enqueuePointerMoveDelta(10, -5)
            dispatcher.enqueueKeyPress(XKeycode.KEY_SPACE, 0, 0, false, true)
            dispatcher.enqueuePointerButton(Pointer.Button.BUTTON_LEFT, false)

            assertTrue("All events should dispatch", done.await(2, TimeUnit.SECONDS))
            assertEquals(
                listOf("move:100,200", "btn:BUTTON_LEFT:true", "delta:10,-5", "keyDown:KEY_SPACE", "btn:BUTTON_LEFT:false"),
                log,
            )
        } finally {
            dispatcher.close()
        }
    }

    @Test
    fun coalescesBackToBackPointerDeltasAndNeverBlocksCallerWhenConsumerStalls() {
        val consumerBlocked = CountDownLatch(1)
        val releaseConsumer = CountDownLatch(1)
        val allDone = CountDownLatch(4) // 1 blocking btn + 1 coalesced delta + 1 coalesced abs move + 1 final btn
        val log = Collections.synchronizedList(mutableListOf<String>())

        val dispatcher = XInputDispatcher(object : XInputDispatcher.Consumer {
            override fun onPointerMove(x: Int, y: Int) { log.add("move:$x,$y"); allDone.countDown() }
            override fun onPointerMoveDelta(dx: Int, dy: Int) { log.add("delta:$dx,$dy"); allDone.countDown() }
            override fun onPointerButton(button: Pointer.Button, pressed: Boolean) {
                if (pressed) {
                    consumerBlocked.countDown()
                    releaseConsumer.await(5, TimeUnit.SECONDS)
                }
                log.add("btn:$button:$pressed")
                allDone.countDown()
            }
            override fun onKeyPress(keycode: XKeycode, keysym: Int, shiftedKeysym: Int, hasShiftedKeysym: Boolean, autoRepeat: Boolean) {}
            override fun onKeyRelease(keycode: XKeycode) {}
            override fun onRawKeyPress(keycode: Byte, keysym: Int) {}
            override fun onRawKeyRelease(keycode: Byte) {}
        })

        try {
            // Trigger first event that simulates a stalled X11 client socket write.
            dispatcher.enqueuePointerButton(Pointer.Button.BUTTON_LEFT, true)
            assertTrue(consumerBlocked.await(2, TimeUnit.SECONDS))

            // Caller enqueues rapid deltas & abs moves while worker is blocked — must return immediately and coalesce.
            val startMs = System.nanoTime()
            dispatcher.enqueuePointerMoveDelta(3, 4)
            dispatcher.enqueuePointerMoveDelta(7, -1)
            dispatcher.enqueuePointerMoveDelta(5, 2)
            dispatcher.enqueuePointerMove(10, 20)
            dispatcher.enqueuePointerMove(50, 60)
            dispatcher.enqueuePointerButton(Pointer.Button.BUTTON_LEFT, false)
            val elapsedMs = (System.nanoTime() - startMs) / 1_000_000L
            assertTrue("Caller thread must not block while consumer is stalled (took ${elapsedMs}ms)", elapsedMs < 100L)

            releaseConsumer.countDown()
            assertTrue("Coalesced events should finish after stall clears", allDone.await(2, TimeUnit.SECONDS))
            assertEquals(
                listOf("btn:BUTTON_LEFT:true", "delta:15,5", "move:50,60", "btn:BUTTON_LEFT:false"),
                log,
            )
        } finally {
            releaseConsumer.countDown()
            dispatcher.close()
        }
    }

    @Test
    fun aStalledGameLosesNoKeysAndGetsTheWholeChordAfterThem() {
        val gameReads = CountDownLatch(1)
        val done = CountDownLatch(1)
        val log = Collections.synchronizedList(mutableListOf<String>())
        val dispatcher = XInputDispatcher(object : XInputDispatcher.Consumer {
            override fun onPointerMove(x: Int, y: Int) { gameReads.await(5, TimeUnit.SECONDS) }
            override fun onPointerMoveDelta(dx: Int, dy: Int) {}
            override fun onPointerButton(button: Pointer.Button, pressed: Boolean) {}
            override fun onKeyPress(keycode: XKeycode, keysym: Int, shiftedKeysym: Int, hasShiftedKeysym: Boolean, autoRepeat: Boolean) {
                log.add("down")
            }
            override fun onKeyRelease(keycode: XKeycode) { log.add("up") }
            override fun onRawKeyPress(keycode: Byte, keysym: Int) {}
            override fun onRawKeyRelease(keycode: Byte) {}
        })

        try {
            dispatcher.enqueuePointerMove(1, 2)
            repeat(2_000) {
                dispatcher.enqueueKeyPress(XKeycode.KEY_A, 0, 0, false, false)
                assertTrue(dispatcher.isKeyDown(XKeycode.KEY_A))
                dispatcher.enqueueKeyRelease(XKeycode.KEY_A)
                assertFalse(dispatcher.isKeyDown(XKeycode.KEY_A))
            }
            dispatcher.enqueueTask { log.add("chord"); done.countDown() }

            gameReads.countDown()
            assertTrue(done.await(5, TimeUnit.SECONDS))
            assertEquals(List(2_000) { listOf("down", "up") }.flatten() + "chord", log)
        } finally {
            gameReads.countDown()
            dispatcher.close()
        }
    }

    @Test
    fun closeStopsWorkerThreadCleanly() {
        val ran = CountDownLatch(1)
        val dispatcher = XInputDispatcher(object : XInputDispatcher.Consumer {
            override fun onPointerMove(x: Int, y: Int) { ran.countDown() }
            override fun onPointerMoveDelta(dx: Int, dy: Int) {}
            override fun onPointerButton(button: Pointer.Button, pressed: Boolean) {}
            override fun onKeyPress(keycode: XKeycode, keysym: Int, shiftedKeysym: Int, hasShiftedKeysym: Boolean, autoRepeat: Boolean) {}
            override fun onKeyRelease(keycode: XKeycode) {}
            override fun onRawKeyPress(keycode: Byte, keysym: Int) {}
            override fun onRawKeyRelease(keycode: Byte) {}
        })

        dispatcher.enqueuePointerMove(1, 2)
        assertTrue(ran.await(2, TimeUnit.SECONDS))
        val workerField = XInputDispatcher::class.java.getDeclaredField("worker").apply { isAccessible = true }
        val worker = workerField.get(dispatcher) as Thread
        assertTrue(worker.isAlive)

        dispatcher.close()
        worker.join(1_000)
        assertTrue("xserver-input thread should exit cleanly after close()", !worker.isAlive)
    }
}
