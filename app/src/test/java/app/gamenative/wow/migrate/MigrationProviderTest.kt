package app.gamenative.wow.migrate

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.content.pm.Signature
import android.net.Uri
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import androidx.test.core.app.ApplicationProvider
import app.gamenative.BuildConfig
import app.gamenative.wow.LoginVault
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class MigrationProviderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var replacedKeyStore: Provider? = null

    @Before
    fun setUp() {
        // Robolectric has no AndroidKeyStore. LoginVault seals with one, so tests install a software stand-in.
        val current = Security.getProvider("AndroidKeyStore")
        if (current !is MigrationKeyStoreProvider) {
            replacedKeyStore = current
            if (current != null) Security.removeProvider("AndroidKeyStore")
            Security.addProvider(MigrationKeyStoreProvider())
        }
        MigrationKeyStoreSpi.keys.clear()
        trustNewPackage()
    }

    @After
    fun tearDown() {
        if (Security.getProvider("AndroidKeyStore") !is MigrationKeyStoreProvider) return
        Security.removeProvider("AndroidKeyStore")
        replacedKeyStore?.let { Security.addProvider(it) }
    }

    @Test
    fun wrongCallerThrows() {
        assertThrows(SecurityException::class.java) { provider("app.someone.else").call("export_v1", null, null) }
        assertThrows(SecurityException::class.java) { provider(null).call("export_v1", null, null) }
    }

    @Test
    @Suppress("DEPRECATION")
    fun wrongSignatureThrows() {
        val info = shadowOf(context.packageManager).getInternalMutablePackageInfo(BuildConfig.NEW_PACKAGE)
        info.signatures = arrayOf(Signature(byteArrayOf(9, 9, 9)))
        info.signingInfo = null
        assertThrows(SecurityException::class.java) { provider(BuildConfig.NEW_PACKAGE).call("export_v1", null, null) }
    }

    @Test
    fun exportContainsSeededPrefsAndLogin() {
        context.getSharedPreferences("wow_settings", Context.MODE_PRIVATE).edit()
            .putString("product", "forever")
            .putInt("render", 720)
            .putLong("played", 5L)
            .putFloat("scale", 1.5f)
            .putBoolean("touch", true)
            .putStringSet("realms", setOf("area-52"))
            .commit()
        context.getSharedPreferences("battle_net_login", Context.MODE_PRIVATE).edit().putString("region", "us").commit()
        context.getSharedPreferences("not_exported", Context.MODE_PRIVATE).edit().putString("keep", "secret").commit()
        val datastore = File(context.filesDir, "datastore").apply { mkdirs() }
        File(datastore, "PluviaPreferences.preferences_pb").writeBytes(byteArrayOf(1, 2, 3))
        File(datastore, "WinlatorPreferences.preferences_pb").writeBytes(byteArrayOf(4, 5))
        File(datastore, "Other.preferences_pb").writeBytes(byteArrayOf(9))
        val profiles = File(context.filesDir, "profiles").apply { mkdirs() }
        File(profiles, "controls-1.icp").writeBytes(byteArrayOf(7, 8))
        File(profiles, "nested").mkdirs()
        LoginVault(context).save("player@example.com", "hunter2")

        val result = export()
        assertEquals(1, result.getInt("version"))
        assertTrue(result.getBoolean("complete"))
        assertEquals(arrayListOf("controls-1.icp"), result.getStringArrayList("profileNames"))

        val prefs = result.getBundle("prefs")!!
        assertEquals(
            setOf("wow_settings", "wow_forever", "wow_installs", "battle_net_login", "battle_net_browser_login"),
            prefs.keySet(),
        )
        val settings = prefs.getBundle("wow_settings")!!
        assertEquals("forever", settings.getString("product"))
        assertEquals(720, settings.getInt("render"))
        assertEquals(5L, settings.getLong("played"))
        assertEquals(1.5f, settings.getFloat("scale"), 0f)
        assertEquals(true, settings.getBoolean("touch"))
        assertEquals(setOf("area-52"), settings.getStringArrayList("realms")!!.toSet())
        assertEquals("us", prefs.getBundle("battle_net_login")!!.getString("region"))
        assertNull(prefs.getBundle("battle_net_vault"))
        assertNull(prefs.getBundle("not_exported"))

        val stored = result.getBundle("datastore")!!
        assertArrayEquals(byteArrayOf(1, 2, 3), stored.getByteArray("PluviaPreferences.preferences_pb"))
        assertArrayEquals(byteArrayOf(4, 5), stored.getByteArray("WinlatorPreferences.preferences_pb"))
        assertNull(stored.getByteArray("Other.preferences_pb"))

        val exportedProfiles = result.getBundle("profiles")!!
        assertArrayEquals(byteArrayOf(7, 8), exportedProfiles.getByteArray("controls-1.icp"))
        assertNull(exportedProfiles.getByteArray("nested"))

        val login = result.getBundle("login")!!
        assertEquals("player@example.com", login.getString("email"))
        assertEquals("hunter2", login.getString("password"))

        assertEquals("forever", context.getSharedPreferences("wow_settings", Context.MODE_PRIVATE).getString("product", null))
        assertEquals("secret", context.getSharedPreferences("not_exported", Context.MODE_PRIVATE).getString("keep", null))
        assertArrayEquals(byteArrayOf(7, 8), File(profiles, "controls-1.icp").readBytes())
        assertEquals("player@example.com" to "hunter2", LoginVault(context).load())
    }

    @Test
    fun skipsProfilesBeyondHalfMegabyte() {
        val dir = File(context.filesDir, "profiles").apply { mkdirs() }
        File(dir, "a.icp").writeBytes(ByteArray(512 * 1024))
        File(dir, "b.icp").writeBytes(byteArrayOf(1))
        File(dir, "huge.icp").writeBytes(ByteArray(512 * 1024 + 1))
        val result = export()
        val profiles = result.getBundle("profiles")!!
        assertEquals(512 * 1024, profiles.getByteArray("a.icp")!!.size)
        assertNull(profiles.getByteArray("b.icp"))
        assertNull(profiles.getByteArray("huge.icp"))
        assertTrue(result.containsKey("complete"))
        assertFalse(result.getBoolean("complete"))
        assertEquals(arrayListOf("a.icp", "b.icp", "huge.icp"), result.getStringArrayList("profileNames"))
        assertArrayEquals(byteArrayOf(1), File(dir, "b.icp").readBytes())
    }

    @Test
    fun badProfileNameIsIncomplete() {
        val dir = File(context.filesDir, "profiles").apply { mkdirs() }
        File(dir, "controls-1.icp").writeBytes(byteArrayOf(1))
        File(dir, "bad name.icp").writeBytes(byteArrayOf(2))
        val result = export()
        assertTrue(result.containsKey("complete"))
        assertFalse(result.getBoolean("complete"))
        assertEquals(arrayListOf("bad name.icp", "controls-1.icp"), result.getStringArrayList("profileNames"))
        assertArrayEquals(byteArrayOf(1), result.getBundle("profiles")!!.getByteArray("controls-1.icp"))
        assertNull(result.getBundle("profiles")!!.getByteArray("bad name.icp"))
    }

    @Test
    fun dropsProfilesWhenTheExportExceedsTheBinderCap() {
        val datastore = File(context.filesDir, "datastore").apply { mkdirs() }
        File(datastore, "PluviaPreferences.preferences_pb").writeBytes(ByteArray(600 * 1024))
        val dir = File(context.filesDir, "profiles").apply { mkdirs() }
        File(dir, "controls-1.icp").writeBytes(ByteArray(200 * 1024))
        context.getSharedPreferences("wow_settings", Context.MODE_PRIVATE).edit().putString("product", "forever").commit()
        val result = export()
        assertTrue(result.containsKey("complete"))
        assertFalse(result.getBoolean("complete"))
        assertNull(result.getBundle("profiles"))
        assertEquals("forever", result.getBundle("prefs")!!.getBundle("wow_settings")!!.getString("product"))
        assertEquals(600 * 1024, result.getBundle("datastore")!!.getByteArray("PluviaPreferences.preferences_pb")!!.size)
        assertEquals(arrayListOf("controls-1.icp"), result.getStringArrayList("profileNames"))
    }

    @Test
    fun symlinkProfileIsIncomplete() {
        val dir = File(context.filesDir, "profiles").apply { mkdirs() }
        val target = File(dir, "controls-1.icp").apply { writeBytes(byteArrayOf(1)) }
        Files.createSymbolicLink(File(dir, "link.icp").toPath(), target.toPath())
        val result = export()
        assertTrue(result.containsKey("complete"))
        assertFalse(result.getBoolean("complete"))
        assertEquals(arrayListOf("controls-1.icp"), result.getStringArrayList("profileNames"))
        assertArrayEquals(byteArrayOf(1), result.getBundle("profiles")!!.getByteArray("controls-1.icp"))
        assertNull(result.getBundle("profiles")!!.getByteArray("link.icp"))
    }

    @Test
    fun unreadableProfileIsIncomplete() {
        val file = File(File(context.filesDir, "profiles").apply { mkdirs() }, "controls-1.icp")
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(file.setReadable(false, false))
        try {
            val result = export()
            assertTrue(result.containsKey("complete"))
            assertFalse(result.getBoolean("complete"))
            assertEquals(arrayListOf("controls-1.icp"), result.getStringArrayList("profileNames"))
            assertNull(result.getBundle("profiles")!!.getByteArray("controls-1.icp"))
        } finally {
            file.setReadable(true, false)
        }
    }

    @Test
    fun mutationsThrow() {
        val provider = provider(BuildConfig.NEW_PACKAGE)
        val uri = Uri.parse("content://${context.packageName}.migration")
        assertThrows(IllegalArgumentException::class.java) { provider.call("export_v2", null, null) }
        assertThrows(UnsupportedOperationException::class.java) { provider.query(uri, null, null, null, null) }
        assertThrows(UnsupportedOperationException::class.java) { provider.insert(uri, null) }
        assertThrows(UnsupportedOperationException::class.java) { provider.update(uri, null, null, null) }
        assertThrows(UnsupportedOperationException::class.java) { provider.delete(uri, null, null) }
        assertThrows(UnsupportedOperationException::class.java) { provider.openFile(uri, "r") }
    }

    private fun export(): Bundle = provider(BuildConfig.NEW_PACKAGE).call("export_v1", null, null)!!

    private fun provider(caller: String?): MigrationProvider {
        val provider = MigrationProvider()
        val info = ProviderInfo()
        info.authority = "${context.packageName}.migration"
        provider.attachInfo(context, info)
        if (caller != null) shadowOf(provider).setCallingPackage(caller)
        return provider
    }

    @Suppress("DEPRECATION")
    private fun trustNewPackage() {
        val pm = shadowOf(context.packageManager)
        val self = pm.getInternalMutablePackageInfo(context.packageName)
        val sigs = self.signatures?.takeIf { it.isNotEmpty() } ?: arrayOf(Signature(byteArrayOf(1, 2, 3, 4)))
        self.signatures = sigs
        val newbie = PackageInfo()
        newbie.packageName = BuildConfig.NEW_PACKAGE
        newbie.signatures = sigs
        newbie.signingInfo = self.signingInfo
        newbie.applicationInfo = ApplicationInfo().apply { packageName = BuildConfig.NEW_PACKAGE }
        pm.installPackage(newbie)
    }
}

/** Software AndroidKeyStore so [LoginVault] can seal a login under Robolectric. */
class MigrationKeyStoreProvider : Provider("AndroidKeyStore", 1.0, "test") {
    init {
        put("KeyStore.AndroidKeyStore", MigrationKeyStoreSpi::class.java.name)
        put("KeyGenerator.AES", MigrationKeyGenSpi::class.java.name)
    }
}

class MigrationKeyStoreSpi : KeyStoreSpi() {
    override fun engineGetKey(alias: String?, password: CharArray?): Key? = keys[alias]

    override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null

    override fun engineGetCertificate(alias: String?): Certificate? = null

    override fun engineGetCreationDate(alias: String?): Date? = null

    override fun engineSetKeyEntry(alias: String?, key: Key?, password: CharArray?, chain: Array<out Certificate>?) {
        if (alias != null && key != null) keys[alias] = key
    }

    override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) = Unit

    override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) = Unit

    override fun engineDeleteEntry(alias: String?) {
        keys.remove(alias)
    }

    override fun engineAliases(): Enumeration<String> = Collections.enumeration(keys.keys.toList())

    override fun engineContainsAlias(alias: String?) = keys.containsKey(alias)

    override fun engineSize() = keys.size

    override fun engineIsKeyEntry(alias: String?) = keys.containsKey(alias)

    override fun engineIsCertificateEntry(alias: String?) = false

    override fun engineGetCertificateAlias(cert: Certificate?): String? = null

    override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit

    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit

    override fun engineGetEntry(alias: String?, protParam: KeyStore.ProtectionParameter?): KeyStore.Entry? {
        val key = keys[alias] as? SecretKey ?: return null
        return KeyStore.SecretKeyEntry(key)
    }

    companion object {
        val keys = HashMap<String, Key>()
    }
}

class MigrationKeyGenSpi : KeyGeneratorSpi() {
    private var alias: String? = null

    override fun engineInit(random: SecureRandom?) = Unit

    override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) {
        alias = (params as KeyGenParameterSpec).keystoreAlias
    }

    override fun engineInit(keysize: Int, random: SecureRandom?) = Unit

    override fun engineGenerateKey(): SecretKey {
        val key = KeyGenerator.getInstance("AES", "SunJCE").apply { init(256) }.generateKey()
        MigrationKeyStoreSpi.keys[alias ?: error("alias")] = key
        return key
    }
}
