package app.gamenative.wow.ui.components

import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/** The [keepFocus] group the focus left sideways, so for the rail. */
class FocusReturn {
    var group: FocusRequester? = null
}

/** One for the whole app: its default is never replaced. */
val LocalFocusReturn = staticCompositionLocalOf { FocusReturn() }

/**
 * Around the controls of a screen, inside its scroll: going to the rail and back ends on the control it left. [group] also gives
 * the focus back by hand with `restoreFocusedChild()`. With [save] off it keeps what it had.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.keepFocus(group: FocusRequester, save: Boolean = true): Modifier {
    val back = LocalFocusReturn.current
    DisposableEffect(group) { onDispose { if (back.group === group) back.group = null } }
    return focusRequester(group)
        .focusProperties {
            exit = {
                if (save) group.saveFocusedChild()
                back.group = group.takeIf { _ -> save && (it == FocusDirection.Left || it == FocusDirection.Right) }
                FocusRequester.Default
            }
        }
        .focusGroup()
}

/**
 * For the rail: [towards] the content gives the focus back to where it came from. Not in `enter` of the group: after a restore
 * there Compose goes on searching and moves the focus once more.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.returnsFocus(towards: Key): Modifier {
    val back = LocalFocusReturn.current
    return onPreviewKeyEvent { it.key == towards && it.type == KeyEventType.KeyDown && back.group?.restoreFocusedChild() == true }
}
