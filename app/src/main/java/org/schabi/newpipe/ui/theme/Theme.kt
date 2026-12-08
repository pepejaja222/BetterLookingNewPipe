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
import org.schabi.newpipe.ui.data.ThemeMode

enum class AppColorPalette(
    val key: String,
    val label: String,
    val lightPreview: Color,
    val darkPreview: Color
) {
    CRIMSON("crimson", "Carmesí NewPipe", Color(0xFFB71C1C), Color(0xFFFFB4AB)),
    OCEAN("ocean", "Océano Cobalto", Color(0xFF0061A4), Color(0xFF9ECAFF)),
    EMERALD("emerald", "Bosque Esmeralda", Color(0xFF1B6D38), Color(0xFF86D997)),
    AMETHYST("amethyst", "Lavanda Amatista", Color(0xFF6750A4), Color(0xFFD0BCFF)),
    AMBER("amber", "Ámbar Terracota", Color(0xFF8F4E00), Color(0xFFFFB870)),
    MONOCHROME("monochrome", "Grafito Minimal", Color(0xFF3A3A3C), Color(0xFFD1D1D6));

    companion object {
        fun fromKey(key: String?): AppColorPalette =
            entries.firstOrNull { it.key == key } ?: CRIMSON
    }
}

private fun paletteLightScheme(palette: AppColorPalette): ColorScheme = when (palette) {
    AppColorPalette.CRIMSON -> lightColorScheme(
        primary = Color(0xFFB71C1C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDAD6),
        onPrimaryContainer = Color(0xFF410002),
        secondary = Color(0xFF775652),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFDAD6),
        onSecondaryContainer = Color(0xFF2C1512),
        background = Color(0xFFFFFBFF),
        surface = Color(0xFFFFFBFF),
        surfaceVariant = Color(0xFFF5DDDA)
    )

    AppColorPalette.OCEAN -> lightColorScheme(
        primary = Color(0xFF0061A4),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD1E4FF),
        onPrimaryContainer = Color(0xFF001D36),
        secondary = Color(0xFF535F70),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD7E3F7),
        onSecondaryContainer = Color(0xFF101C2B),
        background = Color(0xFFFDFCFF),
        surface = Color(0xFFFDFCFF),
        surfaceVariant = Color(0xFFDFE2EB)
    )

    AppColorPalette.EMERALD -> lightColorScheme(
        primary = Color(0xFF1B6D38),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFA3F5B2),
        onPrimaryContainer = Color(0xFF00210B),
        secondary = Color(0xFF506352),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD2E8D3),
        onSecondaryContainer = Color(0xFF0E1F12),
        background = Color(0xFFF6FBF3),
        surface = Color(0xFFF6FBF3),
        surfaceVariant = Color(0xFFDDE5DA)
    )

    AppColorPalette.AMETHYST -> lightColorScheme(
        primary = Color(0xFF6750A4),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFEADDFF),
        onPrimaryContainer = Color(0xFF21005D),
        secondary = Color(0xFF625B71),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE8DEF8),
        onSecondaryContainer = Color(0xFF1D192B),
        background = Color(0xFFFEF7FF),
        surface = Color(0xFFFEF7FF),
        surfaceVariant = Color(0xFFE7E0EC)
    )

    AppColorPalette.AMBER -> lightColorScheme(
        primary = Color(0xFF8F4E00),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDCC1),
        onPrimaryContainer = Color(0xFF2E1500),
        secondary = Color(0xFF745943),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFDCC1),
        onSecondaryContainer = Color(0xFF2A1707),
        background = Color(0xFFFFFBFF),
        surface = Color(0xFFFFFBFF),
        surfaceVariant = Color(0xFFF3DFD1)
    )

    AppColorPalette.MONOCHROME -> lightColorScheme(
        primary = Color(0xFF2C2C2E),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE5E5EA),
        onPrimaryContainer = Color(0xFF1C1C1E),
        secondary = Color(0xFF5E5E62),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFEAEAEF),
        onSecondaryContainer = Color(0xFF1C1C1E),
        background = Color(0xFFFAFAFC),
        surface = Color(0xFFFAFAFC),
        surfaceVariant = Color(0xFFE5E5EA)
    )
}

private fun paletteDarkScheme(palette: AppColorPalette): ColorScheme = when (palette) {
    AppColorPalette.CRIMSON -> darkColorScheme(
        primary = Color(0xFFFFB4AB),
        onPrimary = Color(0xFF690005),
        primaryContainer = Color(0xFF93000A),
        onPrimaryContainer = Color(0xFFFFDAD6),
        secondary = Color(0xFFE7BDB8),
        onSecondary = Color(0xFF442926),
        secondaryContainer = Color(0xFF5D3F3C),
        onSecondaryContainer = Color(0xFFFFDAD6),
        background = Color(0xFF141212),
        surface = Color(0xFF141212),
        surfaceVariant = Color(0xFF322827)
    )

    AppColorPalette.OCEAN -> darkColorScheme(
        primary = Color(0xFF9ECAFF),
        onPrimary = Color(0xFF003258),
        primaryContainer = Color(0xFF00497D),
        onPrimaryContainer = Color(0xFFD1E4FF),
        secondary = Color(0xFFBBC7DB),
        onSecondary = Color(0xFF253140),
        secondaryContainer = Color(0xFF3B4858),
        onSecondaryContainer = Color(0xFFD7E3F7),
        background = Color(0xFF101318),
        surface = Color(0xFF101318),
        surfaceVariant = Color(0xFF272E38)
    )

    AppColorPalette.EMERALD -> darkColorScheme(
        primary = Color(0xFF86D997),
        onPrimary = Color(0xFF003917),
        primaryContainer = Color(0xFF005224),
        onPrimaryContainer = Color(0xFFA3F5B2),
        secondary = Color(0xFFB7CCB8),
        onSecondary = Color(0xFF233426),
        secondaryContainer = Color(0xFF394B3C),
        onSecondaryContainer = Color(0xFFD2E8D3),
        background = Color(0xFF0F1510),
        surface = Color(0xFF0F1510),
        surfaceVariant = Color(0xFF242E25)
    )

    AppColorPalette.AMETHYST -> darkColorScheme(
        primary = Color(0xFFD0BCFF),
        onPrimary = Color(0xFF381E72),
        primaryContainer = Color(0xFF4F378B),
        onPrimaryContainer = Color(0xFFEADDFF),
        secondary = Color(0xFFCCC2DC),
        onSecondary = Color(0xFF332D41),
        secondaryContainer = Color(0xFF4A4458),
        onSecondaryContainer = Color(0xFFE8DEF8),
        background = Color(0xFF141218),
        surface = Color(0xFF141218),
        surfaceVariant = Color(0xFF2B2733)
    )

    AppColorPalette.AMBER -> darkColorScheme(
        primary = Color(0
