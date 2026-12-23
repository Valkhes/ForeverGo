package app.gamenative.wow.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R

/**
 * ForeverGo palette: Home's blues and ivory text. [Action] only for the action you can take, teal ([Selected], [SelectedLine], [Sky])
 * for what is chosen or on, gold ([Accent], [Link]) for the current tab, the rail marker, badges, progress, links and the
 * controller focus ring. Status colours ([Ok], [Warn], [Danger]) carry state only.
 */
object Fw {
    val Ground = Color(0xFF101C25)

    /** The one card, and [Rule] around it and between its rows. */
    val Stone = Color(0xFF172833)
    val Rule = Color(0xFF2D414F)

    /** A choice card or chip that isn't chosen, with [Line] around it. */
    val Raised = Color(0xFF192D3C)
    val Line = Color(0xFF374E5C)

    /** The box behind an icon. */
    val Stone2 = Color(0xFF223846)
    val Bone = Color(0xFFFFF4E3)
    val Ash = Color(0xFFB1BFC6)
    val Muted = Color(0xFF98ABB5)

    /** Large icons that aren't chosen: choice cards, tiles. */
    val Symbol = Color(0xFFC8D5DB)
    val Ivory = Color(0xFFE3D2B6)
    val SoftGold = Color(0xFFD6C4A8)
    val Accent = Color(0xFFE1C392)
    val Link = Accent
    val Brass = Accent
    val BrassInk = Ground
    val Gem = Accent
    val GemInk = Ground

    /** A card on the key art, with [ScrimLine] around it. */
    val Scrim = Color(0xD40B1824)
    val ScrimLine = Color(0x32A5CBE5)
    val Dim = Color(0xB8060C10)

    /** Under a bar, over the art. */
    val BarLine = Color(0x2AC9E1F4)
    val Pressed = Color(0x14FFF4E3)
    val Ok = Color(0xFF7FD9A4)
    val Warn = Color(0xFFE8A43C)

    val Rail = Color(0xFF0B151D)
    val RailOn = Color(0xFF213643)
    val RailIdle = Color(0xFFA6A39A)
    val Action = Color(0xFF007A99)
    val ActionLine = Color(0xFF32ABC3)
    val OnAction = Bone
    val Danger = Color(0xFFE8806C)
    val DangerFill = Color(0xFFB5483A)
    val DangerText = Color(0xFFFF9E8B)
    val DangerLine = Color(0xFF7E4742)
    val Dialog = Stone
    val DialogLine = Color(0xFF395062)
    val Control = Color(0xFF475966)
    val Disabled = Color(0xFF6F7A80)
    val Selected = Color(0xFF103B4A)
    val SelectedLine = Color(0xFF2588A2)

    /** The icon and check of what is chosen or on, and a slider's filled part. [SkyText] is its second line. */
    val Sky = Color(0xFF81D9ED)
    val SkyText = Color(0xFFBCE3E9)
    val Switch = Color(0xFF1295AF)
    val SwitchLine = Color(0xFF29AFC5)
    val SwitchThumb = Color(0xFFF1F9F8)
    val SwitchOff = Color(0xFF304855)
    val SwitchOffLine = Color(0xFF526A77)
    val SwitchOffThumb = Color(0xFFB0C2CC)

    val Shape = RoundedCornerShape(4.dp)

    /** Buttons, fields and the cells of a switch. Everything larger is a [CardShape]. */
    val ButtonShape = RoundedCornerShape(6.dp)
    val CardShape = RoundedCornerShape(8.dp)
    val TileShape = CardShape
    val SheetShape = CardShape
    val RowShape = CardShape
    val Pill = RoundedCornerShape(50)

    @OptIn(ExperimentalTextApi::class)
    private fun variable(res: Int, weight: Int) =
        Font(res, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

    private val Manrope = FontFamily(listOf(300, 400, 500, 600, 630, 680, 715, 750, 780).map { variable(R.font.fw_manrope, it) })

    val Display = Manrope
    val Body = Manrope

    val Hero = TextStyle(fontFamily = Display, fontWeight = FontWeight(780), fontSize = 31.sp, lineHeight = 38.sp, letterSpacing = (-1.1).sp, color = Bone)

    /** The name of a screen, in its bar. */
    val Title = TextStyle(fontFamily = Display, fontWeight = FontWeight(750), fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.4).sp, color = Bone)
    val Heading = TextStyle(fontFamily = Display, fontWeight = FontWeight(680), fontSize = 15.sp, lineHeight = 20.sp, color = Bone)

    /** The title of a row in a card. */
    val RowTitle = Heading.copy(fontSize = 14.sp)
    val Text = TextStyle(fontFamily = Body, fontWeight = FontWeight(500), fontSize = 14.sp, lineHeight = 20.sp, color = Bone)
    val Secondary = TextStyle(fontFamily = Body, fontWeight = FontWeight(500), fontSize = 13.sp, lineHeight = 18.sp, color = Ash)

    /** A second line, versions, sizes, paths: body face with tabular figures. */
    val Data = TextStyle(fontFamily = Body, fontWeight = FontWeight(500), fontSize = 12.sp, lineHeight = 17.sp, color = Ash, fontFeatureSettings = "tnum")

    /** The name above a group of choices, in capitals. */
    val Label = TextStyle(fontFamily = Body, fontWeight = FontWeight(750), fontSize = 10.5.sp, lineHeight = 14.sp, letterSpacing = 1.35.sp, color = SoftGold)
}

@Composable
fun ForeverGoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ForeverGoColors, typography = ForeverGoTypography, content = content)
}

val ForeverGoColors = darkColorScheme(
    primary = Fw.Action,
    onPrimary = Fw.OnAction,
    primaryContainer = Fw.Selected,
    onPrimaryContainer = Fw.Bone,
    secondary = Fw.Ash,
    onSecondary = Fw.Ground,
    secondaryContainer = Fw.Raised,
    onSecondaryContainer = Fw.Bone,
    tertiary = Fw.Accent,
    onTertiary = Fw.Ground,
    background = Fw.Ground,
    onBackground = Fw.Bone,
    surface = Fw.Stone,
    onSurface = Fw.Bone,
    surfaceVariant = Fw.Raised,
    onSurfaceVariant = Fw.Ash,
    surfaceContainer = Fw.Stone,
    surfaceContainerHigh = Fw.Raised,
    surfaceContainerHighest = Fw.Raised,
    surfaceContainerLow = Fw.Stone,
    surfaceContainerLowest = Fw.Ground,
    outline = Fw.Control,
    outlineVariant = Fw.Rule,
    error = Fw.Danger,
    onError = Fw.Ground,
)

val ForeverGoTypography = Typography(
    displayLarge = Fw.Hero,
    headlineLarge = Fw.Title.copy(fontSize = 30.sp),
    headlineMedium = Fw.Title,
    headlineSmall = Fw.Title,
    titleLarge = Fw.Title,
    titleMedium = Fw.Heading,
    titleSmall = Fw.Title.copy(fontSize = 16.sp),
    bodyLarge = Fw.Text,
    bodyMedium = Fw.Text,
    bodySmall = Fw.Secondary,
    labelLarge = Fw.Label,
    labelMedium = Fw.Label.copy(fontSize = 12.sp),
    labelSmall = Fw.Label.copy(fontSize = 11.sp),
)
