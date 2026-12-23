package app.gamenative.wow.ui.components

import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/** The [keepFocus] group the focus left sideways, so for the rail. */
class FocusReturn {
    var group: FocusRequester? = null

    /** The [keepInnerFocus] group with the focus now. */
    internal var inner: FocusRequester? = null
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
                back.inner?.saveFocusedChild()
                // The rail sends the focus on to its current entry, so this isn't always Left or Right.
                // Without [save] a group inside this one may just have named itself.
                if (save) back.group = (back.inner ?: group).takeIf { _ -> it != FocusDirection.Up && it != FocusDirection.Down }
                FocusRequester.Default
            }
        }
        .focusGroup()
}

/** For a strip with a scroll of its own inside [keepFocus], which can't see through that. It goes inside the strip's scroll. */
@Composable
fun Modifier.keepInnerFocus(): Modifier {
    val back = LocalFocusReturn.current
    val group = remember { FocusRequester() }
    DisposableEffect(group) {
        onDispose {
            if (back.group === group) back.group = null
            if (back.inner === group) back.inner = null
        }
    }
    return focusRequester(group)
        .onFocusChanged { if (it.hasFocus) back.inner = group else if (back.inner === group) back.inner = null }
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
