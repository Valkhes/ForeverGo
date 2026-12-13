package app.gamenative.wow.ui

import org.junit.Test
import org.junit.Before
import android.content.Context
import org.junit.runner.RunWith
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.robolectric.RobolectricTestRunner
import androidx.test.core.app.ApplicationProvider

@RunWith(RobolectricTestRunner::class)
class TouchTourStateTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun clean() {
        context.getSharedPreferences("wow_settings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun missingKeyIsNotDone() {
        assertFalse(TouchTourState.done(context))
    }

    @Test fun setDoneWritesTouchTourDone() {
        TouchTourState.setDone(context, true)
        assertTrue(TouchTourState.done(context))
        val prefs = context.getSharedPreferences("wow_settings", Context.MODE_PRIVATE)
        assertTrue(prefs.getBoolean("touch_tour_done", false))
        TouchTourState.setDone(context, false)
        assertFalse(TouchTourState.done(context))
        assertFalse(prefs.getBoolean("touch_tour_done", true))
    }
}
