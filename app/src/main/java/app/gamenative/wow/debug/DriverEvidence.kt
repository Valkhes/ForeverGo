package app.gamenative.wow.debug

import android.content.Context
import android.content.SharedPreferences
import app.gamenative.ui.screen.wow.ADRENO_8XX_DRIVER
import app.gamenative.ui.screen.wow.DEFAULT_DRIVER
import app.gamenative.wow.DriverKind
import app.gamenative.wow.GraphicsDrivers

/**
 * Which family of Vulkan driver the game really got, going only by what DXVK printed in the last launch. The selected
 * driver isn't evidence: AdrenoTools can quietly fall back to the device's own.
 *
 * DXVK 2.x prints the Vulkan driverName of each adapter it lists, under the adapter's name:
 * ```
 * info:  Adreno (TM) 740:
 * info:    Driver : turnip Mesa driver 26.3.2
 * ```
 * The bundled wrappers put their own name there and pass on only the real driver's version:
 * ```
 * info:    Driver : Wrapper driver 26.99.99   (Turnip, a 27.0 development build)
 * info:    Driver : Wrapper driver 0.842.19   (Qualcomm 512.842.19; 512 doesn't fit the field DXVK prints)
 * ```
 * On an Adreno that version tells the two apart. Arm's numbers overlap Mesa's, so elsewhere it's only reported, unless
 * the adapter's name just before it, which the wrapper puts in brackets, is PanVK's: `Wrapper(PanVK-G720-Immortalis MC12)`.
 * The adapter name can be spoofed (gpuName, dxgi.customDeviceDesc), and the number on a "Driver version" line fits any
 * driver. Nothing from the log is kept but the [Family] it matched and the wrapper's version number.
 */
internal object DriverEvidence {
    /** [names] are how the driver's Vulkan driverName starts, whatever the case. */
    private enum class Family(val label: String, vararg val names: String) {
        TURNIP("Mesa Turnip", "turnip"),
        PANVK("Mesa PanVK", "panvk"),
        QUALCOMM("Qualcomm Adreno", "qualcomm"),
        ARM("Arm Mali", "mali", "immortalis"),
        SAMSUNG("Samsung Xclipse", "samsung", "xclipse"),
        POWERVR("Imagination PowerVR", "powervr", "imagination"),
        SOFTWARE("software rendering", "llvmpipe", "swiftshader"),

        /** A driver line naming none of the above. */
        UNRECOGNIZED("an unrecognized driver"),
    }

    private class Launch(val prefs: SharedPreferences, val adreno: Boolean) {
        var seen: Set<Family> = emptySet()
    }

    private const val PREFS = "driver_evidence"
    private const val KEY_LAUNCHED = "launched"
    private const val KEY_EXPECTED = "expected"
    private const val KEY_SEEN = "seen"
    private const val KEY_VERSION = "version"

    private const val WRAPPER = "Wrapper driver "
    private const val PANVK_ADAPTER = "Wrapper(PanVK-"
    private val VERSION = Regex("""(\d{1,4})\.\d{1,4}\.\d{1,4}""")

    private const val TITLE = "Vulkan driver in the last launch: "

    @Volatile
    private var launch: Launch? = null

