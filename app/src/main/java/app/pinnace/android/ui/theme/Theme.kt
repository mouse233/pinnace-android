package app.pinnace.android.ui.theme

import android.annotation.SuppressLint
import android.content.res.Resources
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

private const val ANDROID_RESOURCE_PACKAGE = "android"
private const val CONFIG_BODY_FONT_FAMILY = "config_bodyFontFamily"
private const val CONFIG_HEADLINE_FONT_FAMILY = "config_headlineFontFamily"

private val SystemFontWeights = listOf(
    FontWeight.Thin,
    FontWeight.ExtraLight,
    FontWeight.Light,
    FontWeight.Normal,
    FontWeight.Medium,
    FontWeight.SemiBold,
    FontWeight.Bold,
    FontWeight.ExtraBold,
    FontWeight.Black,
)

private val SystemFontStyles = listOf(
    FontStyle.Normal,
    FontStyle.Italic,
)

private fun normalizeDeviceFontFamilyName(familyName: String?): String? =
    familyName
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals("sans-serif", ignoreCase = true) }

internal fun deviceFontFamilyOrDefault(familyName: String?): FontFamily {
    val normalized = normalizeDeviceFontFamilyName(familyName) ?: return FontFamily.Default
    val descriptor = DeviceFontFamilyName(normalized)
    val fonts = SystemFontWeights.flatMap { weight ->
        SystemFontStyles.map { style ->
            Font(descriptor, weight = weight, style = style)
        }
    }
    return FontFamily(fonts)
}

internal fun createPinnaceTypography(
    bodyFontFamilyName: String? = null,
    headlineFontFamilyName: String? = null,
): Typography {
    val bodyFontFamily = deviceFontFamilyOrDefault(bodyFontFamilyName)
    val headlineFontFamily =
        if (normalizeDeviceFontFamilyName(headlineFontFamilyName) != null) {
            deviceFontFamilyOrDefault(headlineFontFamilyName)
        } else {
            bodyFontFamily
        }
    val base = Typography(fontFamily = bodyFontFamily)
    if (headlineFontFamily == bodyFontFamily) return base
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = headlineFontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = headlineFontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = headlineFontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = headlineFontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = headlineFontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = headlineFontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = headlineFontFamily),
        displayLargeEmphasized = base.displayLargeEmphasized.copy(fontFamily = headlineFontFamily),
        displayMediumEmphasized = base.displayMediumEmphasized.copy(fontFamily = headlineFontFamily),
        displaySmallEmphasized = base.displaySmallEmphasized.copy(fontFamily = headlineFontFamily),
        headlineLargeEmphasized = base.headlineLargeEmphasized.copy(fontFamily = headlineFontFamily),
        headlineMediumEmphasized = base.headlineMediumEmphasized.copy(fontFamily = headlineFontFamily),
        headlineSmallEmphasized = base.headlineSmallEmphasized.copy(fontFamily = headlineFontFamily),
        titleLargeEmphasized = base.titleLargeEmphasized.copy(fontFamily = headlineFontFamily),
    )
}

// AOSP exposes OEM/user-configured system fonts (e.g. Pixel's Google Sans) via hidden framework
// string resources, whereas FontFamily.Default / Typeface.DEFAULT still maps to "sans-serif" (Roboto).
@SuppressLint("DiscouragedApi")
private fun readFrameworkString(resources: Resources, name: String): String? {
    val id = resources.getIdentifier(name, "string", ANDROID_RESOURCE_PACKAGE)
    if (id == 0) return null
    return try {
        resources.getString(id)
    } catch (_: Resources.NotFoundException) {
        null
    }
}

private fun systemPinnaceTypography(resources: Resources): Typography =
    createPinnaceTypography(
        bodyFontFamilyName = readFrameworkString(resources, CONFIG_BODY_FONT_FAMILY),
        headlineFontFamilyName = readFrameworkString(resources, CONFIG_HEADLINE_FONT_FAMILY),
    )

internal val PinnaceTypography = createPinnaceTypography()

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
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val colorScheme =
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val typography = remember(resources, configuration) {
        systemPinnaceTypography(resources)
    }
    // Expressive motion is the single source of truth for component and navigation motion.
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}

/**
 * Page backdrop for Material 3 Expressive screens: uses `surfaceContainer` in both light and dark
 * modes so `surfaceBright` cards stand forward consistently (matching system Settings).
 */
@Composable
internal fun pinnacePageBackground(): Color =
    if (LocalRemoteBlackSkin.current) {
        MaterialTheme.colorScheme.background
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

/** Card and grouped list container color paired with [pinnacePageBackground]. */
@Composable
internal fun pinnaceCardBackground(): Color =
    if (LocalRemoteBlackSkin.current) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surfaceBright
    }

/** Recessed container color for nested controls and status/log boxes inside cards. */
@Composable
internal fun pinnaceNestedSurface(): Color =
    if (LocalRemoteBlackSkin.current) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun pinnaceTopAppBarColors(): TopAppBarColors =
    TopAppBarDefaults.topAppBarColors(
        containerColor = pinnacePageBackground(),
        scrolledContainerColor = if (LocalRemoteBlackSkin.current) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
    )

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
