package com.finmax.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import com.finmax.R

/**
 * finmax palette, from the brand card:
 * - Black `#000000`: the base everything sits on.
 * - Royal Amethyst `#7E49B3`: the brand colour (primary actions, progress, focus glow).
 * - Steel Mist `#CFCFCF`: cool light grey for secondary text and the focus fill's family.
 */
object Fm {
    // Brand
    val Noir = Color(0xFF000000)
    val Amethyst = Color(0xFF7E49B3)
    /** Amethyst darkened: Seerr's series pill, so it reads apart from the movie pill (Amethyst). */
    val AmethystDeep = Color(0xFF2B1342)
    val Mist = Color(0xFFCFCFCF)

    // Base and surfaces: pure black, with neutral greys for raised surfaces
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF1A1A1C)
    val SurfaceHigh = Color(0xFF242427)
    val Outline = Color(0xFF3A3A3F)

    // Text: clean whites stepping down into Steel Mist
    val Text = Color(0xFFF5F5F6)
    val TextDim = Mist
    val TextFaint = Color(0xFF8C8C92)

    /** Readable amethyst for text, rings and progress on dark backgrounds. */
    val Accent = Color(0xFFB58BE8)
    /** Fill of the focused control, and the colour drawn on it. */
    val Focus = Color(0xFFF5F5F6)
    val OnFocus = Noir

    val Error = Color(0xFFFF8A7A)
    val Success = Color(0xFF7FD9A0)

    /** TV overscan-safe margins (≈5% of a 960×540 dp canvas); phones and tablets use smaller ones. */
    val SafeH get() = com.finmax.ui.Device.margin
    val SafeV get() = if (com.finmax.ui.Device.touch) com.finmax.ui.Device.top + 12.dp else 27.dp
    val CardGap get() = if (com.finmax.ui.Device.narrow) 10.dp else 16.dp
}

/**
 * Bricolage Grotesque (variable: optical size 12–96, width 75–100, weight 200–800), the typeface of
 * the finmax logo. The logo sits around weight 600, so titles are built from 600 rather than the
 * heaviest cut. Optical size follows the role: display masters for titles, text masters for reading.
 */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun bricolage(weight: Int, opticalSize: Float) = Font(
    R.font.bricolage_grotesque,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight),
        FontVariation.Setting("opsz", opticalSize),
        FontVariation.width(100f),
    ),
)

/** Text optical size for reading. */
val BodyFont = FontFamily(bricolage(400, 14f), bricolage(500, 14f), bricolage(600, 14f), bricolage(700, 14f))

/** Display optical size (the logo's look): titles and big numbers. */
val DisplayFont = FontFamily(bricolage(500, 96f), bricolage(600, 96f), bricolage(700, 96f), bricolage(800, 96f))

/** Small-size masters for buttons and tracked uppercase overlines. */
val WideFont = FontFamily(bricolage(500, 12f), bricolage(600, 12f), bricolage(700, 12f))

private val typography = Typography(
    displayLarge = TextStyle(fontFamily = DisplayFont, fontSize = 56.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.2).sp, lineHeight = 56.sp),
    displayMedium = TextStyle(fontFamily = DisplayFont, fontSize = 40.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.8).sp, lineHeight = 42.sp),
    displaySmall = TextStyle(fontFamily = DisplayFont, fontSize = 31.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, lineHeight = 34.sp),
    headlineMedium = TextStyle(fontFamily = DisplayFont, fontSize = 25.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = DisplayFont, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = BodyFont, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = BodyFont, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = BodyFont, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = BodyFont, fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = BodyFont, fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = BodyFont, fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = WideFont, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontFamily = BodyFont, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = WideFont, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp),
)

/** Held in the hand, reading sizes go up a step; the TV's are small because its canvas is only 960 dp wide. */
private val touchTypography = typography.run {
    fun TextStyle.up(by: Float = 1.14f) = copy(fontSize = fontSize * by, lineHeight = if (lineHeight.isSp) lineHeight * by else lineHeight)
    copy(
        titleLarge = titleLarge.up(1.1f), titleMedium = titleMedium.up(1.06f), titleSmall = titleSmall.up(), bodyLarge = bodyLarge.up(1.07f),
        bodyMedium = bodyMedium.up(), bodySmall = bodySmall.up(), labelLarge = labelLarge.up(), labelMedium = labelMedium.up(), labelSmall = labelSmall.up(1.1f),
    )
}

@Composable
fun FinmaxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Fm.Amethyst,
            onPrimary = Fm.Text,
            secondary = Fm.Accent,
            background = Fm.Bg,
            onBackground = Fm.Text,
            surface = Fm.Surface,
            onSurface = Fm.Text,
            surfaceVariant = Fm.SurfaceHigh,
            onSurfaceVariant = Fm.TextDim,
            border = Fm.Outline,
            error = Fm.Error,
        ),
        typography = if (com.finmax.ui.Device.touch) touchTypography else typography,
        content = content,
    )
}
