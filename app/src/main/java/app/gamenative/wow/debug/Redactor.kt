package app.gamenative.wow.debug

import android.content.Context
import app.gamenative.ui.screen.wow.BattleNetSignIn
import app.gamenative.ui.screen.wow.GamePath
import app.gamenative.wow.product.GameAccounts
import app.gamenative.wow.product.GameVersion
import java.io.File
import java.net.URLEncoder

/**
 * Takes personal data out of a text: the [secrets] wherever they are, also URL-encoded, the [names] as whole words in any
 * case, the folders of [gameRoot], and everything the patterns below know by its shape. Secrets shorter than 4 characters
 * and names shorter than 3 would hit ordinary words and are left alone.
 */
internal class Redactor(secrets: Collection<String>, names: Collection<String> = emptyList(), gameRoot: String? = null) {
    private val secrets = secrets.filter { it.length >= 4 }.sortedByDescending { it.length }.map(::inAnyEncoding)

    // Addons and chat write a realm without its spaces and apostrophes.
    private val names = names.flatMap { listOf(it, it.filter(Char::isLetterOrDigit)) }
        .filter { it.length >= 3 }
        .distinct()
        .sortedByDescending { it.length }
        .takeIf { it.isNotEmpty() }
        ?.joinToString("|", """(?<![\p{L}\p{N}])(?:""", """)(?![\p{L}\p{N}])""") { Regex.escape(it) }
        ?.toRegex(RegexOption.IGNORE_CASE)

    /** The game's folder below its storage volume, unless it's the app's own default. */
    private val folder = gameRoot?.let { VOLUME.replaceFirst(it, "") }
        ?.takeIf { it.length > 1 && it != "/" + GameVersion.FOREVER.defaultFolder }

    fun clean(text: String): String {
        var out = text
        secrets.forEach { out = it.replace(out, "[redacted]") }
        if (folder != null) out = out.replace(folder, "/[game folder]")
        out = ACCOUNT_LINE.replace(out) { if (isPersonalAccount(it.groupValues[2])) it.groupValues[1] + "[name]" else it.value }
        PATTERNS.forEach { (pattern, replacement) -> out = pattern.replace(out, replacement) }
        return names?.replace(out, "[name]") ?: out
    }

