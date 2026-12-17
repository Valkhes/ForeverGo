package app.gamenative.externaldisplay

import android.app.Application
import android.view.inputmethod.EditorInfo
import com.winlator.xserver.Keyboard
import com.winlator.xserver.SelectionManager
import com.winlator.xserver.Window
import com.winlator.xserver.WindowManager
import com.winlator.xserver.XKeycode
import com.winlator.xserver.XServer
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import timber.log.Timber

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class IMEInputReceiverTest {
    private val context = RuntimeEnvironment.getApplication()

    /** "+KEY_A" for a press, "-KEY_A" for its release; "+raw" for a spare key. */
    private val keys = CopyOnWriteArrayList<String>()

    // The real server needs native code, so a mock holds the real keyboard and selections.
    private val xServer = mockk<XServer>(relaxed = true) {
        every { injectKeyPress(any<XKeycode>(), any()) } answers { keys.add("+${firstArg<XKeycode>()}") }
        every { injectKeyPress(any<XKeycode>(), any(), any<Boolean>()) } answers { keys.add("+${firstArg<XKeycode>()}") }
        every { injectKeyPress(any<XKeycode>(), any(), any<Int>(), any()) } answers { keys.add("+${firstArg<XKeycode>()}") }
        every { injectKeyPress(any<Byte>(), any()) } answers { keys.add("+raw") }
        every { injectKeyRelease(any<XKeycode>()) } answers { keys.add("-${firstArg<XKeycode>()}") }
        every { injectKeyRelease(any<Byte>()) } answers { keys.add("-raw") }
    }.also { server ->
        val windows = mockk<WindowManager>(relaxed = true)
        set(WindowManager::class.java, windows, "rootWindow", mockk<Window>())
        set(XServer::class.java, server, "windowManager", windows)
        set(XServer::class.java, server, "selectionManager", SelectionManager(windows))
        set(XServer::class.java, server, "keyboard", Keyboard(server))
    }
    private val receiver = IMEInputReceiver(context, xServer)

    private fun set(type: Class<*>, target: Any, field: String, value: Any) =
        type.getDeclaredField(field).apply { isAccessible = true }.set(target, value)

    private val log = CopyOnWriteArrayList<String>()
    private val tree = object : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) { log.add(message) }
    }.also { Timber.plant(it) }

    @After fun close() = Timber.uproot(tree)

    private fun waitForKeys(count: Int) {
        val end = System.currentTimeMillis() + 10_000
        while (keys.size < count && System.currentTimeMillis() < end) Thread.sleep(10)
        assertEquals("$keys", count, keys.size)
    }

    @Test fun typedTextNeverReachesTheLog() {
        receiver.hardwareConnection(EditorInfo()).commitText("hunter2é", 1)
        waitForKeys(16)

        assertTrue(log.isNotEmpty())
        assertFalse("$log", log.any { "hunter2" in it || "U+" in it })
    }
}
