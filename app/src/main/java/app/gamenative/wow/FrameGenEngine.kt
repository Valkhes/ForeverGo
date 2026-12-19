package app.gamenative.wow

/**
 * The frame generators in the host renderer. [id] crosses JNI and [key] is stored, so neither may change; [fullName] is
 * the name the renderer's own log lines carry (cpp/framegen).
 */
enum class FrameGenEngine(val id: Int, val key: String, val label: String, version: String) {
    LSFG(0, "lsfg", "LSFG", "3.1"),
    ZEROFG(1, "zerofg", "ZeroFG", "1.3.0"),
    WFG(2, "wfg", "WFG", "72d145b");

    val fullName = "$label $version"

    companion object {
        /** WFG makes no frames below this many real ones a second (framegen_wfg.cpp). */
        const val WFG_FLOOR_FPS = 20

        /** LSFG without a stored choice, so players from before there was one stay on it. */
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: LSFG
    }
}
