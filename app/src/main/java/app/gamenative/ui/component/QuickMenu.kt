package app.gamenative.ui.component

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import app.gamenative.events.AndroidEvent
import app.gamenative.PluviaApp
import androidx.compose.runtime.DisposableEffect
import android.view.KeyEvent
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.gamenative.BuildConfig
import app.gamenative.R
import app.gamenative.ui.data.PerformanceHudConfig
import app.gamenative.ui.theme.PluviaTheme
import app.gamenative.ui.util.adaptivePanelWidth
import app.gamenative.utils.LsfgVkManager
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.debug.DevQuickMenu
import app.gamenative.wow.debug.SessionTelemetry
import app.gamenative.wow.touch.UiMode
import app.gamenative.wow.ui.BackPressGuard
import app.gamenative.wow.ui.theme.Fw
import com.winlator.container.Container
import com.winlator.renderer.GLRenderer
import com.winlator.renderer.VulkanRenderer
import com.winlator.winhandler.ProcessInfo
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber

private val PanelColor = Color(0xFF0F1B24)

/** What the main page takes with frame generation, as drawn. */
private val FullHeight = 383.dp

object QuickMenuAction {
    const val KEYBOARD = 1
    const val EXIT_GAME = 3
    const val PERFORMANCE_HUD = 6
    const val PASTE = 12
    const val OPEN_HUB = 13
    const val RELOAD = 14
    const val REPORT_ISSUE = 15
    const val MARK_PROBLEM = 16
}

/** Performance HUD + FPS limiter state/callbacks as one QuickMenu parameter instead of eight —
 * XServerScreen's call site sits at the dex verifier's 255-register limit, and every argument
 * of that call costs a register there (a runtime VerifyError from exactly that was reproduced
 * on device). */
class PerformanceQuickMenuState(
    val hudEnabled: Boolean = false,
    val hudConfig: PerformanceHudConfig = PerformanceHudConfig(),
    val fpsLimiterEnabled: Boolean = true,
    val fpsLimiterTarget: Int = 60,
    val fpsLimiterMax: Int = 60,
    val onHudConfigChanged: (PerformanceHudConfig) -> Unit = {},
    val onFpsLimiterEnabledChanged: (Boolean) -> Unit = {},
    val onFpsLimiterChanged: (Int) -> Unit = {},
)

/** Frame generation's hot-reload state/callbacks as one QuickMenu parameter instead of seven — same
 * register-limit reason as [PerformanceQuickMenuState]. Its row only shows when [isAvailable]. */
class LsfgQuickMenuState(
    val isAvailable: Boolean = false,
    val multiplier: Int = 2,
    val flowScale: Float = 0.80f,
    val performanceMode: Boolean = true,
    val onMultiplierChanged: (Int) -> Unit = {},
    val onFlowScaleChanged: (Float) -> Unit = {},
    val onPerformanceModeChanged: (Boolean) -> Unit = {},
    val onBackendApplied: () -> Unit = {},
)

internal enum class QuickMenuPage(val parent: QuickMenuPage? = null) {
    MAIN, FPS(MAIN), FRAME_GEN(MAIN), PICTURE(MAIN), CONTROLS(MAIN), MORE(MAIN), STATS(MORE), PROGRAMS(MORE)
}

/** How a page moves on and where its focus goes: to its first control, or, coming back, to the control that opened [cameFrom]. */
internal class QuickMenuNav(
    private val cameFrom: QuickMenuPage?,
    private val control: FocusRequester,
    val backArrow: FocusRequester,
    val open: (QuickMenuPage) -> Unit,
    val back: () -> Unit,
    val close: () -> Unit,
    /** The screen is too short for the full height of every part. */
    val short: Boolean = false,
) {
    val first get() = if (cameFrom == null) Modifier.focusRequester(control) else Modifier

    fun opener(page: QuickMenuPage) = if (cameFrom == page) Modifier.focusRequester(control) else Modifier
}

/** What the game and the phone report now; null for what they don't. [onScreen] counts generated frames too. */
internal data class LiveStats(
    val fps: Int? = null,
    val onScreen: Int? = null,
    val battery: Int? = null,
    val temperature: Int? = null,
    val frameGenStopped: Boolean = false,
)