    companion object {
        private val VOLUME = Regex("""^/storage/(?:emulated/\d+|[^/]+)""")
        private val ACCOUNT_LINE = Regex("""(game info received\b[^\r\n]*?\bname=")([^"\r\n]*)""")
        private val REALM_LINE = Regex("""(realmEntry="[^\r\n]*?"name":")([^"\r\n]*)""")
        private val DEFAULT_ACCOUNT = Regex("""WoW\d+""", RegexOption.IGNORE_CASE)
        private const val OCTET = """(?:25[0-5]|2[0-4]\d|1?\d?\d)"""

        private const val MAILBOX = "[A-Za-z0-9._%+-]"

        private val PATTERNS = listOf(
            // Only from the start of a run or right after another email: trying every position takes minutes on long unbroken text.
            Regex("""(?:(?<!$MAILBOX)|\G)$MAILBOX+(?:@|%40)[A-Za-z0-9.-]+\.[A-Za-z]{2,}""") to "[email]",
            // The WTF account folder ("123456789#1") names the Battle.net account.
            Regex("""\b\d{6,}#\d+\b""") to "[account]",
            Regex("""(?<![\p{L}\p{N}])\p{L}[\p{L}\p{N}]{2,11}#\d{4,}\b""") to "[battletag]",
            REALM_LINE to "$1[realm]",
            Regex("""(\b(?:wowRealmAddress|sourceRealmAddress|realmAddress|cfgRealmsID)"?[=:]"?)[\d-]+""") to "$1[realm]",
            // A crash report's header.
            Regex("""(?im)^([^\w\r\n]*(?:realm|local player|player name|character)[ \t]*:[ \t]*)\S.*$""") to "$1[redacted]",
            Regex("""\bPlayer-\d+-[0-9A-Fa-f]{8}\b""") to "[character]",
            // Up to Beta 4 Test 4 the debug log held what was typed, and app.log outlives the update.
            Regex("""(IMEInputReceiver: (?:commitText called with: |Sent U\+|couldn't type U\+)).*""") to "$1[typed text]",
            // Battle.net names a cookie after the signed-in device.
            Regex("""(auth\.permit\.)[0-9a-f]+""") to "$1[id]",
            Regex("""(/(?:storage|mnt/media_rw)/)[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}\b""") to "$1[sd card]",
            // A network adapter's address, before the IPv6 rules below take it for one.
            Regex("""(?<![\w:-])(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}(?![\w:-])|(?<![\w:-])(?:[0-9A-Fa-f]{2}-){5}[0-9A-Fa-f]{2}(?![\w:-])""") to "[mac]",
            Regex("""(?i)(\bb?ssid"?\s*[=:]\s*)(?:"[^"\r\n]*"|[^\s,;]+)""") to "$1[network]",
            Regex("""(?i)(\b(?:serial(?:[ _]?(?:no|number))?|android[_ ]?id|imei|ro\.(?:boot\.)?serialno)\]?"?\s*[=:]\s*\[?"?)(?=[\w-]*\d)[\w-]{6,}""") to "$1[serial]",
            Regex("""(?i)(\b(?:[\w-]*(?:token|ticket|password|passwd|cookie|secret)|authorization)"?\s*[=:]\s*"?(?:bearer\s+)?)[^\s"&;,]{6,}""") to "$1[redacted]",
            // Every address but loopback: the player's can't be told from a server's.
            Regex("""(?<![\w.])(?!127\.|0\.0\.0\.0)$OCTET(?:\.$OCTET){3}(?![\w.]*\w)""") to "[ip]",
            Regex("""(?<![\w:])(?:[0-9A-Fa-f]{1,4}:){5,7}[0-9A-Fa-f]{1,4}(?![\w:])""") to "[ip]",
            Regex("""(?<![\w:])(?:[0-9A-Fa-f]{1,4}:){1,7}(?::[0-9A-Fa-f]{1,4}){1,7}(?![\w:])""") to "[ip]",
        )

        /** Encoders differ in which characters they escape and in the case of the digits. */
        private fun inAnyEncoding(secret: String) = secret.codePoints().toArray().joinToString("") { code ->
            val char = String(Character.toChars(code))
            val encoded = URLEncoder.encode(char, "UTF-8")
            when (encoded) {
                char -> Regex.escape(char)
                "+" -> """(?: |\+|%20)"""
                else -> "(?:${Regex.escape(char)}|(?i:$encoded))"
            }
        }.toRegex()

        /** Battle.net calls accounts WoW1, WoW2 and so on until the player names them, often after themselves. */
        fun isPersonalAccount(name: String) = !DEFAULT_ACCOUNT.matches(name)

        /** The game accounts and realms a game log names. */
        fun namesIn(log: String): List<String> {
            fun names(line: Regex) = line.findAll(log).map { it.groupValues[2] }.toList()
            return names(ACCOUNT_LINE).filter(::isPersonalAccount) + names(REALM_LINE)
        }

        /**
         * For this device: the saved login, the game account picked in Account, and the accounts, realms and characters the
         * game in [game] has settings for or names in its [logs].
         */
        fun of(context: Context, game: File?, logs: Collection<String>, secrets: Collection<String> = emptyList()): Redactor {
            val config = runCatching { File(game, "WTF/Config.wtf").readLines() }.getOrDefault(emptyList())
            val accounts = (GameAccounts.namesIn(config) + listOfNotNull(GameAccounts.chosen)).filter(::isPersonalAccount)
            val login = BattleNetSignIn.load(context)?.let { listOf(it.email, it.password) }.orEmpty()
            val names = accounts + settingsNames(game) + logs.flatMap(::namesIn)
            return Redactor(secrets + login, names, game?.parent ?: GamePath.load(context))
        }

        /** WTF/Account/<account>/<realm>/<character>. */
        private fun settingsNames(game: File?): List<String> {
            fun folders(dir: File) = dir.listFiles().orEmpty().filter { it.isDirectory && it.name != "SavedVariables" }
            val accounts = folders(File(game ?: return emptyList(), "WTF/Account"))
            val realms = accounts.flatMap(::folders)
            // An account folder is a name or a number, "123456789#1".
            val characters = realms.flatMap(::folders)
            return (accounts + realms + characters).map { it.name.substringBefore('#') }.filter(::isPersonalAccount)
        }
    }
}
