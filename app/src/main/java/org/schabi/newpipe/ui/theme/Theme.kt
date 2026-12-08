package org.schabi.newpipe.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

enum class ThemeMode(val label: String) {
    SYSTEM("Sistema"),
    LIGHT("Claro"),
    DARK("Oscuro")
}

enum class AppColorPalette(
    val id: String,
    val label: String,
    val lightPreview: Color,
    val darkPreview: Color
) {
    CRIMSON("crimson", "Carmesí (Original)", Color(0xFFB71C1C), Color(0xFFFFB4AB)),
    OCEAN("ocean", "Océano", Color(0xFF0061A4), Color(0xFF9ECAFF)),
    EMERALD("emerald", "Esmeralda", Color(0xFF146C2E), Color(0xFF81D991)),
    AMETHYST("amethyst", "Amatista", Color(0xFF6750A4), Color(0xFFD0BCFF)),
    AMBER("amber", "Ámbar", Color(0xFF9A4500), Color(0xFFFFB784)),
    GRAPHITE("graphite", "Grafito", Color(0xFF43474E), Color(0xFFC3C7CF))
}

private fun crimsonLightScheme(): ColorScheme = lightColorScheme(
    primary = Color(0xFFB71C1C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDAD6),
    onPrimaryContainer = Color(0xFF410002),
    secondary = Color(0xFF775652),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDAD6),
    onSecondaryContainer = Color(0xFF2C1512),
    tertiary = Color(0xFF715B2E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFEDFA6),
    onTertiaryContainer = Color(0xFF261900),
    background = Color(0xFFFFFBFF),
    onBackground = Color(0xFF201A19),
    surface = Color(0xFFFFFBFF),
    onSurface = Color(0xFF201A19),
    surfaceVariant = Color(0xFFF5DDDA),
    onSurfaceVariant = Color(0xFF534341)
)

private fun crimsonDarkScheme(): ColorScheme = darkColorScheme(
    primary = Color(0xFFFFB4AB),
    onPrimary = Color(0xFF690005),
    primaryContainer = Color(0xFF93000A),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = Color(0xFFE7BDB8),
    onSecondary = Color(0xFF442926),
    secondaryContainer = Color(0xFF5D3F3C),
    onSecondaryContainer = Color(0xFFFFDAD6),
    tertiary = Color(0xFFE0C38C),
    onTertiary = Color(0xFF3F2E04),
    tertiaryContainer = Color(0xFF584419),
    onTertiaryContainer = Color(0xFFFEDFA6),
    background = Color(0xFF1A1110),
    onBackground = Color(0xFFF1DFDD),
    surface = Color(0xFF1A1110),
    onSurface = Color(0xFFF1DFDD),
    surfaceVariant = Color(0xFF534341),
    onSurfaceVariant = Color(0xFFD8C2BF)
)

private fun oceanLightScheme(): ColorScheme = lightColorScheme(
    primary = Color(0xFF0061A4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1E4FF),
    onPrimaryContainer = Color(0xFF001D36),
    secondary = Color(0xFF535F70),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7E3F7),
    onSecondaryContainer = Color(0xFF101C2B),
    tertiary = Color(0xFF6B5778),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF2DAFF),
    onTertiaryContainer = Color(0xFF251431),
    background = Color(0xFFFDFCFF),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFDFCFF),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFDFE2EB),
    onSurfaceVariant = Color(0xFF43474E)
)

private fun oceanDarkScheme(): ColorScheme = darkColorScheme(
    primary = Color(0xFF9ECAFF),
    onPrimary = Color(0xFF003258),
    primaryContainer = Color(0xFF00497D),
    onPrimaryContainer = Color(0xFFD1E4FF),
    secondary = Color(0xFFBBC7DB),
    onSecondary = Color(0xFF253140),
    secondaryContainer = Color(0xFF3B4858),
    onSecondaryContainer = Color(0xFFD7E3F7),
    tertiary = Color(0xFFD6BEE4),
    onTertiary = Color(0xFF3B2948),
    tertiaryContainer = Color(0xFF523F5F),
    onTertiaryContainer = Color(0xFFF2DAFF),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF43474E),
    onSurfaceVariant = Color(0xFFC3C7CF)
)

