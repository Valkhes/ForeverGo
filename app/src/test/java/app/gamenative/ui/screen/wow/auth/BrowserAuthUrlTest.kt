package app.gamenative.ui.screen.wow.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserAuthUrlTest {
    @Test
    fun acceptsOnlyBattleNetHttpsChallenges() {
        assertTrue(BrowserAuthUrl.isInitialUrl("https://eu.battle.net/login/en/?app=wow"))
        assertTrue(BrowserAuthUrl.isInitialUrl("https://BATTLE.NET:443/login"))
        listOf(
            "http://eu.battle.net/login",
            "https://battle.net.evil.example/login",
            "https://evilbattle.net/login",
            "https://battle.net@evil.example/login",
            "https://user@battle.net/login",
            "https://battle.net:444/login",
            "https://battle.net./login",
            "https://battle.net\\@evil.example/login",
            "javascript:alert(1)",
            "https://blizzard.com/login",
            "https://battle.net/login\n",
            "https://battle.net/" + "x".repeat(16_384),
        ).forEach { assertFalse(it, BrowserAuthUrl.isInitialUrl(it)) }
    }

    @Test
    fun acceptsBlizzardAuthNavigationWithoutDomainConfusion() {
        assertTrue(BrowserAuthUrl.isNavigationUrl("https://account.blizzard.com/login"))
        assertTrue(BrowserAuthUrl.isNavigationUrl("https://account.battlenet.com.cn/login"))
        assertFalse(BrowserAuthUrl.isNavigationUrl("https://account.blizzard.com.evil.example/login"))
        assertFalse(BrowserAuthUrl.isNavigationUrl("file:///storage/emulated/0/login.txt"))
        assertFalse(BrowserAuthUrl.isNavigationUrl("intent://login"))
    }

    @Test
    fun acceptsExactThirdPartyAuthHostsOnlyForNavigation() {
        listOf(
            "https://accounts.google.com/o/oauth2/auth",
            "https://accounts.youtube.com/accounts/SetSID",
            "https://gds.google.com/web/chip",
            "https://appleid.apple.com/auth/authorize",
            "https://idmsa.apple.com/appleauth/auth/signin",
            "https://discord.com/oauth2/authorize",
            "https://www.facebook.com/v18.0/dialog/oauth",
            "https://m.facebook.com/login.php",
            "https://login.live.com/oauth20_authorize.srf",
            "https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize",
            "https://accounts.nintendo.com/connect/1.0.0/authorize",
            "https://ca.account.sony.com/api/authz/v3/oauth/authorize",
            "https://steamcommunity.com/openid/login",
        ).forEach { url ->
            assertTrue(url, BrowserAuthUrl.isNavigationUrl(url))
            assertFalse(url, BrowserAuthUrl.isInitialUrl(url))
        }

        // Exact host match only: arbitrary subdomains, lookalikes, non-HTTPS, and non-443 ports stay refused.
        listOf(
            "http://accounts.google.com/o/oauth2/auth",
            "https://evil.accounts.google.com/o/oauth2/auth",
            "https://accounts.google.com.evil.example/o/oauth2/auth",
            "https://accounts.google.com:8443/o/oauth2/auth",
            "https://www.google.com/",
            "https://www.youtube.com/",
            "https://evil.discord.com/oauth2/authorize",
        ).forEach { assertFalse(it, BrowserAuthUrl.isNavigationUrl(it)) }

        // Third-party hosts must never be treated as Battle.net login steps.
        assertFalse(BrowserAuthUrl.isLoginStep("https://accounts.google.com/login/password", "password"))
        assertFalse(BrowserAuthUrl.isLoginStep("https://discord.com/login/authenticator", "authenticator"))
    }

    @Test
    fun recognizesLoginStepsWithOrWithoutLocale() {
        assertTrue(BrowserAuthUrl.isLoginStep("https://eu.account.battle.net/login/authenticator", "authenticator"))
        assertTrue(BrowserAuthUrl.isLoginStep("https://eu.account.battle.net/login/en-us/authenticator", "authenticator"))
        assertTrue(BrowserAuthUrl.isLoginStep("https://eu.account.battle.net/login/en-us/password", "password"))
        assertTrue(BrowserAuthUrl.isLoginStep("https://eu.account.battle.net/login/en-us/password?app=wow", "password"))
        assertFalse(BrowserAuthUrl.isLoginStep("https://eu.account.battle.net/login/", "authenticator"))
        assertFalse(BrowserAuthUrl.isLoginStep("https://eu.account.battle.net/login/en-us/password", "authenticator"))
        assertFalse(BrowserAuthUrl.isLoginStep("https://evil.example/login/authenticator", "authenticator"))
        assertFalse(BrowserAuthUrl.isLoginStep("http://eu.account.battle.net/login/authenticator", "authenticator"))
    }

    @Test
    fun capturesExactRedirectAndDecodesTicketOnce() {
        assertEquals("EU-ABC-123", BrowserAuthUrl.ticket("http://localhost:0/?ST=EU-ABC-123")?.decodeToString())
        assertEquals("token+value", BrowserAuthUrl.ticket("http://localhost:0/?ST=token%2Bvalue")?.decodeToString())
        assertEquals("%20", BrowserAuthUrl.ticket("http://localhost:0/?ST=%2520")?.decodeToString())
    }

    @Test
    fun takesTheTicketWhenBattleNetAddsOtherParameters() {
        assertEquals("EU-ABC-123", BrowserAuthUrl.ticket("http://localhost:0/?ST=EU-ABC-123&accountId=1")?.decodeToString())
        assertEquals("EU-ABC-123", BrowserAuthUrl.ticket("http://localhost:0/?region=EU&ST=EU-ABC-123")?.decodeToString())
        assertEquals("EU-ABC-123", BrowserAuthUrl.ticket("http://localhost:0/?ST=EU-ABC-123&flowTrackingId=")?.decodeToString())
    }

    @Test
    fun refusesAnEncodedSecondTicketName() {
        assertNull(BrowserAuthUrl.ticket("http://localhost:0/?ST=x&%53T=y"))
        assertNull(BrowserAuthUrl.ticket("http://localhost:0/?%53T=x"))
        assertNull(BrowserAuthUrl.ticket("http://localhost:0/?flowTrackingId=0f8b1c2d"))
    }

    @Test
    fun describeGivesTheShapeOfARefusedAddressWithoutValues() {
        val shape = BrowserAuthUrl.describe("https://eu.example.com:8443/secret/path?ref=secret-value&ST=ticket-secret#frag")
        assertEquals("https://eu.example.com:8443, a path, query names ref,ST, a fragment", shape)
        assertEquals("http://localhost:0, no path, query names ST", BrowserAuthUrl.describe("http://localhost:0/?ST=ticket-secret"))
        assertEquals("intent: address", BrowserAuthUrl.describe("intent:secret#Intent;scheme=x;end"))
    }

    @Test
    fun rejectsRedirectLookalikesAndAmbiguousParameters() {
        listOf(
            "https://localhost:0/?ST=x",
            "http://localhost:1/?ST=x",
            "http://127.0.0.1:0/?ST=x",
            "http://localhost.evil.example:0/?ST=x",
            "http://localhost:0.evil.example/?ST=x",
            "http://user@localhost:0/?ST=x",
            "http://localhost:0/other?ST=x",
            "http://localhost:0/?ST=x#fragment",
            "http://localhost:0/?ST=x&ST=y",
            "http://localhost:0/?other=y&ST=x&ST=z",
            "http://localhost:0/?ST=x;ST=y",
            "http://localhost:0/?%53T=x",
            "http://localhost:0/?st=x",
            "http://localhost:0/?ST=",
        ).forEach { assertNull(it, BrowserAuthUrl.ticket(it)) }
    }

    @Test
    fun rejectsNonAsciiWhitespaceAndOversizedTickets() {
        listOf("a+b", "a%20b", "%00", "%0A", "%7F", "%C3%A9", "%GG", "x".repeat(2049)).forEach {
            assertNull(it.take(32), BrowserAuthUrl.ticket("http://localhost:0/?ST=$it"))
        }
        assertEquals(2048, BrowserAuthUrl.ticket("http://localhost:0/?ST=${"x".repeat(2048)}")?.size)
    }

    @Test
    fun displayOriginDoesNotExposePathOrQuerySecrets() {
        assertEquals("https://eu.battle.net", BrowserAuthUrl.displayOrigin("https://eu.battle.net/path-secret?ST=query-secret#fragment-secret"))
        assertNull(BrowserAuthUrl.displayOrigin("http://localhost:0/?ST=secret"))
        assertNull(BrowserAuthUrl.displayOrigin("https://user:secret@battle.net/"))
    }
}
