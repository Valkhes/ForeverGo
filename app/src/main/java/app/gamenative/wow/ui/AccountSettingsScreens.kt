package app.gamenative.wow.ui

import app.gamenative.utils.writeTextSafely
import java.io.File
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.BoxWithConstraints

import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.product.WowProduct
import app.gamenative.wow.ui.components.Links
import app.gamenative.wow.product.GameAccounts
import app.gamenative.wow.ui.components.FwChip
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwTopBar
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.ui.screen.wow.auth.BattleNetBrowserLogin
import app.gamenative.wow.ui.components.FwField
import app.gamenative.wow.ui.components.FwGroup
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwNavRow
import app.gamenative.wow.ui.components.FwChevron
import app.gamenative.wow.ui.components.FwPickCard
import app.gamenative.wow.ui.components.fwCard
import app.gamenative.wow.ui.components.keepFocus

/** A page of its own under a bar. Without [onBack] it is one of the rail's. */
@Composable
internal fun FwPage(title: String, onBack: (() -> Unit)?, content: @Composable () -> Unit) {
    val group = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().imePadding()) {
        FwTopBar(title, onBack)

        Column(
            Modifier
                .weight(1f)
                // The cap goes first: after fillMaxWidth the width is fixed and a later widthIn has no effect.
                .widthIn(max = 802.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 21.dp, vertical = 12.dp)
                .keepFocus(group),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

@Composable
fun AccountScreen(launcher: LauncherController, onBack: () -> Unit, onEditLogin: () -> Unit) {
    val context = LocalContext.current
    var browser by remember { mutableStateOf(BattleNetBrowserLogin.enabled(context)) }
    val pick = { on: Boolean ->
        BattleNetBrowserLogin.setEnabled(context, on)
        browser = on
    }
    FwPage(stringResource(R.string.fw_account), onBack = null) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 560.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LoginSection(launcher, onEditLogin)
                    SignInSection(launcher, browser, pick)
                    GameAccountSection(launcher)
                    AccountHelp(browser)
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        LoginSection(launcher, onEditLogin)
                        GameAccountSection(launcher)
                    }

                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        SignInSection(launcher, browser, pick)
                        AccountHelp(browser)
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsHeading(title)
        content()
    }
}

/** For what ends in a button, whose 48 dp target already leaves room below it. */
@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().fwCard().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoginSection(launcher: LauncherController, onEditLogin: () -> Unit) = Section(stringResource(R.string.fw_battle_net_login)) {
    SectionCard {
        if (launcher.hasSavedLogin) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(FwIcons.Checked, contentDescription = null, tint = Fw.Ok, modifier = Modifier.size(19.dp))
                Text(stringResource(R.string.fw_login_saved_on_this_device), style = Fw.RowTitle)
            }
        }

        Text(stringResource(if (launcher.hasSavedLogin) R.string.fw_your_email_and_password_are_saved_on else R.string.fw_no_login_saved_save_one_to_skip), style = Fw.Data)

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (launcher.hasSavedLogin) {
                FwButton(stringResource(R.string.fw_change_login), onEditLogin, kind = FwButtonKind.Ghost, small = true)

                FwButton(stringResource(R.string.fw_forget_login), launcher::forgetLogin, kind = FwButtonKind.Danger, small = true)
            } else {
                FwButton(stringResource(R.string.fw_save_login), onEditLogin, small = true)
            }
        }
    }
}

@Composable
private fun SignInSection(launcher: LauncherController, browser: Boolean, onPick: (Boolean) -> Unit) = Section(stringResource(R.string.fw_sign_in_method)) {
    if (launcher.files.product != WowProduct.FOREVER) Text(stringResource(R.string.fw_browser_login_forever_only), style = Fw.Data.copy(color = Fw.Warn))

    SignInMethodPicker(browser, onPick)
}

