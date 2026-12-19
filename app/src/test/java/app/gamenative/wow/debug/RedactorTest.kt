package app.gamenative.wow.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented data in the formats the game's logs use. */
class RedactorTest {
    private fun clean(text: String) = Redactor(emptyList()).clean(text)

    private fun accountLine(name: String) =
        """12/15 10:00:00.000  [N][Connection] Battle.net account service game info received name="$name" numGameAccounts="2""""

    @Test
    fun secretsAndEmails() {
        val text = "login player@example.com with hunter22 then other.person@mail.co.uk, ok"
        assertEquals("login [email] with [redacted] then [email], ok", Redactor(listOf("hunter22", "ok")).clean(text))
    }

    @Test
    fun urlEncodedSecrets() {
        val redactor = Redactor(listOf("p@ss! wörd/1", "player+wow@example.com"))
        val forms = listOf(
            "p@ss! wörd/1", "p%40ss%21+w%C3%B6rd%2F1", "p%40ss!%20w%c3%b6rd%2f1", "player+wow@example.com", "player%2Bwow%40example.com",
        )
        forms.forEach { assertEquals(it, "x=[redacted]&y", redactor.clean("x=$it&y")) }
        assertEquals("other text stays", "P@SS! WÖRD/1", redactor.clean("P@SS! WÖRD/1"))
    }

    @Test
    fun emailsAfterOtherText() {
        for (email in listOf("some.player+1@mail.example.com", "some.player%40example.com")) {
            for (before in listOf("=", "\"", ":", "/", " ", "'", "<", "&u=", "é")) {
                assertEquals("$before[email]\"", clean("$before$email\""))
            }
            // The part of the run before it can't be told from the address and goes too.
            assertEquals("?[email]%26x", clean("?mail%3D$email%26x"))
        }
        assertEquals("[email][email],[email]", clean("a@example.com%2Cb@example.com,c%40example.com"))
        assertEquals("100%40 @home a@b", clean("100%40 @home a@b"))
    }

    @Test
    fun longUnbrokenTextIsFast() {
        for (part in listOf("a", "1", "aB3%", "a.", "a@", "a%40", "a%40b.c", "a@b.c", "F0:", "1.")) {
            val text = part.repeat(1_000_000 / part.length)
            val start = System.nanoTime()
            val cleaned = clean("$text player@example.com")
            val millis = (System.nanoTime() - start) / 1_000_000
            assertTrue(part, cleaned.endsWith("[email]"))
            assertTrue("$part took $millis ms", millis < 3_000)
        }
    }

    @Test
    fun namedGameAccountsButNotTheDefaultOnes() {
        val log = listOf("WoW1", "WoW12", "ELMERSAMPLE", "Al").joinToString("\n") { accountLine(it) }
        assertEquals(listOf("ELMERSAMPLE", "Al"), Redactor.namesIn(log))
        val cleaned = clean(log)
        assertTrue(cleaned.contains("""name="WoW1" """))
        assertTrue(cleaned.contains("""name="WoW12" """))
        assertFalse(cleaned.contains("ELMERSAMPLE"))
        assertFalse("too short to look for elsewhere, but gone from its own line", cleaned.contains("\"Al\""))
    }

    @Test
    fun namesAreWholeWordsInAnyCase() {
        val redactor = Redactor(emptyList(), listOf("Main", "Elmer's Rest"))
        assertEquals("[name] plays [name]_1 in MainActivity, domain", redactor.clean("MAIN plays main_1 in MainActivity, domain"))
        assertEquals("[name] and Bob-[name]", redactor.clean("Elmer's Rest and Bob-ElmersRest"))
    }

    @Test
    fun realms() {
        val line = """realmEntry="{"wowRealmAddress":123456789,"name":"Sample Realm 9","cfgRealmsID":4321}" realmAddress="93-4-3""""
        assertEquals(listOf("Sample Realm 9"), Redactor.namesIn(line))
        val expected = """realmEntry="{"wowRealmAddress":[realm],"name":"[realm]","cfgRealmsID":[realm]}" realmAddress="[realm]""""
        assertEquals(expected, clean(line))
    }

    @Test
    fun addressesAndIds() {
        assertEquals("Address '[ip]' and [ip]:1119", clean("Address '203.0.113.7' and 192.168.1.20:1119"))
        assertEquals("[ip] [ip] [mac]", clean("2001:db8::7 2001:db8:1:2:3:4:5:6 02:00:5e:10:00:ff"))
        assertEquals("auth.permit.[id],remember.auth.permit.[id],web.id", clean("auth.permit.0123ab,remember.auth.permit.0123ab,web.id"))
        assertEquals("[battletag] [character] [account]", clean("Elmer#12345 Player-1234-0ABCDEF1 126809765#1"))
        assertEquals("/storage/[sd card]/Games", clean("/storage/12AB-34CD/Games"))
        assertEquals("Realm: [redacted]\nLocal Player: [redacted]\nZone: 1", clean("Realm: Sample Realm\nLocal Player: Elmer, 00\nZone: 1"))
    }

    @Test
    fun versionsTimesAndServersStay() {
        val text = "level3.blizzard.com 1.60.1.71427 Windows 10.0.19045.5796 [::1]:39733 127.0.0.1 21:23:08.450 #206850 " +
            "WowConnectionNet::Initialize 0000:0000"
        assertEquals(text, clean(text))
    }

    @Test
    fun typedTextFromAnOlderDebugLog() {
        val lines = listOf("commitText called with: 'pa ss'", "Sent U+00E9 on keycode 120", "couldn't type U+00E9").joinToString("\n") { "D IME: IMEInputReceiver: $it" }
        val cleaned = clean("$lines\nD next: line")
        assertEquals(3, Regex.fromLiteral("[typed text]").findAll(cleaned).count())
        assertFalse(cleaned, listOf("pa ss", "00E9").any { it in cleaned })
        assertTrue(cleaned, cleaned.endsWith("\nD next: line"))
    }

    @Test
    fun onlyACustomGameFolder() {
        val path = "Binding drive G with path of /storage/emulated/0/Elmer Sample/WoW"
        val redactor = Redactor(emptyList(), gameRoot = "/storage/emulated/0/Elmer Sample/WoW")
        assertEquals("Binding drive G with path of /storage/emulated/0/[game folder]", redactor.clean(path))
        val default = "/storage/emulated/0/WoW Forever"
        assertEquals(default, Redactor(emptyList(), gameRoot = default).clean(default))
    }
}