    /** Call before the game's processes start. [driver] and its [kind] are what the launch settled on, after any fallback. */
    @Synchronized
    fun start(context: Context, driver: String, adreno: Boolean, kind: DriverKind = DriverKind.OTHER) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Written right away, so a crash can't leave the previous launch's evidence behind as this one's.
        prefs.edit().clear()
            .putBoolean(KEY_LAUNCHED, true)
            .apply { expectedFamily(driver, adreno, kind)?.let { putString(KEY_EXPECTED, it.name) } }
            .commit()
        launch = Launch(prefs, adreno)
    }

    /** Called for each line of Wine's output. Any line but a driver line costs a few character comparisons. */
    fun observe(line: String) {
        val adreno = launch?.adreno ?: return
        val (family, version) = reported(line, adreno) ?: return
        record(family, version)
    }

    /** One line for the debug report, safe to share. */
    fun summary(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_LAUNCHED, false)) return TITLE + "unverified (no launch recorded)"
        val expected = family(prefs.getString(KEY_EXPECTED, null))
        val seen = prefs.getString(KEY_SEEN, null).orEmpty().split(',').mapNotNull(::family)
        val found = seen.singleOrNull()?.takeIf { it != Family.UNRECOGNIZED }
        val version = prefs.getString(KEY_VERSION, null)?.let { " $it" }.orEmpty()
        if (found == null) {
            val reason = if (seen.isEmpty()) "no driver line from DXVK" else "DXVK listed " + seen.joinToString(" and ") { it.label } + version
            return TITLE + "unverified ($reason)" + expected?.let { ", expected ${it.label}" }.orEmpty()
        }
        return TITLE + "${found.label}$version, as reported by DXVK" + when (expected) {
            null -> " (selected driver's family not known, so not compared)"
            found -> " (as expected)"
            else -> " (expected ${expected.label})"
        }
    }

    /** The driver alone, e.g. "Mesa Turnip 26.99.99" or "unverified". */
    fun observed(context: Context): String = summary(context).removePrefix(TITLE).substringBefore(", as reported").substringBefore(" (")

    @Synchronized
    private fun record(family: Family, version: String?) {
        val current = launch ?: return
        // A wrapper's version without a family is PanVK's when the adapter was.
        val own = if (version != null && family == Family.UNRECOGNIZED && Family.PANVK in current.seen) Family.PANVK else family
        if (own in current.seen && (own != Family.PANVK || version == null)) return
        // Two different drivers leave it open which one the game uses, so all of them are kept.
        current.seen += own
        current.prefs.edit().putString(KEY_SEEN, current.seen.joinToString(",") { it.name }).apply { if (version != null) putString(KEY_VERSION, version) }.apply()
    }

    private fun family(name: String?): Family? = Family.entries.find { it.name == name }

    /**
     * Only for the device's and the app's own drivers, whose names an import can't take, and for an added PanVK, which a launch
     * checks before it keeps it. Any other added driver's name proves nothing.
     */
    private fun expectedFamily(driver: String, adreno: Boolean, kind: DriverKind): Family? = when (driver) {
        GraphicsDrivers.SYSTEM -> Family.QUALCOMM.takeIf { adreno }
        DEFAULT_DRIVER, ADRENO_8XX_DRIVER, GraphicsDrivers.V32_FGFIX -> Family.TURNIP
        GraphicsDrivers.PANVK -> Family.PANVK
        else -> Family.PANVK.takeIf { kind == DriverKind.PANVK }
    }

    /** The family behind one of the bundled wrappers, going by the [major] version. Mesa's is the year. */
    private fun wrappedFamily(major: Int, adreno: Boolean) = when {
        adreno && (major == 0 || major == 512) -> Family.QUALCOMM
        adreno && major in 20..99 -> Family.TURNIP
        else -> Family.UNRECOGNIZED
    }

    /** The family, and the version behind a wrapper, from a "Driver : name" or "Driver version : name" line. Null for any other line. */
    private fun reported(line: String, adreno: Boolean): Pair<Family, String?>? {
        var at = skipSpaces(line, 0)
        if (line.startsWith("info:", at)) at = skipSpaces(line, at + "info:".length)
        if (line.startsWith(PANVK_ADAPTER, at)) return Family.PANVK to null
        if (!line.startsWith("Driver", at)) return null
        at = skipSpaces(line, at + "Driver".length)
        val version = line.startsWith("version", at)
        if (version) at = skipSpaces(line, at + "version".length)
        if (!line.startsWith(":", at)) return null
        at = skipSpaces(line, at + 1)
        val wrapped = if (!version && line.startsWith(WRAPPER, at)) VERSION.matchAt(line, at + WRAPPER.length) else null
        if (wrapped != null) return wrappedFamily(wrapped.groupValues[1].toInt(), adreno) to wrapped.value

        val family = Family.entries.find { family -> family.names.any { isWordAt(line, at, it) } } ?: Family.UNRECOGNIZED.takeUnless { version }
        return family?.let { it to null }
    }

    private fun isWordAt(line: String, at: Int, word: String): Boolean =
        line.startsWith(word, at, ignoreCase = true) && line.getOrNull(at + word.length)?.isLetterOrDigit() != true

    private fun skipSpaces(line: String, from: Int): Int {
        var at = from
        while (at < line.length && line[at].isWhitespace()) at++
        return at
    }
}