/** Everything around signing in that isn't a choice, in one card. */
@Composable
private fun AccountHelp(browser: Boolean) {
    var which by remember { mutableStateOf(false) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    var how by rememberSaveable { mutableStateOf(false) }
    var signedOut by remember { mutableStateOf(false) }
    FwGroup {
        FwNavRow(stringResource(R.string.fw_sign_in_which), { which = true }, icon = FwIcons.Help)

        // The page's cookies keep the last account signed in; signing out lets another account sign in next time.
        if (browser) {
            FwSettingRow(
                title = stringResource(R.string.fw_browser_login_sign_out),
                subtitle = if (signedOut) stringResource(R.string.fw_browser_login_signed_out) else null,
                icon = FwIcons.Exit,
                onClick = {
                    BattleNetBrowserLogin.signOut()
                    signedOut = true
                },
            )
        }

        ExpandRow(stringResource(R.string.fw_can_t_log_in), FwIcons.Lock, blocked, { blocked = !blocked }) { BlockedLogin() }

        ExpandRow(stringResource(R.string.fw_how_it_works), FwIcons.AppInfo, how, { how = !how }) {
            Text(stringResource(R.string.fw_when_you_press_play_the_app_hands), style = Fw.Data)
        }
    }

    if (which) {
        FwDialog(
            title = stringResource(R.string.fw_sign_in_which),
            message = stringResource(R.string.fw_sign_in_which_browser),
            confirm = stringResource(R.string.fw_close),
            onConfirm = { which = false },
            onDismiss = { which = false },
            dismiss = null,
        ) {
            Text(stringResource(R.string.fw_sign_in_which_game), style = Fw.Secondary.copy(lineHeight = 19.sp))
        }
    }
}

@Composable
private fun ExpandRow(title: String, icon: ImageVector, open: Boolean, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column {
        FwSettingRow(title = title, icon = icon, onClick = onClick) {
            Box(Modifier.graphicsLayer { rotationZ = if (open) 90f else 0f }) { FwChevron() }
        }

        if (open) Column(Modifier.padding(start = 46.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/**
 * How the game signs in: the saved email and password (the game's own login form), or Battle.net's sign-in page, which
 * gets the game a launcher session like the Battle.net app does. Battle.net rejects the password login on devices it
 * hasn't confirmed (BLZ51914400, upstream #57). The default; the first Play asks if the player hasn't picked one.
 */
@Composable
internal fun SignInMethodPicker(selected: Boolean, onPick: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val tight = maxWidth < 352.dp
        Row(Modifier.height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FwPickCard(
                title = stringResource(R.string.fw_sign_in_battlenet),
                selected = selected,
                onClick = { onPick(true) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                icon = FwIcons.Language,
                line = stringResource(R.string.fw_sign_in_recommended),
                tall = true,
                tight = tight,
            )

            FwPickCard(
                title = stringResource(R.string.fw_sign_in_game),
                selected = !selected,
                onClick = { onPick(false) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                icon = FwIcons.Keyboard,
                line = stringResource(R.string.fw_sign_in_email),
                tall = true,
                tight = tight,
            )
        }
    }
}

/**
 * Account, Can't log in: Blizzard locks direct game logins from a network the account hasn't used (BLZ51914400,
 * after any CAPTCHA), and one sign-in on the web lifts it. BLZ51914500 is a password that didn't match.
 */
@Composable
private fun BlockedLogin() {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Text(stringResource(R.string.fw_login_blocked_hint), style = Fw.Data)
    FwButton(stringResource(R.string.fw_fix_a_blocked_login), { open = true }, kind = FwButtonKind.Ghost, small = true)
    if (open) {
        FwDialog(
            title = stringResource(R.string.fw_blocked_login),
            message = stringResource(R.string.fw_login_blocked_explanation),
            confirm = stringResource(R.string.fw_open_battle_net),
            onConfirm = {
                open = false
                Links.open(context, Links.BATTLE_NET)
            },
            onDismiss = { open = false },
            dismiss = stringResource(R.string.fw_close),
        ) {
            listOf(
                stringResource(R.string.fw_login_blocked_step_one),
                stringResource(R.string.fw_login_blocked_step_two),
                stringResource(R.string.fw_login_blocked_step_three),
                stringResource(R.string.fw_login_blocked_step_four),
            ).forEach { Text(it, style = Fw.Secondary.copy(lineHeight = 19.sp)) }
        }
    }
}

/** Account, Game account: which WoW account to play when the Battle.net login has several. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameAccountSection(launcher: LauncherController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val configWtf = launcher.files.product?.let { File(File(launcher.gamePath, it.flavorDir), "WTF/Config.wtf") }
    var current by remember { mutableStateOf(GameAccounts.chosen) }
    var typed by remember { mutableStateOf("") }
    val known by produceState(emptyList<String>(), configWtf) {
        value = withContext(Dispatchers.IO) { runCatching { GameAccounts.namesIn(configWtf!!.readLines()) }.getOrDefault(emptyList()) }
    }
    fun pick(name: String?) {
        GameAccounts.save(context, name)
        current = name
        if (name == null && configWtf != null) {
            // The app's last pick is still marked there, so the game would keep logging into it.
            scope.launch(Dispatchers.IO) {
                runCatching { if (configWtf.isFile) configWtf.writeTextSafely(GameAccounts.withoutAccountList(configWtf.readLines()).joinToString("\n") + "\n") }
            }
        }
    }
    Section(stringResource(R.string.fw_game_account)) {
        SectionCard {
            // Wraps, so the chosen account is always in sight.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FwChip(stringResource(R.string.fw_the_game_s_choice), current == null, { pick(null) })

                GameAccounts.suggestions(known, current).forEach { name -> FwChip(name, current.equals(name, ignoreCase = true), { pick(name) }) }
            }

            Text(stringResource(R.string.fw_game_account_explanation), style = Fw.Data)

            Text(stringResource(R.string.fw_game_account_type_it), style = Fw.Data)

            val name = GameAccounts.clean(typed)
            val use = {
                pick(name)
                typed = ""
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FwField(
                    value = typed,
                    onValueChange = { typed = it },
                    placeholder = stringResource(R.string.fw_account_name),
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    drawn = 36.dp,
                )

                FwButton(stringResource(R.string.fw_use), use, kind = FwButtonKind.Ghost, enabled = name != null, small = true)
            }
        }
    }
}
