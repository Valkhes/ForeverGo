package app.gamenative.wow.ui

import java.io.File
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.produceState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight

import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.product.WowProduct
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.wow.ui.components.Links
import app.gamenative.wow.product.GameAccounts
import app.gamenative.wow.ui.components.FwChip
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwLink
import app.gamenative.wow.ui.components.FwTopBar
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.ui.screen.wow.auth.BattleNetBrowserLogin

@Composable
internal fun FwPage(title: String, onBack: (() -> Unit)?, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(Fw.Ground)) {
        if (onBack != null) {
            FwTopBar(title, onBack)
        } else {
            Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    title,
                    style = Fw.Title.copy(fontSize = 18.sp),
                    modifier = Modifier.padding(start = 20.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Fw.Rule))
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { content() }
    }
}

@Composable
fun AccountScreen(launcher: LauncherController, onBack: () -> Unit, onEditLogin: () -> Unit) {
    FwPage(stringResource(R.string.fw_account), onBack = null) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 600.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LoginCard(launcher, onEditLogin)
                    AccountCard(stringResource(R.string.fw_game_account)) { GameAccountSection(launcher) }
                    AccountCard(stringResource(R.string.fw_sign_in_method)) { BrowserLoginSection(launcher) }
                    AccountHelpCard()
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LoginCard(launcher, onEditLogin)
                        AccountCard(stringResource(R.string.fw_game_account)) { GameAccountSection(launcher) }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AccountCard(stringResource(R.string.fw_sign_in_method)) { BrowserLoginSection(launcher) }
                        AccountHelpCard()
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountCard(title: String? = null, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Fw.Stone, Fw.CardShape)
            .border(1.dp, Fw.Rule, Fw.CardShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null) Text(title, style = Fw.Heading)
        content()
    }
}

@Composable
private fun LoginCard(launcher: LauncherController, onEditLogin: () -> Unit) {
    AccountCard(stringResource(R.string.fw_battle_net_login)) {
        if (launcher.hasSavedLogin) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Fw.Ok, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.fw_saved), style = Fw.Text.copy(color = Fw.Ok))
            }
        }
        Text(
            if (launcher.hasSavedLogin) {
                stringResource(R.string.fw_your_email_and_password_are_saved_on)
            } else {
                stringResource(R.string.fw_no_login_saved_save_one_to_skip)
            },
            style = Fw.Text,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (launcher.hasSavedLogin) {
                FwButton(stringResource(R.string.fw_change_login), onEditLogin, kind = FwButtonKind.Ghost)
                FwButton(stringResource(R.string.fw_forget_login), launcher::forgetLogin, kind = FwButtonKind.Danger)
            } else {
                FwButton(stringResource(R.string.fw_save_login), onEditLogin)
            }
        }
    }
}

@Composable
private fun AccountHelpCard() {
    var blocked by rememberSaveable { mutableStateOf(false) }
    var how by rememberSaveable { mutableStateOf(false) }
    AccountCard {
        ExpandRow(stringResource(R.string.fw_can_t_log_in), blocked) { blocked = !blocked }
        if (blocked) BlockedLoginSection()
        ExpandRow(stringResource(R.string.fw_how_it_works), how) { how = !how }
        if (how) Text(stringResource(R.string.fw_when_you_press_play_the_app_hands), style = Fw.Secondary)
    }
}

@Composable
private fun ExpandRow(title: String, open: Boolean, onClick: () -> Unit) {
    FwSettingRow(title = title, onClick = onClick) {
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = Fw.Ash,
            modifier = Modifier.graphicsLayer { rotationZ = if (open) 90f else 0f },
        )
    }
}

/**
 * Account, Can't log in: Blizzard locks direct game logins from a network the account hasn't used (BLZ51914400,
 * after any CAPTCHA), and one sign-in on the web lifts it. BLZ51914500 is a password that didn't match.
 */
