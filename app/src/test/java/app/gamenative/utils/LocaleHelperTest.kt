package app.gamenative.utils

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.gamenative.R
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "en-rUS")
class LocaleHelperTest {

    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun normalizeLanguageCode_keepsSupportedAndFallsBackToSystemDefault() {
        assertEquals("", LocaleHelper.normalizeLanguageCode(""))
        assertEquals("fr", LocaleHelper.normalizeLanguageCode("fr"))
        assertEquals("pt-BR", LocaleHelper.normalizeLanguageCode("pt-BR"))
        assertEquals("zh-CN", LocaleHelper.normalizeLanguageCode("zh-CN"))
        assertEquals("zh-TW", LocaleHelper.normalizeLanguageCode("zh-TW"))
        assertEquals("", LocaleHelper.normalizeLanguageCode("xx"))
        assertEquals("", LocaleHelper.normalizeLanguageCode("en-US"))
    }

    @Test
    fun applyLanguage_switchesLocalizedResourcesAndRestoresSystemDefault() {
        val base = ApplicationProvider.getApplicationContext<Application>()

        val french = LocaleHelper.applyLanguage(base, "fr")
        assertEquals("fr", Locale.getDefault().language)
        assertEquals("Langue de l'application", french.getString(R.string.fw_app_language))

        val brazilian = LocaleHelper.applyLanguage(base, "pt-BR")
        assertEquals("pt", Locale.getDefault().language)
        assertEquals("BR", Locale.getDefault().country)
        assertEquals("Idioma do app", brazilian.getString(R.string.fw_app_language))

        val simplifiedChinese = LocaleHelper.applyLanguage(base, "zh-CN")
        assertEquals("应用语言", simplifiedChinese.getString(R.string.fw_app_language))

        val traditionalChinese = LocaleHelper.applyLanguage(base, "zh-TW")
        assertEquals("應用程式語言", traditionalChinese.getString(R.string.fw_app_language))

        val english = LocaleHelper.applyLanguage(base, "en")
        assertEquals("en", Locale.getDefault().language)
        assertEquals("App language", english.getString(R.string.fw_app_language))

        // Switching from an explicit override back to "" restores the system default locale.
        LocaleHelper.applyLanguage(base, "fr")
        assertEquals("fr", Locale.getDefault().language)
        val system = LocaleHelper.applyLanguage(base, "")
        assertEquals("en", Locale.getDefault().language)
        assertEquals("App language", system.getString(R.string.fw_app_language))
    }
}
