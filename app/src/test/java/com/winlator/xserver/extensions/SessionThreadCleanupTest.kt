package com.winlator.xserver.extensions

import com.winlator.core.ProcessHelper
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SessionThreadCleanupTest {

    @Test
    fun presentExtensionCloseTerminatesCpuPacerThread() {
        val ext = PresentExtension()
        val startCpuPacer = PresentExtension::class.java.getDeclaredMethod("startCpuPacer")
        startCpuPacer.isAccessible = true
        startCpuPacer.invoke(ext)

        val field = PresentExtension::class.java.getDeclaredField("cpuPacerThread")
        field.isAccessible = true
        val thread = field.get(ext) as Thread
        assertTrue("PresentPacer-CPU should be running", thread.isAlive)

        ext.close()
        thread.join(1_000)
        assertTrue("PresentPacer-CPU should exit after close()", !thread.isAlive)
    }

    @Test
    fun processHelperReusesIoPoolInsteadOfLeakingSingleThreadExecutors() {
        val method = ProcessHelper::class.java.getDeclaredMethod("createDebugThread", java.io.InputStream::class.java)
        method.isAccessible = true

        val anonymousPattern = Regex("""pool-\d+-thread-1""")
        fun countAnonymousPools() = Thread.getAllStackTraces().keys.count { it.name.matches(anonymousPattern) }
        val beforeAnonymous = countAnonymousPools()

        val runs = 12
        val latch = CountDownLatch(runs)
        val callback = com.winlator.core.Callback<String> { line ->
            if (line == "ping") latch.countDown()
        }
        ProcessHelper.addDebugCallback(callback)
        try {
            repeat(runs) {
                method.invoke(null, ByteArrayInputStream("ping\n".toByteArray()))
                Thread.sleep(10)
            }
            assertTrue("All debug streams should be drained", latch.await(3, TimeUnit.SECONDS))
        } finally {
            ProcessHelper.removeDebugCallback(callback)
        }

        val ioThreads = Thread.getAllStackTraces().keys.count { it.name.startsWith("process-io-") }
        val afterAnonymous = countAnonymousPools()
        assertTrue("Expected pooled process-io threads to be reused (saw $ioThreads)", ioThreads in 1..4)
        assertTrue(
            "No new anonymous single-thread pools should be created by ProcessHelper (before=$beforeAnonymous, after=$afterAnonymous)",
            afterAnonymous <= beforeAnonymous,
        )
    }
}