private fun emeraldLightScheme(): ColorScheme = lightColorScheme(
    primary = Color(0xFF146C2E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA2F6AE),
    onPrimaryContainer = Color(0xFF002108),
    secondary = Color(0xFF506352),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD3E8D3),
    onSecondaryContainer = Color(0xFF0E1F12),
    tertiary = Color(0xFF3A656E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFBEEAF5),
    onTertiaryContainer = Color(0xFF001F25),
    background = Color(0xFFF6FBF3),
    onBackground = Color(0xFF181D18),
    surface = Color(0xFFF6FBF3),
    onSurface = Color(0xFF181D18),
    surfaceVariant = Color(0xFFDDE5DA),
    onSurfaceVariant = Color(0xFF414941)
)

private fun emeraldDarkScheme(): ColorScheme = darkColorScheme(
    primary = Color(0xFF81D991),
    onPrimary = Color(0xFF003914),
    primaryContainer = Color(0xFF00531F),
    onPrimaryContainer = Color(0xFFA2F6AE),
    secondary = Color(0xFFB7CCB7),
    onSecondary = Color(0xFF233426),
    secondaryContainer = Color(0xFF394B3B),
    onSecondaryContainer = Color(0xFFD3E8D3),
    tertiary = Color(0xFFA2CED9),
    onTertiary = Color(0xFF01363F),
    tertiaryContainer = Color(0xFF204D56),
    onTertiaryContainer = Color(0xFFBEEAF5),
    background = Color(0xFF101510),
    onBackground = Color(0xFFDFE4DC),
    surface = Color(0xFF101510),
    onSurface = Color(0xFFDFE4DC),
    surfaceVariant = Color(0xFF414941),
    onSurfaceVariant = Color(0xFFC1C9BF)
)

private fun amethystLightScheme(): ColorScheme = lightColorScheme(
    primary = Color(0xFF6750A4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF21005D),
    secondary = Color(0xFF625B71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8DEF8),
    onSecondaryContainer = Color(0xFF1D192B),
    tertiary = Color(0xFF7D5260),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD8E4),
    onTertiaryContainer = Color(0xFF31111D),
    background = Color(0xFFFEF7FF),
    onBackground = Color(0xFF1D1B20),
    surface = Color(0xFFFEF7FF),
    onSurface = Color(0xFF1D1B20),
    surfaceVariant = Color(0xFFE7E0EC),
    onSurfaceVariant = Color(0xFF49454F)
)

private fun amethystDarkScheme(): ColorScheme = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC),
    onSecondary = Color(0xFF332D41),
    secondaryContainer = Color(0xFF4A4458),
    onSecondaryContainer = Color(0xFFE8DEF8),
    tertiary = Color(0xFFEFB8C8),
    onTertiary = Color(0xFF492532),
    tertiaryContainer = Color(0xFF633B48),
    onTertiaryContainer = Color(0xFFFFD8E4),
    background = Color(0xFF141218),
    onBackground = Color(0xFFE6E0E9),
    surface = Color(0xFF141218),
    onSurface = Color(0xFFE6E0E9),
    surfaceVariant = Color(0xFF49454F),
    onSurfaceVariant = Color(0xFFCAC4D0)
)

private fun amberLightScheme(): ColorScheme = lightColorScheme(
    primary = Color(0xFF9A4500),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBC7),
    onPrimaryContainer = Color(0xFF321200),
    secondary = Color(0xFF755846),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDBC7),
    onSecondaryContainer = Color(0xFF2B1609),
    tertiary = Color(0xFF616033),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE7E5AC),
    onTertiaryContainer = Color(0xFF1D1D00),
    background = Color(0xFFFFF8F5),
    onBackground = Color(0xFF221A15),
    surface = Color(0xFFFFF8F5),
    onSurface = Color(0xFF221A15),
    surfaceVariant = Color(0xFFF4DED3),
    onSurfaceVariant = Color(0xFF52443C)
)

