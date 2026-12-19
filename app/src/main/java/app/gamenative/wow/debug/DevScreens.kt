package app.gamenative.wow.debug

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import app.gamenative.ui.component.LsfgQuickMenuState
import com.winlator.container.Container

/**
 * Dev builds: the running game's Quick Menu controls, so the ADB control in src/dev runs the same functions a tap does.
 * Callers check BuildConfig.DEV. Written on the main thread.
 */
internal object DevScreens {
    class QuickMenu(val container: Container, val lsfg: LsfgQuickMenuState)

    @Volatile
    var quickMenu: QuickMenu? = null
}

@Composable
internal fun DevQuickMenu(container: Container, lsfg: LsfgQuickMenuState) = DisposableEffect(container, lsfg) {
    val menu = DevScreens.QuickMenu(container, lsfg)
    DevScreens.quickMenu = menu
    onDispose { if (DevScreens.quickMenu === menu) DevScreens.quickMenu = null }
}
