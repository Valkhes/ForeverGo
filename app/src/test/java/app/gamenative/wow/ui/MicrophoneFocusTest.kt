package app.gamenative.wow.ui

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.gamenative.wow.ui.theme.ForeverGoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w832dp-h384dp-land-xhdpi")
class MicrophoneFocusTest {
    /** A window reads the mode when it opens. */
    @get:Rule(order = 0)
    val controllerMode = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theSwitchKeepsTheFocusWhenTheWarningComesAndGoes() {
        val app = shadowOf(context as Application)
        app.grantPermissions(Manifest.permission.RECORD_AUDIO)
        GameMicrophone.setOn(context, true)
        // Its own lifecycle: stopping the activity takes the focus by itself.
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        rule.setContent { CompositionLocalProvider(LocalLifecycleOwner provides owner) { ForeverGoTheme { MicrophoneSection { row, problem -> Column { row(Modifier); problem?.invoke() } } } } }
        val switch = rule.onNode(hasText("Voice chat") and hasClickAction())
        switch.requestFocus()

        listOf(true, false).forEach { refused ->
            rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.STARTED }
            if (refused) app.denyPermissions(Manifest.permission.RECORD_AUDIO) else app.grantPermissions(Manifest.permission.RECORD_AUDIO)
            rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
            rule.onNodeWithText("Allow microphone").let { if (refused) it.assertExists() else it.assertDoesNotExist() }
            switch.assertIsFocused()
        }
    }
}
