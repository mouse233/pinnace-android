package app.pinnace.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

internal val LocalPinnaceDarkTheme = staticCompositionLocalOf { false }

/**
 * Material 3 theme. The minimum SDK is 31, so Android 12+ dynamic color is always available;
 * a fixed fallback palette is only needed if dynamic color is disabled in Settings.
 */
@Composable
fun PinnaceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme =
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    // Expressive motion is the single source of truth for component and navigation motion.
    CompositionLocalProvider(LocalPinnaceDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}

/**
 * Page backdrop for Material 3 Expressive screens: light mode uses the soft tinted
 * `surfaceContainer` canvas so `surfaceContainerLowest` cards stand forward rather than appearing
 * darker than the page; dark mode keeps `background` darker than elevated cards.
 */
@Composable
internal fun pinnacePageBackground(): Color =
    if (LocalRemoteBlackSkin.current || LocalPinnaceDarkTheme.current) {
        MaterialTheme.colorScheme.background
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

/** Card and grouped list container color paired with [pinnacePageBackground]. */
@Composable
internal fun pinnaceCardBackground(): Color =
    if (LocalRemoteBlackSkin.current || LocalPinnaceDarkTheme.current) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

/** Recessed container color for nested controls and status/log boxes inside cards. */
@Composable
internal fun pinnaceNestedSurface(): Color =
    if (LocalRemoteBlackSkin.current || LocalPinnaceDarkTheme.current) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun pinnaceTopAppBarColors(): TopAppBarColors {
    val pageBackground = pinnacePageBackground()
    val scrolled = if (LocalRemoteBlackSkin.current || LocalPinnaceDarkTheme.current) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    return TopAppBarDefaults.topAppBarColors(
        containerColor = pageBackground,
        scrolledContainerColor = scrolled,
    )
}

/**
 * True while the remote controls are painted with the OLED skin. Surfaces that would otherwise
 * pick up a tonal tint or an accent container read this to stay black and neutral.
 */
internal val LocalRemoteBlackSkin = staticCompositionLocalOf { false }

@Composable
internal fun remoteControlIconButtonColors(): IconButtonColors =
    if (LocalRemoteBlackSkin.current) {
        IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
    } else {
        IconButtonDefaults.filledTonalIconButtonColors()
    }

/**
 * Scopes the remote controls (the bottom bar and the launcher) to a pure black surface when
 * [oled] is set. Accents and errors are fixed so the skin looks the same over a light and a dark
 * app theme; matching the appearance simply keeps the app's own scheme.
 */
@Composable
fun PinnaceRemoteTheme(oled: Boolean, content: @Composable () -> Unit) {
    if (!oled) {
        content()
        return
    }
    val base = MaterialTheme.colorScheme
    val colorScheme = remember(base) {
        base.copy(
            primary = Color(0xFF0A84FF),
            onPrimary = Color.White,
            primaryContainer = Color(0xFF123A63),
            onPrimaryContainer = Color(0xFFD3E8FF),
            inversePrimary = Color(0xFF7FBFFF),
            secondary = Color(0xFF64D2FF),
            onSecondary = Color(0xFF003547),
            secondaryContainer = Color(0xFF14333F),
            onSecondaryContainer = Color(0xFFD6F0F7),
            tertiary = Color(0xFFBF5AF2),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFF3A1D4A),
            onTertiaryContainer = Color(0xFFF0D9FF),
            background = Color.Black,
            onBackground = Color.White,
            surface = Color.Black,
            onSurface = Color.White,
            surfaceVariant = Color(0xFF1F1F1F),
            onSurfaceVariant = Color(0xFFAEAEB2),
            surfaceTint = Color(0xFF0A84FF),
            inverseSurface = Color(0xFFE5E5EA),
            inverseOnSurface = Color(0xFF1C1C1E),
            error = Color(0xFFFF453A),
            onError = Color.White,
            errorContainer = Color(0xFF5A1A17),
            onErrorContainer = Color(0xFFFFDAD7),
            outline = Color(0xFF48484A),
            outlineVariant = Color(0xFF2C2C2E),
            scrim = Color.Black,
            surfaceBright = Color(0xFF2C2C2E),
            surfaceDim = Color.Black,
            surfaceContainer = Color(0xFF0F0F0F),
            surfaceContainerHigh = Color(0xFF161616),
            surfaceContainerHighest = Color(0xFF1F1F1F),
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainerLowest = Color.Black,
        )
    }
    CompositionLocalProvider(LocalRemoteBlackSkin provides true) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}
