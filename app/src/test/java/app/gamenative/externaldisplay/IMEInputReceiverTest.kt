package app.gamenative.externaldisplay

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.view.inputmethod.EditorInfo
import com.winlator.xserver.Atom
import com.winlator.xserver.Keyboard
import com.winlator.xserver.Property
import com.winlator.xserver.SelectionManager
import com.winlator.xserver.Window
import com.winlator.xserver.WindowManager
import com.winlator.xserver.XKeycode
import com.winlator.xserver.XServer
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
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

    private fun copy(clip: ClipData) = context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)

    /** What the game gets when it asks for the clipboard; null when the app offers nothing. */
    private fun offered(): String? {
        val bytes = slot<ByteArray>()
        val window = mockk<Window> { every { modifyProperty(any(), any(), any(), Property.Mode.REPLACE, capture(bytes)) } returns mockk() }
        val set = xServer.selectionManager.convertServerSelection(Atom.internAtom("CLIPBOARD"), Atom.internAtom("UTF8_STRING"), 1, window)
        return if (set == 0) null else String(bytes.captured)
    }

    @Test fun pasteIsOneCtrlVWithTheWholeText() {
        val text = "Line one\r\n/say п❤ line two\n" + "x".repeat(100_000)
        copy(ClipData.newPlainText("", text))
        assertTrue(receiver.pasteFromClipboard())
        // Typing during the wait comes after the paste.
        receiver.typeText("a")
        waitForKeys(6)

        assertEquals(text, offered())
        assertEquals(listOf("+KEY_CTRL_L", "+KEY_V", "-KEY_V", "-KEY_CTRL_L", "+KEY_A", "-KEY_A"), keys.toList())
        assertFalse("$log", log.any { "Line one" in it })
    }

    @Test fun nothingToPasteSendsNothing() {
        assertFalse("empty clipboard", receiver.pasteFromClipboard())
        copy(ClipData.newPlainText("", " \n"))
        assertFalse("only white space", receiver.pasteFromClipboard())
        copy(ClipData.newRawUri("", Uri.parse("content://media/external/images/1")))
        assertFalse("a picture", receiver.pasteFromClipboard())
        assertEquals(null, offered())
    }
}
