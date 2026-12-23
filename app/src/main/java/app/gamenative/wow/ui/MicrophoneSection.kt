package app.gamenative.wow.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.gamenative.R
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwSwitchRow

/** Whether the game's voice chat gets the microphone. Off until the player turns it on. */
object GameMicrophone {
    private const val PREFS = "wow_settings"
    private const val KEY = "game_microphone"

    fun isOn(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun setOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }

    fun isAllowed(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Both are needed: a player may have allowed the microphone only for the Voice button. */
    fun opensAtLaunch(context: Context): Boolean = isOn(context) && isAllowed(context)
}

/**
 * Settings, Controls: lets other players hear the player in the game's voice chat. The game reads it when it starts. [place] puts
 * the row in a card, and what to do about a missing permission, if anything, near it.
 */
@Composable
internal fun MicrophoneSection(place: @Composable (row: @Composable (Modifier) -> Unit, problem: (@Composable () -> Unit)?) -> Unit) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(GameMicrophone.isOn(context)) }
    var allowed by remember { mutableStateOf(GameMicrophone.isAllowed(context)) }
    var promptGone by remember { mutableStateOf(false) }
    fun change(next: Boolean) {
        on = next
        GameMicrophone.setOn(context, next)
        NextPlay.pending = true
    }
    // The permission can change in Android's settings while the app is in the background.
    LifecycleResumeEffect(Unit) {
        allowed = GameMicrophone.isAllowed(context)
        onPauseOrDispose {}
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        if (granted) change(true)
        // Refused with no rationale to show: Android won't ask again, so its settings page is the only way left.
        val activity = context as? Activity
        val asksAgain = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
        promptGone = !granted && !asksAgain
    }
    fun ask() = request.launch(Manifest.permission.RECORD_AUDIO)
    val row = @Composable { modifier: Modifier ->
        FwSwitchRow(
            stringResource(R.string.fw_set_voice_chat),
            on,
            { if (it && !allowed) ask() else change(it) },
            modifier,
            subtitle = stringResource(R.string.fw_set_voice_chat_note),
            icon = FwIcons.Mic,
        )
    }
    val problem = @Composable {
        Column {
            NoteRow(stringResource(if (on) R.string.fw_microphone_not_heard else R.string.fw_microphone_refused))

            val fix = Modifier.padding(start = 46.dp, end = 14.dp, bottom = 6.dp)
            if (promptGone) {
                FwButton(stringResource(R.string.fw_microphone_open_settings), {
                    val page = Uri.fromParts("package", context.packageName, null)
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, page))
                }, fix, kind = FwButtonKind.Ghost, small = true)
            } else {
                FwButton(stringResource(R.string.fw_microphone_allow), ::ask, fix, kind = FwButtonKind.Ghost, small = true)
            }
        }
    }
    // One call for both, so the switch stays the same one and keeps a controller's focus.
    place(row, problem.takeUnless { allowed || (!on && !promptGone) })
}