/**
 * How the game signs in: the saved email and password (the game's own login form), or Battle.net's sign-in page, which
 * gets the game a launcher session like the Battle.net app does. Battle.net rejects the password login on devices it
 * hasn't confirmed (BLZ51914400, upstream #57). The default; the first Play asks if the player hasn't picked one.
 */
@Composable
internal fun SignInMethodPicker(selected: Boolean, onPick: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        SignInCard(
            stringResource(R.string.fw_sign_in_battlenet),
            stringResource(R.string.fw_sign_in_recommended),
            selected,
            Modifier.weight(1f),
        ) { onPick(true) }
        SignInCard(
            stringResource(R.string.fw_sign_in_game),
            stringResource(R.string.fw_sign_in_email),
            !selected,
            Modifier.weight(1f),
        ) { onPick(false) }
    }
}

@Composable
private fun SignInCard(title: String, detail: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FwRow(selected = selected, onClick = onClick, modifier = modifier) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Fw.Heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = Fw.Secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BrowserLoginSection(launcher: LauncherController) {
    val context = LocalContext.current
    var browser by remember { mutableStateOf(BattleNetBrowserLogin.enabled(context)) }
    var which by remember { mutableStateOf(false) }
    if (launcher.files.product != app.gamenative.wow.product.WowProduct.FOREVER) {
        Text(stringResource(R.string.fw_browser_login_forever_only), style = Fw.Secondary.copy(color = Fw.Warn))
    }
    SignInMethodPicker(browser) {
        BattleNetBrowserLogin.setEnabled(context, it)
        browser = it
    }
    FwLink(stringResource(R.string.fw_sign_in_which), onClick = { which = true })
    if (which) {
        FwDialog(
            title = stringResource(R.string.fw_sign_in_which),
            message = stringResource(R.string.fw_sign_in_which_browser),
            confirm = stringResource(R.string.fw_close),
            onConfirm = { which = false },
            onDismiss = { which = false },
            dismiss = null,
        ) {
            Text(stringResource(R.string.fw_sign_in_which_game), style = Fw.Secondary)
        }
    }
    // The page's cookies keep the last account signed in; signing out lets another account sign in next time.
    if (browser) {
        var signedOut by remember { mutableStateOf(false) }
        FwButton(stringResource(R.string.fw_browser_login_sign_out), {
            BattleNetBrowserLogin.signOut()
            signedOut = true
        }, kind = FwButtonKind.Ghost)
        if (signedOut) Text(stringResource(R.string.fw_browser_login_signed_out), style = Fw.Secondary)
    }
}

@Composable
private fun BlockedLoginSection() {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Text(stringResource(R.string.fw_login_blocked_hint), style = Fw.Secondary)
    FwButton(stringResource(R.string.fw_fix_a_blocked_login), { open = true }, kind = FwButtonKind.Ghost)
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
            ).forEach { Text(it, style = Fw.Text) }
        }
    }
}

/** Account, Game account: which WoW account to play when the Battle.net login has several. */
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
                runCatching { if (configWtf.isFile) configWtf.writeText(GameAccounts.withoutAccountList(configWtf.readLines()).joinToString("\n") + "\n") }
            }
        }
    }
    Text(stringResource(R.string.fw_game_account_explanation), style = Fw.Secondary)
    Text(stringResource(R.string.fw_game_account_type_it), style = Fw.Secondary)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FwChip(stringResource(R.string.fw_the_game_s_choice), current == null, { pick(null) })
        GameAccounts.suggestions(known, current).forEach { name ->
            FwChip(name, current.equals(name, ignoreCase = true), { pick(name) })
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            typed,
            { typed = it },
            Modifier.weight(1f),
            singleLine = true,
            label = { Text(stringResource(R.string.fw_account_name)) },
            textStyle = Fw.Text,
        )
        val name = GameAccounts.clean(typed)
        FwButton(stringResource(R.string.fw_use), {
            pick(name)
            typed = ""
        }, enabled = name != null)
    }
}