private fun readLiveStats(context: Context, container: Container?, generating: Boolean): LiveStats {
    val onScreen = container?.takeIf { generating }?.let(LsfgVkManager::readMeasuredFps)?.roundToInt()?.takeIf { it > 0 }
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    val tenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
    return LiveStats(
        fps = onScreen ?: SessionTelemetry.fps()?.roundToInt()?.takeIf { it > 0 },
        onScreen = onScreen,
        battery = if (level >= 0 && scale > 0) level * 100 / scale else null,
        temperature = if (tenths > 0) tenths / 10 else null,
    )
}

@Composable
fun QuickMenu(
    isVisible: Boolean,
    onDismiss: () -> Unit,
    onItemSelected: (Int) -> Boolean,
    renderer: VulkanRenderer? = null,
    glRenderer: GLRenderer? = null,
    container: Container? = null,
    wineProcesses: List<ProcessInfo> = emptyList(),
    isWineProcessesLoading: Boolean = false,
    onToolsVisibilityChanged: (Boolean) -> Unit = {},
    onEndWineProcess: (ProcessInfo) -> Unit = {},
    performance: PerformanceQuickMenuState = PerformanceQuickMenuState(),
    lsfg: LsfgQuickMenuState = LsfgQuickMenuState(),
    onAnimationComplete: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (BuildConfig.DEV && container != null) DevQuickMenu(container, lsfg)

    val context = LocalContext.current
    var page by rememberSaveable { mutableStateOf(QuickMenuPage.MAIN) }
    var cameFrom by remember { mutableStateOf<QuickMenuPage?>(null) }
    var refused by remember { mutableStateOf<FrameGenEngine?>(null) }
    var wasVisible by remember { mutableStateOf(isVisible) }
    // Not in an effect: that would draw the page of the last time first.
    if (wasVisible != isVisible) {
        wasVisible = isVisible
        if (isVisible) {
            page = QuickMenuPage.MAIN
            cameFrom = null
            refused = null
        }
    }

    val panelFocus = remember { FocusRequester() }
    val controlFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val goBack = {
        page.parent?.let {
            cameFrom = page
            page = it
        } ?: onDismiss()
    }
    val nav = QuickMenuNav(
        cameFrom = cameFrom,
        control = controlFocus,
        backArrow = backFocus,
        open = {
            cameFrom = null
            page = it
        },
        back = goBack,
        close = onDismiss,
        short = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height - WindowInsets.statusBars.getTop(this)).toDp() } < FullHeight,
    )

    val generating = lsfg.isAvailable && lsfg.multiplier >= 2
    val live by produceState(LiveStats(), isVisible, container, generating) {
        while (isVisible) {
            val stopped = generating && container != null && LsfgVkManager.rendererGaveUp(container)
            value = withContext(Dispatchers.IO) { readLiveStats(context, container, generating) }.copy(frameGenStopped = stopped)
            delay(1_000)
        }
    }

    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = isVisible

    LaunchedEffect(visibleState.currentState, visibleState.isIdle) {
        if (visibleState.isIdle) {
            onAnimationComplete(visibleState.currentState)
        }
    }

    BackHandler(enabled = isVisible) {
        if (BackPressGuard.onCallback(SystemClock.uptimeMillis())) goBack()
    }

    // Back as a key goes past the dispatcher, straight to the game screen, which closes the whole menu.
    val onPage = isVisible && page != QuickMenuPage.MAIN
    DisposableEffect(onPage) {
        val onKey: (AndroidEvent.KeyEvent) -> Boolean = { (event) ->
            val isBack = event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_DOWN
            if (isBack && BackPressGuard.onKeyDown(SystemClock.uptimeMillis(), event.repeatCount)) goBack()
            isBack
        }
        if (onPage) PluviaApp.events.on<AndroidEvent.KeyEvent, Boolean>(onKey)
        onDispose { PluviaApp.events.off<AndroidEvent.KeyEvent, Boolean>(onKey) }
    }

    // By touch no control takes focus, so the panel does: the open menu gets the keys, and the phone keyboard closes.
    val touch = LocalInputModeManager.current.inputMode == InputMode.Touch

    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        AnimatedVisibility(
            visible = isVisible,
            enter = fadeIn(animationSpec = tween(200)),
            exit = fadeOut(animationSpec = tween(150)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF050608).copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }

        AnimatedVisibility(
            visibleState = visibleState,
            enter = slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = tween(200),
            ),
            exit = slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = tween(150),
            ),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            // Off, 30, 40 and 60 fit the drawn width; each choice more on a faster screen needs its own 48 dp.
            val choices = fpsLimitChoices(performance.fpsLimiterMax).size
            val panelWidth = adaptivePanelWidth(if (choices > 4) 440.dp else if (choices > 3) 400.dp else 373.dp)

            Surface(
                modifier = Modifier.fillMaxHeight(),
                shape = RectangleShape,
                color = PanelColor,
                tonalElevation = 0.dp,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .drawWithContent {
                            drawContent()
                            val stroke = 1.dp.toPx()
                            drawLine(
                                color = Fw.DialogLine,
                                start = Offset(stroke / 2f, 0f),
                                end = Offset(stroke / 2f, size.height),
                                strokeWidth = stroke,
                            )
                        }
                        .statusBarsPadding()
                        // With the camera on this side the panel is wider by it, so no control lies under the camera.
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End))
                        .width(panelWidth)
                        .focusRequester(panelFocus)
                        .focusProperties { canFocus = touch }
                        .focusTarget(),
                ) {
                    when (page) {
                        QuickMenuPage.MAIN -> QuickMenuMain(nav, isVisible, live, performance, lsfg, refused, container, hasPicture = renderer != null || glRenderer != null, onItemSelected)
                        QuickMenuPage.FPS -> FpsPage(nav, performance, generating)
                        QuickMenuPage.FRAME_GEN -> FrameGenPage(nav, lsfg, container, live, refused, onRefused = { refused = it })
                        QuickMenuPage.PICTURE -> when {
                            renderer != null -> VulkanPicturePage(nav, renderer, container)
                            glRenderer != null -> GLPicturePage(nav, glRenderer, container)
                            else -> LoadingPage(nav, R.string.fw_qm_picture)
                        }
                        QuickMenuPage.CONTROLS -> ControlsPage(nav)
                        QuickMenuPage.MORE -> MorePage(nav, performance, wineProcesses.size.takeUnless { isWineProcessesLoading }, onToggleStats = { onItemSelected(QuickMenuAction.PERFORMANCE_HUD) })
                        QuickMenuPage.STATS -> StatsPage(nav, performance)
                        QuickMenuPage.PROGRAMS -> ProgramsPage(nav, wineProcesses, isWineProcessesLoading, onEndWineProcess)
                    }
                }
            }
        }
    }

    val showsPrograms = isVisible && (page == QuickMenuPage.MORE || page == QuickMenuPage.PROGRAMS)
    LaunchedEffect(showsPrograms) { onToolsVisibilityChanged(showsPrograms) }

    LaunchedEffect(isVisible, page, touch) {
        if (!isVisible) return@LaunchedEffect
        repeat(3) { attempt ->
            val taken = runCatching { (if (touch) panelFocus else controlFocus).requestFocus(FocusDirection.Enter) }
            if (taken.getOrDefault(false)) return@LaunchedEffect
            Timber.w(taken.exceptionOrNull(), "QuickMenu: %s took no focus on attempt=%d", page, attempt)
            delay(80)
        }
        // A page still loading has no control yet.
        runCatching { backFocus.requestFocus() }
    }
}

/** Also Settings › Controls, so both places offer the same UI mode choice. */
internal val UiModeLabels = mapOf(
    UiMode.AUTO to R.string.fw_qm_ui_mode_auto, UiMode.TOUCH to R.string.fw_qm_ui_mode_touch,
    UiMode.PAD to R.string.fw_qm_ui_mode_pad, UiMode.DESKTOP to R.string.fw_qm_ui_mode_desktop,
)

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun Preview_QuickMenu() {
    PluviaTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            QuickMenu(
                isVisible = true,
                onDismiss = {},
                onItemSelected = { false },
            )
        }
    }
}
