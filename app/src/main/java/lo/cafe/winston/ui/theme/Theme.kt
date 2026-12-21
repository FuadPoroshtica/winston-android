package lo.cafe.winston.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lo.cafe.winston.data.settings.AppSettings
import lo.cafe.winston.data.settings.DarkMode
import lo.cafe.winston.data.theme.SchemeColor
import lo.cafe.winston.data.theme.ThemeBG
import lo.cafe.winston.data.theme.ThemeColor
import lo.cafe.winston.data.theme.ThemeFontWeight
import lo.cafe.winston.data.theme.ThemeText
import lo.cafe.winston.data.theme.WinstonTheme

/** iOS system colours Winston relies on (vote arrows, swipe actions, badges). */
object WColors {
    val Orange = Color(0xFFFEA00A)
    val Blue = Color(0xFF0B84FE)
    val Green = Color(0xFF2FD058)
    val Red = Color(0xFFFF463B)
    val Pink = Color(0xFFFF2D55)
    val Teal = Color(0xFF30B0C7)
    val Gray = Color(0xFF8E8E93)
    val DarkAction = Color(0xFF353439)
    val UnseenCore = Color(0xFFCFFFDE)
}

val LocalWinstonTheme = staticCompositionLocalOf { WinstonTheme.Default }
val LocalIsDark = staticCompositionLocalOf { false }
val LocalAppSettings = staticCompositionLocalOf { AppSettings() }

fun parseHex(hex: String, alpha: Float = 1f): Color {
    val clean = hex.trim().removePrefix("#")
    return try {
        when (clean.length) {
            8 -> {
                val v = clean.toLong(16)
                Color(
                    red = ((v shr 24) and 0xFF) / 255f,
                    green = ((v shr 16) and 0xFF) / 255f,
                    blue = ((v shr 8) and 0xFF) / 255f,
                    alpha = (v and 0xFF) / 255f,
                )
            }
            6 -> {
                val v = clean.toLong(16)
                Color(((v shr 16) and 0xFF) / 255f, ((v shr 8) and 0xFF) / 255f, (v and 0xFF) / 255f, alpha.coerceIn(0f, 1f))
            }
            3 -> parseHex(clean.map { "$it$it" }.joinToString(""), alpha)
            else -> Color.Black.copy(alpha = alpha)
        }
    } catch (_: NumberFormatException) {
        Color.Black.copy(alpha = alpha)
    }
}

fun parseHexOrNull(hex: String?): Color? {
    val clean = hex?.trim()?.removePrefix("#") ?: return null
    if (clean.length != 6 && clean.length != 8 && clean.length != 3) return null
    if (!clean.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return parseHex(clean)
}

fun Color.toHex(): String {
    val r = (red * 255).toInt().coerceIn(0, 255)
    val g = (green * 255).toInt().coerceIn(0, 255)
    val b = (blue * 255).toInt().coerceIn(0, 255)
    return "%02X%02X%02X".format(r, g, b)
}

fun ThemeColor.toColor(): Color = parseHex(hex, alpha)

fun SchemeColor.resolve(dark: Boolean): Color = (if (dark) this.dark else this.light).toColor()

@Composable
@ReadOnlyComposable
fun SchemeColor.color(): Color = resolve(LocalIsDark.current)

fun ThemeFontWeight.toFontWeight(): FontWeight = when (this) {
    ThemeFontWeight.Light -> FontWeight.Light
    ThemeFontWeight.Regular -> FontWeight.Normal
    ThemeFontWeight.Medium -> FontWeight.Medium
    ThemeFontWeight.Semibold -> FontWeight.SemiBold
    ThemeFontWeight.Bold -> FontWeight.Bold
}

@Composable
@ReadOnlyComposable
fun ThemeText.style(): TextStyle = TextStyle(
    fontSize = size.sp,
    fontWeight = weight.toFontWeight(),
    color = color.color(),
    lineHeight = (size * 1.3f).sp,
)

@Composable
@ReadOnlyComposable
fun ThemeBG.background(): Color = when (this) {
    is ThemeBG.Color -> color.color()
    is ThemeBG.Img -> MaterialTheme.colorScheme.background
}

val Float.dpf: Dp get() = this.dp

/** "Brighter" variant used for surfaces in sheets (port of `ColorSchemes.color(brighter:)`). */
fun Color.brighter(amount: Float = 0.075f): Color =
    Color((red + amount).coerceIn(0f, 1f), (green + amount).coerceIn(0f, 1f), (blue + amount).coerceIn(0f, 1f), alpha)

/** Port of `antagonist()`: a readable foreground for a given background. */
fun Color.contrasting(): Color = if (luminance() > 0.5f) Color.Black.copy(alpha = 0.85f) else Color.White

@Composable
fun isDarkTheme(settings: AppSettings): Boolean = when (settings.appearance.darkMode) {
    DarkMode.System -> isSystemInDarkTheme()
    DarkMode.Light -> false
    DarkMode.Dark -> true
}

@Composable
fun WinstonAppTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = isDarkTheme(settings)
    val theme = settings.selectedTheme
    val context = LocalContext.current
    val useDynamic = settings.appearance.dynamicAccent && Build.VERSION.SDK_INT >= 31

    val colors = remember(theme, dark, useDynamic) {
        val accent = theme.general.accentColor.resolve(dark)
        val background = when (val bg = theme.lists.bg) {
            is ThemeBG.Color -> bg.color.resolve(dark)
            is ThemeBG.Img -> if (dark) Color.Black else Color(0xFFF2F2F7)
        }
        val surface = theme.lists.foreground.color.resolve(dark).let { if (it.alpha < 0.05f) (if (dark) Color(0xFF1C1C1E) else Color.White) else it.compositeOver(background) }
        val onSurface = if (dark) Color.White else Color.Black
        val divider = theme.lists.dividersColors.resolve(dark)
        val base = if (dark) darkColorScheme() else lightColorScheme()
        val dynamic = if (useDynamic) (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)) else null
        val primary = dynamic?.primary ?: accent
        base.copy(
            primary = primary,
            onPrimary = primary.contrasting(),
            primaryContainer = primary.copy(alpha = 0.18f).compositeOver(surface),
            onPrimaryContainer = onSurface,
            secondary = primary,
            onSecondary = primary.contrasting(),
            secondaryContainer = primary.copy(alpha = 0.16f).compositeOver(surface),
            onSecondaryContainer = onSurface,
            tertiary = WColors.Orange,
            background = background,
            onBackground = onSurface,
            surface = background,
            onSurface = onSurface,
            surfaceVariant = surface,
            onSurfaceVariant = onSurface.copy(alpha = 0.6f),
            surfaceContainerLowest = surface,
            surfaceContainerLow = surface,
            surfaceContainer = surface,
            surfaceContainerHigh = surface.brighter(if (dark) 0.04f else 0f),
            surfaceContainerHighest = surface.brighter(if (dark) 0.08f else 0f),
            outline = divider,
            outlineVariant = divider,
            error = WColors.Red,
            inverseSurface = if (dark) Color.White else Color(0xFF1C1C1E),
            inverseOnSurface = if (dark) Color.Black else Color.White,
        )
    }

    CompositionLocalProvider(
        LocalWinstonTheme provides theme,
        LocalIsDark provides dark,
        LocalAppSettings provides settings,
    ) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