private fun amberDarkScheme(): ColorScheme = darkColorScheme(
    primary = Color(0xFFFFB784),
    onPrimary = Color(0xFF532200),
    primaryContainer = Color(0xFF753400),
    onPrimaryContainer = Color(0xFFFFDBC7),
    secondary = Color(0xFFE5BFA8),
    onSecondary = Color(0xFF432B1B),
    secondaryContainer = Color(0xFF5C4130),
    onSecondaryContainer = Color(0xFFFFDBC7),
    tertiary = Color(0xFFCBC992),
    onTertiary = Color(0xFF323209),
    tertiaryContainer = Color(0xFF49491E),
    onTertiaryContainer = Color(0xFFE7E5AC),
    background = Color(0xFF19120D),
    onBackground = Color(0xFFF0DFD7),
    surface = Color(0xFF19120D),
    onSurface = Color(0xFFF0DFD7),
    surfaceVariant = Color(0xFF52443C),
    onSurfaceVariant = Color(0xFFD7C3B8)
)

private fun graphiteLightScheme(): ColorScheme = lightColorScheme(
    primary = Color(0xFF43474E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE1E2E8),
    onPrimaryContainer = Color(0xFF181C22),
    secondary = Color(0xFF585E66),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE3EC),
    onSecondaryContainer = Color(0xFF151C22),
    tertiary = Color(0xFF685874),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEFDBFC),
    onTertiaryContainer = Color(0xFF23162E),
    background = Color(0xFFF9F9FC),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFF9F9FC),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFE0E2EC),
    onSurfaceVariant = Color(0xFF44474E)
)

private fun graphiteDarkScheme(): ColorScheme = darkColorScheme(
    primary = Color(0xFFC3C7CF),
    onPrimary = Color(0xFF2D3137),
    primaryContainer = Color(0xFF43474E),
    onPrimaryContainer = Color(0xFFE1E2E8),
    secondary = Color(0xFFC0C7D0),
    onSecondary = Color(0xFF2A3138),
    secondaryContainer = Color(0xFF41474E),
    onSecondaryContainer = Color(0xFFDCE3EC),
    tertiary = Color(0xFFD3BFE0),
    onTertiary = Color(0xFF382A44),
    tertiaryContainer = Color(0xFF4F415B),
    onTertiaryContainer = Color(0xFFEFDBFC),
    background = Color(0xFF121316),
    onBackground = Color(0xFFE2E2E6),
    surface = Color(0xFF121316),
    onSurface = Color(0xFFE2E2E6),
    surfaceVariant = Color(0xFF44474E),
    onSurfaceVariant = Color(0xFFC4C6D0)
)

@Composable
fun NewPipeTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    colorPalette: AppColorPalette = AppColorPalette.CRIMSON,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> when (colorPalette) {
            AppColorPalette.CRIMSON -> crimsonDarkScheme()
            AppColorPalette.OCEAN -> oceanDarkScheme()
            AppColorPalette.EMERALD -> emeraldDarkScheme()
            AppColorPalette.AMETHYST -> amethystDarkScheme()
            AppColorPalette.AMBER -> amberDarkScheme()
            AppColorPalette.GRAPHITE -> graphiteDarkScheme()
        }
        else -> when (colorPalette) {
            AppColorPalette.CRIMSON -> crimsonLightScheme()
            AppColorPalette.OCEAN -> oceanLightScheme()
            AppColorPalette.EMERALD -> emeraldLightScheme()
            AppColorPalette.AMETHYST -> amethystLightScheme()
            AppColorPalette.AMBER -> amberLightScheme()
            AppColorPalette.GRAPHITE -> graphiteLightScheme()
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
