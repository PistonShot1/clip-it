package co.quantyr.clipit.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * Clipward's Material 3 colors: tonal palettes generated from the brand aqua (#2EE6F0) with
 * Google's material-color-utilities, except that dark keeps the exact aqua as `primary`.
 * Light can't: aqua on white is only 1.5:1, so it uses the palette's teal.
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF00696E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF9CF0F6),
    onPrimaryContainer = Color(0xFF004F53),
    inversePrimary = Color(0xFF80D4DA),
    secondary = Color(0xFF4A6364),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8E9),
    onSecondaryContainer = Color(0xFF324B4D),
    tertiary = Color(0xFF4E5F7D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD6E3FF),
    onTertiaryContainer = Color(0xFF374764),
    background = Color(0xFFF4FAFA),
    onBackground = Color(0xFF161D1D),
    surface = Color(0xFFF4FAFA),
    onSurface = Color(0xFF161D1D),
    surfaceVariant = Color(0xFFDAE4E5),
    onSurfaceVariant = Color(0xFF3F4949),
    surfaceTint = Color(0xFF00696E),
    inverseSurface = Color(0xFF2B3232),
    inverseOnSurface = Color(0xFFECF2F2),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    outline = Color(0xFF6F7979),
    outlineVariant = Color(0xFFBEC8C9),
    surfaceBright = Color(0xFFF4FAFA),
    surfaceDim = Color(0xFFD5DBDB),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF5F5),
    surfaceContainer = Color(0xFFE9EFEF),
    surfaceContainerHigh = Color(0xFFE3E9E9),
    surfaceContainerHighest = Color(0xFFDDE4E4),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF2EE6F0),
    onPrimary = Color(0xFF003739),
    primaryContainer = Color(0xFF004F53),
    onPrimaryContainer = Color(0xFF9CF0F6),
    inversePrimary = Color(0xFF00696E),
    secondary = Color(0xFFB1CCCD),
    onSecondary = Color(0xFF1B3436),
    secondaryContainer = Color(0xFF324B4D),
    onSecondaryContainer = Color(0xFFCCE8E9),
    tertiary = Color(0xFFB6C7E9),
    onTertiary = Color(0xFF20314C),
    tertiaryContainer = Color(0xFF374764),
    onTertiaryContainer = Color(0xFFD6E3FF),
    background = Color(0xFF0E1415),
    onBackground = Color(0xFFDDE4E4),
    surface = Color(0xFF0E1415),
    onSurface = Color(0xFFDDE4E4),
    surfaceVariant = Color(0xFF3F4949),
    onSurfaceVariant = Color(0xFFBEC8C9),
    surfaceTint = Color(0xFF2EE6F0),
    inverseSurface = Color(0xFFDDE4E4),
    inverseOnSurface = Color(0xFF2B3232),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF899393),
    outlineVariant = Color(0xFF3F4949),
    surfaceBright = Color(0xFF343A3B),
    surfaceDim = Color(0xFF0E1415),
    surfaceContainerLowest = Color(0xFF090F10),
    surfaceContainerLow = Color(0xFF161D1D),
    surfaceContainer = Color(0xFF1A2121),
    surfaceContainerHigh = Color(0xFF252B2B),
    surfaceContainerHighest = Color(0xFF303636),
)

/** The "Use wallpaper colors" setting (Android 12+). Off by default: Clipward's own aqua. */
object Appearance {
    private const val PREFS = "clipit-ui"
    private const val KEY_WALLPAPER = "wallpaper_colors"

    val wallpaperSupported get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    var wallpaperColors by mutableStateOf(false)
        private set

    fun load(context: Context) {
        wallpaperColors = saved(context)
    }

    fun setWallpaperColors(context: Context, on: Boolean) {
        wallpaperColors = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_WALLPAPER, on).apply()
    }

    private fun saved(context: Context) = wallpaperSupported &&
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_WALLPAPER, false)

    /** For UI outside Compose (the keyboard), so it always matches the app. */
    fun colorScheme(context: Context): ColorScheme {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return colorScheme(context, night == Configuration.UI_MODE_NIGHT_YES, saved(context))
    }

    internal fun colorScheme(context: Context, dark: Boolean, wallpaper: Boolean): ColorScheme = when {
        wallpaper && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
}

@Composable
fun ClipwardTheme(content: @Composable () -> Unit) {
    val scheme = Appearance.colorScheme(LocalContext.current, isSystemInDarkTheme(), Appearance.wallpaperColors)
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Material has no "success" role: a green that passes 3:1 on every surface, light and dark. */
val successColor: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF6FDC9A) else Color(0xFF006D3B)

/** Rows and cards sitting on `surface`. */
val groupColor: Color
    @Composable get() =
        if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLowest
