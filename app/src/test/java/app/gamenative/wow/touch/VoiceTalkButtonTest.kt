package app.gamenative.wow.touch

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import app.gamenative.PluviaApp
import com.winlator.xenvironment.ImageFs
import com.winlator.xenvironment.XEnvironment
import com.winlator.xenvironment.components.MicrophoneComponent
import java.lang.reflect.Proxy
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer

/** The microphone bridge is paused before the recognizer starts and resumed however the dictation ends. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class VoiceTalkButtonTest {
    private val typed = mutableListOf<String>()
    private val bridge = MicrophoneComponent(null)
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private lateinit var button: VoiceTalkButton

    @Before fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val service = ComponentName(app, "Recognizer")
        shadowOf(app.packageManager).apply {
            addServiceIfNotPresent(service)
            addIntentFilterForService(service, IntentFilter(RecognitionService.SERVICE_INTERFACE))
        }
        PluviaApp.xEnvironment = XEnvironment(app, null as ImageFs?).apply { addComponent(bridge) }
        val sink = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(TouchSink::class.java)) { _, _, _ -> null } as TouchSink
        button = VoiceTalkButton(activity, sink, { typed += it })
        activity.setContentView(FrameLayout(activity).apply { addView(button, ViewGroup.LayoutParams(100, 100)) })
        idle()
        // The capture thread has the microphone open.
        gate("claim", true)
    }

    @After fun tearDown() {
        PluviaApp.xEnvironment = null
    }

    @Test fun recognizerStartsOnlyAfterTheRecorderIsReleased() {
        touch(MotionEvent.ACTION_DOWN)
        assertEquals(true, dictating())
        assertNull(recognizer()?.lastRecognizerIntent)
        gate("released")
        idle()
        assertEquals("android.speech.action.RECOGNIZE_SPEECH", recognizer()!!.lastRecognizerIntent.action)
    }

    @Test fun resultResumesTheBridge() {
        dictate()
        recognizer()!!.triggerOnResults(Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("hello")) })
        assertEquals(listOf("hello"), typed)
        assertEquals(false, dictating())
    }

    @Test fun errorResumesTheBridge() {
        dictate()
        recognizer()!!.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        assertEquals(false, dictating())
    }

    @Test fun liftingBeforeTheRecorderIsReleasedCancelsAndResumes() {
        touch(MotionEvent.ACTION_DOWN)
        touch(MotionEvent.ACTION_UP)
        assertEquals(false, dictating())
        gate("released")
        idle()
        assertNull(recognizer()?.lastRecognizerIntent)
    }

    @Test fun recognizerThatNeverAnswersResumesTheBridge() {
        dictate()
        touch(MotionEvent.ACTION_CANCEL)
        assertEquals(true, dictating())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
        assertEquals(false, dictating())
    }

    @Test fun removingTheButtonResumesTheBridge() {
        dictate()
        (button.parent as ViewGroup).removeView(button)
        assertEquals(false, dictating())
    }

    @Test fun withoutTheBridgeTheRecognizerStartsAtOnce() {
        PluviaApp.xEnvironment = null
        button.onTouchEvent(event(MotionEvent.ACTION_DOWN))
        idle()
        assertEquals("android.speech.action.RECOGNIZE_SPEECH", recognizer()!!.lastRecognizerIntent.action)
        assertEquals(false, dictating())
    }

    private fun dictate() {
        touch(MotionEvent.ACTION_DOWN)
        gate("released")
        idle()
        assertEquals(true, dictating())
    }

    private fun touch(action: Int) {
        button.onTouchEvent(event(action))
        idle()
    }

    private fun event(action: Int) = MotionEvent.obtain(0, 0, action, button.width / 2f, button.height / 2f, 0)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun recognizer() = ShadowSpeechRecognizer.getLatestSpeechRecognizer()?.let { shadowOf(it) }

    private val gateField get() = MicrophoneComponent::class.java.getDeclaredField("gate").apply { isAccessible = true }.get(bridge)

    private fun gate(method: String, vararg args: Any) =
        gateField.javaClass.declaredMethods.first { it.name == method }.apply { isAccessible = true }.invoke(gateField, *args)

    private fun dictating() = gateField.javaClass.getDeclaredField("dictating").apply { isAccessible = true }.get(gateField)
}
