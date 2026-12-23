package app.gamenative.wow.ui

import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlin.coroutines.ContinuationInterceptor

/**
 * Compose has one main-thread dispatcher for the whole process and posts to the looper only while nothing is posted yet. Robolectric
 * empties the looper after each test, so a test that writes Compose state without drawing leaves that dispatcher waiting for a
 * message that never comes. This runs what that message would have.
 */
internal fun runLostComposeDispatch() {
    val dispatcher = AndroidUiDispatcher.Main[ContinuationInterceptor]!!
    val callback = dispatcher.javaClass.getDeclaredField("dispatchCallback").apply { isAccessible = true }
    (callback.get(dispatcher) as Runnable).run()
}
