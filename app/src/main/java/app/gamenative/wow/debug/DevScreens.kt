package app.gamenative.wow.debug

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import app.gamenative.ui.component.LsfgQuickMenuState
import app.gamenative.wow.ui.LauncherController
import com.winlator.container.Container

/**
 * Dev builds: the running game's Quick Menu controls and the launcher, so the ADB control in src/dev runs the same functions a tap does.
 * Callers check BuildConfig.DEV. Written on the main thread.
 */
internal object DevScreens {
    class QuickMenu(val container: Container, val lsfg: LsfgQuickMenuState)

    @Volatile
    var quickMenu: QuickMenu? = null

    /** The last launcher, kept while the game has the screen: a report needs what it knows. */
    @Volatile
    var launcher: LauncherController? = null

    /** Window px from the top to just under the status box; 0 without one. The launcher keeps its content below it. */
    var statusBoxBottom by mutableIntStateOf(0)
}

@Composable
internal fun DevQuickMenu(container: Container, lsfg: LsfgQuickMenuState) = DisposableEffect(container, lsfg) {
    val menu = DevScreens.QuickMenu(container, lsfg)
    DevScreens.quickMenu = menu
    onDispose { if (DevScreens.quickMenu === menu) DevScreens.quickMenu = null }
}
