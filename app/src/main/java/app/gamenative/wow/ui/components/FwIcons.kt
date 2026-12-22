package app.gamenative.wow.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Line icons of the Quick Menu and Settings, on a 24 grid. */
object FwIcons {
    val Add by lazy { line("Add", "M12 5v14M5 12h14") }
    val Auto by lazy { line("Auto", "M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9zM19 16v4M17 18h4") }
    val AutoRun by lazy { line("AutoRun", "M5 12h12M13 7l5 5-5 5M3 7h5M3 17h5") }
    val Back by lazy { line("Back", "M15 5l-7 7 7 7") }
    val Brightness by lazy { line("Brightness", "M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0zM12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6 7 7M17 17l1.4 1.4M5.6 18.4 7 17M17 7l1.4-1.4") }
    val Check by lazy { line("Check", "M5 12.5l4.5 4.5L19 7.5") }
    val Chip by lazy { line("Chip", "M8 6h8a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-8a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2zM9.5 2.5V6M14.5 2.5V6M9.5 18v3.5M14.5 18v3.5M2.5 9.5H6M2.5 14.5H6M18 9.5h3.5M18 14.5h3.5") }
    val Close by lazy { line("Close", "M6 6l12 12M18 6 6 18") }
    val Controller by lazy { line("Controller", "M7 7h10a5 5 0 0 1 4.9 4l.9 4.2a2.6 2.6 0 0 1-4.6 2L16 14.5H8l-2.2 2.7a2.6 2.6 0 0 1-4.6-2L2.1 11A5 5 0 0 1 7 7zM7 9.5v3M5.5 11h3M16 10h.01M18 12h.01") }
    val CoolDown by lazy { line("CoolDown", "M12 3v18M4.2 7.5l15.6 9M19.8 7.5l-15.6 9M9.5 4.5 12 7l2.5-2.5M9.5 19.5 12 17l2.5 2.5") }
    val Desktop by lazy { line("Desktop", "M5 4h14a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2zM8 20h8M12 16v4") }
    val Download by lazy { line("Download", "M12 4v11M7.5 11 12 15.5 16.5 11M5 20h14") }
    val Exit by lazy { line("Exit", "M14 4H6.5A2.5 2.5 0 0 0 4 6.5v11A2.5 2.5 0 0 0 6.5 20H14M10 12h10M16.5 8.5 20 12l-3.5 3.5") }
    val FixStick by lazy { line("FixStick", "M20 11a8 8 0 1 0-2.3 6.3M20 4v7h-7") }
    val FrameGen by lazy { line("FrameGen", "M5.5 8h7a2.5 2.5 0 0 1 2.5 2.5v7a2.5 2.5 0 0 1 -2.5 2.5h-7a2.5 2.5 0 0 1 -2.5 -2.5v-7a2.5 2.5 0 0 1 2.5 -2.5zM8 4.5h9.5A2.5 2.5 0 0 1 20 7v9") }
    val Game by lazy { line("Game", "M12 3l8 3v6c0 4.5-3.2 7.8-8 9-4.8-1.2-8-4.5-8-9V6z") }
    val Heart by lazy { line("Heart", "M12 20C5 15.5 3 12 3 8.8A4.3 4.3 0 0 1 12 7a4.3 4.3 0 0 1 9 1.8C21 12 19 15.5 12 20z") }
    val Help by lazy { line("Help", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0zM9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.7.3-1 .8-1 1.7M12 16.7h.01") }
    val IdleSaver by lazy { line("IdleSaver", "M5.5 7h10a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1 -2.5 2.5h-10a2.5 2.5 0 0 1 -2.5 -2.5v-5a2.5 2.5 0 0 1 2.5 -2.5zM21 10.5v3M7 12h5") }
    val Keyboard by lazy { line("Keyboard", "M4.5 6h15a2.5 2.5 0 0 1 2.5 2.5v7a2.5 2.5 0 0 1 -2.5 2.5h-15a2.5 2.5 0 0 1 -2.5 -2.5v-7a2.5 2.5 0 0 1 2.5 -2.5zM6 10h.01M10 10h.01M14 10h.01M18 10h.01M8 14h8") }
    val Language by lazy { line("Language", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0zM3 12h18M12 3c3 3 3.5 6 3.5 9s-.5 6-3.5 9c-3-3-3.5-6-3.5-9S9 6 12 3z") }
    val Layout by lazy { line("Layout", "M5.5 5h13a3 3 0 0 1 3 3v8a3 3 0 0 1 -3 3h-13a3 3 0 0 1 -3 -3v-8a3 3 0 0 1 3 -3zM5.2 14a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0zM13.7 13.5a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0z") }
    val Lock by lazy { line("Lock", "M7 11h10a2 2 0 0 1 2 2v5a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-5a2 2 0 0 1 2 -2zM8 11V8a4 4 0 0 1 8 0v3") }
    val Mic by lazy { line("Mic", "M12 3h0a3 3 0 0 1 3 3v5a3 3 0 0 1 -3 3h-0a3 3 0 0 1 -3 -3v-5a3 3 0 0 1 3 -3zM5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v3") }
    val Minus by lazy { line("Minus", "M5 12h14") }
    val More by lazy { line("More", "M5 12h.01M12 12h.01M19 12h.01", 3f) }
    val Next by lazy { line("Next", "M9 5l7 7-7 7") }
    val Paste by lazy { line("Paste", "M9 4.5H7.5A2.5 2.5 0 0 0 5 7v12a2.5 2.5 0 0 0 2.5 2.5h9A2.5 2.5 0 0 0 19 19V7a2.5 2.5 0 0 0-2.5-2.5H15M10.5 2.5h3A1.5 1.5 0 0 1 15 4v1.5A1.5 1.5 0 0 1 13.5 7h-3A1.5 1.5 0 0 1 9 5.5V4a1.5 1.5 0 0 1 1.5-1.5zM9 12h6M9 16h4") }
    val Phone by lazy { line("Phone", "M9 2.5h6a2.5 2.5 0 0 1 2.5 2.5v14a2.5 2.5 0 0 1 -2.5 2.5h-6a2.5 2.5 0 0 1 -2.5 -2.5v-14a2.5 2.5 0 0 1 2.5 -2.5zM11 18.5h2") }
    val Picture by lazy { line("Picture", "M5.5 4.5h13a2.5 2.5 0 0 1 2.5 2.5v10a2.5 2.5 0 0 1 -2.5 2.5h-13a2.5 2.5 0 0 1 -2.5 -2.5v-10a2.5 2.5 0 0 1 2.5 -2.5zM6.9 9.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0zM4 17l5-4.5 3.5 3 3.5-4 5 5") }
    val Record by lazy { line("Record", "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0zM8.5 12a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0zM9.4 12a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0zM11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z") }
    val Report by lazy { line("Report", "M6 3h9l4 4v14H6zM14 3v5h5M9 13h7M9 17h5") }
    val Share by lazy { line("Share", "M12 15V4M8 7.5 12 3.5l4 4M5 13v6a1.5 1.5 0 0 0 1.5 1.5h11A1.5 1.5 0 0 0 19 19v-6") }
    val Spellwheel by lazy { line("Spellwheel", "M10.5 15.5a5 5 0 1 0 10 0a5 5 0 1 0 -10 0zM3.3 17a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0zM5.3 8.5a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0zM13.8 5.5a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z") }
    val Stats by lazy { line("Stats", "M4 20V11M10 20V4M16 20v-7M21 20H3") }
    val Storage by lazy { line("Storage", "M4 13l2.5-7.5A2 2 0 0 1 8.4 4h7.2a2 2 0 0 1 1.9 1.5L20 13v5a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2zM4 13h16M16 16.5h.01") }
    val Touch by lazy { line("Touch", "M9 11V5.5a1.8 1.8 0 0 1 3.6 0V11l4.6 1.1c1 .3 1.8 1.2 1.6 2.3l-.8 4.2A3 3 0 0 1 15 21h-3.3a3 3 0 0 1-2.4-1.2L5.5 15c-.6-.9.6-2.2 1.7-1.6L9 14.5zM5.5 8a5.5 5.5 0 0 1 10.6-2") }
    val Tune by lazy { line("Tune", "M4 7h9M17 7h3M4 17h3M11 17h9M13 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0zM7 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z") }
    val Vibration by lazy { line("Vibration", "M10 4h4a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-4a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2zM4.5 9v6M19.5 9v6M1.8 11v2M22.2 11v2") }
    val Wrench by lazy { line("Wrench", "M14.5 6.5a4.5 4.5 0 0 1 5.8-1.3L17.2 8.3l1.5 1.5 3-3a4.5 4.5 0 0 1-6 5.9L8.3 20a2.3 2.3 0 0 1-3.3-3.3l7.4-7.4a4.5 4.5 0 0 1 2.1-2.8z") }
}

private fun line(name: String, path: String, width: Float = 1.9f) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    .build()
