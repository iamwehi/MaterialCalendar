package app.materialcalendar.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import app.materialcalendar.R
import app.materialcalendar.data.Clock
import app.materialcalendar.widget.refreshWidgets

/** The moss palette from the design, for phones without colours from the wallpaper (before Android 12). */
val MossLight = scheme(
    lightColorScheme(),
    "4e662a ffffff cfeda1 374e14 dce7c7 414a32 396662 ffffff bcece6 1f4e4a fafaee f4f4e9 eeefe3 e8e9de e2e3d8 1a1c16 45483d 75786c c5c8b9 ba1a1a 2f312a f1f2e6 b4d088",
)
val MossDark = scheme(
    darkColorScheme(),
    "b4d088 213600 374e14 cfeda1 414a32 dce7c7 a0d0ca 003734 1f4e4a bcece6 12140e 1a1c16 1e2019 292b23 33362e e2e3d8 c5c8b9 8f9285 45483d ffb4ab e2e3d8 2f312a 4e662a",
)

private fun scheme(base: ColorScheme, palette: String): ColorScheme {
    val c = palette.split(' ').map { Color(0xFF000000 or it.toLong(16)) }
    return base.copy(
        primary = c[0], onPrimary = c[1], primaryContainer = c[2], onPrimaryContainer = c[3],
        secondaryContainer = c[4], onSecondaryContainer = c[5],
        tertiary = c[6], onTertiary = c[7], tertiaryContainer = c[8], onTertiaryContainer = c[9],
        surface = c[10], background = c[10], surfaceContainerLow = c[11], surfaceContainer = c[12],
        surfaceContainerHigh = c[13], surfaceContainerHighest = c[14],
        onSurface = c[15], onBackground = c[15], onSurfaceVariant = c[16], outline = c[17], outlineVariant = c[18],
        error = c[19], inverseSurface = c[20], inverseOnSurface = c[21], inversePrimary = c[22],
    )
}

/** The three tones of a calendar: a mark, a card, and text on that card. */
@Immutable
data class Tint(val mark: Color, val card: Color, val onCard: Color)

/** Turns the colour that a calendar has on the server into tones that fit the rest of the screen. With [black] the dark cards are darker still. */
fun tint(color: Int, primary: Color, dark: Boolean, black: Boolean = false): Tint {
    val hct = FloatArray(3)
    ColorUtils.colorToM3HCT(color or (0xFF shl 24), hct)
    val toward = FloatArray(3)
    ColorUtils.colorToM3HCT(primary.toArgb(), toward)
    // Material harmonisation: a little toward the wallpaper, but blue has to stay blue.
    val turn = ((toward[0] - hct[0] + 540) % 360) - 180
    val hue = (hct[0] + (turn / 2).coerceIn(-8f, 8f) + 360) % 360
    val chroma = if (hct[1] < 8) hct[1] else hct[1].coerceIn(32f, 48f)
    // Pale tones of green and yellow would glow at full chroma.
    fun tone(tone: Float) = Color(ColorUtils.M3HCTToColor(hue, if (tone == 90f) minOf(chroma, 34f) else chroma, tone))
    return if (dark) Tint(tone(80f), tone(if (black) 18f else 30f), tone(90f)) else Tint(tone(40f), tone(90f), tone(10f))
}

val LocalTints = staticCompositionLocalOf<(Int) -> Tint> { error("No theme") }
val LocalClock = staticCompositionLocalOf { Clock(true) }

/** Roboto Flex at any weight and width, as the design uses them. */
@OptIn(ExperimentalTextApi::class)
private fun flex(weight: Int, width: Float = 100f) = FontFamily(
    Font(
        R.font.roboto_flex, FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
    ),
)

private fun style(size: Int, line: Int, weight: Int, width: Float = 100f, tabular: Boolean = false) = TextStyle(
    fontFamily = flex(weight, width), fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp,
    fontFeatureSettings = if (tabular) "tnum" else null,
)

object Type {
    val month = style(28, 32, 650, 120f)
    val sheetTitle = style(30, 36, 650, 115f)
    val dayNumber = style(22, 26, 650, 115f)
    val stripNumber = style(18, 22, 650)
    val heading = style(18, 24, 650, 112f)
    val button = style(16, 20, 650)
    val tab = style(15, 20, 650)
    val group = style(15, 20, 650)
    val chip = style(14, 20, 600)
    val cardTitle = style(16, 21, 600)
    val taskTitle = style(16, 21, 550)
    val body = style(16, 24, 400)
    val bodyStrong = style(16, 24, 600, tabular = true)
    val bodySmall = style(14, 20, 400)
    val meta = style(13, 18, 400, tabular = true)
    val label = style(12, 16, 600)
    val hour = style(12, 16, 400, tabular = true)
    val now = style(12, 16, 650, tabular = true)
    val left = style(12, 16, 650)
    val block = style(14, 18, 600)
    val blockTight = style(12, 16, 600)
    val blockSmall = style(12, 15, 600, 82f)
    val strip = style(13, 20, 600)
    val monthDay = style(16, 20, 550)
    val monthDayOut = style(16, 20, 400)
    val monthToday = style(16, 20, 700)
}

private val Default = Typography()
private val AppTypography = flex(400).let { regular ->
    val medium = flex(550)
    Typography(
        displayLarge = Default.displayLarge.copy(fontFamily = regular), displayMedium = Default.displayMedium.copy(fontFamily = regular),
        displaySmall = Default.displaySmall.copy(fontFamily = regular), headlineLarge = Default.headlineLarge.copy(fontFamily = regular),
        headlineMedium = Default.headlineMedium.copy(fontFamily = regular), headlineSmall = Default.headlineSmall.copy(fontFamily = regular),
        titleLarge = Default.titleLarge.copy(fontFamily = medium), titleMedium = Default.titleMedium.copy(fontFamily = medium),
        titleSmall = Default.titleSmall.copy(fontFamily = medium), bodyLarge = Default.bodyLarge.copy(fontFamily = regular),
        bodyMedium = Default.bodyMedium.copy(fontFamily = regular), bodySmall = Default.bodySmall.copy(fontFamily = regular),
        labelLarge = Default.labelLarge.copy(fontFamily = medium), labelMedium = Default.labelMedium.copy(fontFamily = medium),
        labelSmall = Default.labelSmall.copy(fontFamily = medium),
    )
}

@Composable
fun CalendarTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val black = rememberWantsBlack() && dark
    val usual = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> if (dark) MossDark else MossLight
    }
    val colors = if (black) usual.onBlack() else usual
    // A widget does not hear of a new wallpaper.
    LaunchedEffect(black) { refreshWidgets(context.applicationContext) }
    val tints = remember(colors.primary, dark, black) {
        val known = mutableMapOf<Int, Tint>();
        { color: Int -> known.getOrPut(color) { tint(color, colors.primary, dark, black) } }
    }
    val clock = Clock(android.text.format.DateFormat.is24HourFormat(context))
    MaterialTheme(colorScheme = colors, typography = AppTypography) {
        CompositionLocalProvider(LocalTints provides tints, LocalClock provides clock, content = content)
    }
}
