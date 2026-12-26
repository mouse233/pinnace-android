package app.pinnace.android.ui.theme

import android.annotation.SuppressLint
import android.content.res.Resources
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.PositionedGlyphs
import android.graphics.text.TextRunShaper
import android.os.Build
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

private const val ANDROID_RESOURCE_PACKAGE = "android"
private const val CONFIG_BODY_FONT_FAMILY = "config_bodyFontFamily"
private const val CONFIG_HEADLINE_FONT_FAMILY = "config_headlineFontFamily"
private const val EXPRESSIVE_FLEX_FONT_FAMILY = "google-sans-flex"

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

// Additional requests, including the existing bold companions. The default comes from
// Material's TextStyle. These are candidates to probe, not a claim about the device's XML.
private val BoldCompanion = setOf(FontWeight.Bold)
private val ExtraBoldCompanion = setOf(FontWeight.ExtraBold)
private val SemiBoldAndBlack = setOf(FontWeight.SemiBold, FontWeight.Black)
// Markdown and legal headings use SemiBold. Inline strong spans can also reach
// titleMedium, titleSmall and labelLarge (table headers). Italics use the fallback chain.
private val HeadingOverrides = BoldCompanion + FontWeight.SemiBold
private val TitleAndLabelOverrides = ExtraBoldCompanion + FontWeight.SemiBold + FontWeight.Bold

private data class ExpressiveRoleSpec(
    val variableFamilyName: String,
    val additionalWeights: Set<FontWeight>,
    val isHeadline: Boolean,
    val expressiveLetterSpacing: TextUnit = 0.sp,
)

private val DisplayLargeSpec = ExpressiveRoleSpec("variable-display-large", BoldCompanion, isHeadline = true)
private val DisplayMediumSpec = ExpressiveRoleSpec("variable-display-medium", BoldCompanion, isHeadline = true)
private val DisplaySmallSpec = ExpressiveRoleSpec("variable-display-small", BoldCompanion, isHeadline = true)
private val HeadlineLargeSpec = ExpressiveRoleSpec("variable-headline-large", BoldCompanion, isHeadline = true)
private val HeadlineMediumSpec = ExpressiveRoleSpec("variable-headline-medium", BoldCompanion, isHeadline = true)
private val HeadlineSmallSpec = ExpressiveRoleSpec("variable-headline-small", HeadingOverrides, isHeadline = true)
private val TitleLargeSpec = ExpressiveRoleSpec("variable-title-large", HeadingOverrides, isHeadline = true)
private val TitleMediumSpec = ExpressiveRoleSpec("variable-title-medium", TitleAndLabelOverrides, isHeadline = false)
private val TitleSmallSpec = ExpressiveRoleSpec("variable-title-small", ExtraBoldCompanion + FontWeight.Normal + FontWeight.Bold, isHeadline = false)
private val BodyLargeSpec = ExpressiveRoleSpec("variable-body-large", BoldCompanion, isHeadline = false)
private val BodyMediumSpec = ExpressiveRoleSpec("variable-body-medium", BoldCompanion + FontWeight.Medium, isHeadline = false)
private val BodySmallSpec = ExpressiveRoleSpec("variable-body-small", BoldCompanion, isHeadline = false, expressiveLetterSpacing = 0.1.sp)
private val LabelLargeSpec = ExpressiveRoleSpec("variable-label-large", TitleAndLabelOverrides, isHeadline = false)
private val LabelMediumSpec = ExpressiveRoleSpec("variable-label-medium", ExtraBoldCompanion, isHeadline = false, expressiveLetterSpacing = 0.1.sp)
private val LabelSmallSpec = ExpressiveRoleSpec("variable-label-small", ExtraBoldCompanion, isHeadline = false, expressiveLetterSpacing = 0.1.sp)

private val DisplayLargeEmphasizedSpec = ExpressiveRoleSpec("variable-display-large-emphasized", ExtraBoldCompanion, isHeadline = true)
private val DisplayMediumEmphasizedSpec = ExpressiveRoleSpec("variable-display-medium-emphasized", ExtraBoldCompanion, isHeadline = true)
private val DisplaySmallEmphasizedSpec = ExpressiveRoleSpec("variable-display-small-emphasized", ExtraBoldCompanion, isHeadline = true)
private val HeadlineLargeEmphasizedSpec = ExpressiveRoleSpec("variable-headline-large-emphasized", ExtraBoldCompanion, isHeadline = true)
private val HeadlineMediumEmphasizedSpec = ExpressiveRoleSpec("variable-headline-medium-emphasized", ExtraBoldCompanion, isHeadline = true)
private val HeadlineSmallEmphasizedSpec = ExpressiveRoleSpec("variable-headline-small-emphasized", ExtraBoldCompanion, isHeadline = true)
private val TitleLargeEmphasizedSpec = ExpressiveRoleSpec("variable-title-large-emphasized", ExtraBoldCompanion, isHeadline = true)
private val TitleMediumEmphasizedSpec = ExpressiveRoleSpec("variable-title-medium-emphasized", SemiBoldAndBlack, isHeadline = false)
private val TitleSmallEmphasizedSpec = ExpressiveRoleSpec("variable-title-small-emphasized", SemiBoldAndBlack, isHeadline = false)
private val BodyLargeEmphasizedSpec = ExpressiveRoleSpec("variable-body-large-emphasized", ExtraBoldCompanion, isHeadline = false)
private val BodyMediumEmphasizedSpec = ExpressiveRoleSpec("variable-body-medium-emphasized", ExtraBoldCompanion, isHeadline = false)
private val BodySmallEmphasizedSpec = ExpressiveRoleSpec("variable-body-small-emphasized", ExtraBoldCompanion, isHeadline = false)
private val LabelLargeEmphasizedSpec = ExpressiveRoleSpec("variable-label-large-emphasized", SemiBoldAndBlack, isHeadline = false)
private val LabelMediumEmphasizedSpec = ExpressiveRoleSpec("variable-label-medium-emphasized", SemiBoldAndBlack, isHeadline = false, expressiveLetterSpacing = 0.1.sp)
private val LabelSmallEmphasizedSpec = ExpressiveRoleSpec("variable-label-small-emphasized", SemiBoldAndBlack, isHeadline = false, expressiveLetterSpacing = 0.1.sp)

private fun normalizeDeviceFontFamilyName(familyName: String?): String? =
    familyName
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals("sans-serif", ignoreCase = true) }

private fun isGoogleSansOrUnset(normalizedFamilyName: String?): Boolean =
    normalizedFamilyName == null ||
        normalizedFamilyName.startsWith("google-sans", ignoreCase = true)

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

internal fun buildRoleFontFamily(
    roleName: String,
    roleWeights: Set<FontWeight>,
    flexWeights: Set<FontWeight>,
    fallbackName: String?,
    flexName: String = EXPRESSIVE_FLEX_FONT_FAMILY,
): FontFamily {
    val roleDescriptor = DeviceFontFamilyName(roleName)
    val flexDescriptor = DeviceFontFamilyName(flexName)
    val fallbackDescriptor = DeviceFontFamilyName(fallbackName ?: "sans-serif")
    val fonts = buildList {
        for (weight in SystemFontWeights) {
            for (style in SystemFontStyles) {
                if (style == FontStyle.Normal && weight in roleWeights) {
                    add(Font(roleDescriptor, weight = weight, style = style))
                }
                if (weight in flexWeights) {
                    add(Font(flexDescriptor, weight = weight, style = style))
                }
                // Keep exact matches for overrides and italics even on a role-only device.
                if (weight !in flexWeights || (fallbackName != null && fallbackName != flexName)) {
                    add(Font(fallbackDescriptor, weight = weight, style = style))
                }
            }
        }
    }
    return FontFamily(fonts)
}

internal fun createPinnaceTypography(
    bodyFontFamilyName: String? = null,
    headlineFontFamilyName: String? = null,
    preferExpressiveFonts: Boolean = false,
    supportedWeights: (String, Collection<FontWeight>) -> Set<FontWeight> = ::deviceFontWeights,
): Typography {
    val normalizedBody = normalizeDeviceFontFamilyName(bodyFontFamilyName)
    val normalizedHeadline = normalizeDeviceFontFamilyName(headlineFontFamilyName) ?: normalizedBody

    val bodyFontFamily = deviceFontFamilyOrDefault(normalizedBody)
    val headlineFontFamily =
        if (normalizedHeadline == normalizedBody) bodyFontFamily else deviceFontFamilyOrDefault(normalizedHeadline)

    val allowExpressive = preferExpressiveFonts &&
        isGoogleSansOrUnset(normalizedBody) &&
        isGoogleSansOrUnset(normalizedHeadline)

    val flexWeights = if (allowExpressive) {
        supportedWeights(EXPRESSIVE_FLEX_FONT_FAMILY, SystemFontWeights)
    } else {
        emptySet()
    }

    fun TextStyle.withRole(spec: ExpressiveRoleSpec): TextStyle {
        val fallbackName = if (spec.isHeadline) normalizedHeadline else normalizedBody
        val fallbackFamily = if (spec.isHeadline) headlineFontFamily else bodyFontFamily
        val requestedWeight = requireNotNull(fontWeight)
        val roleWeights = if (allowExpressive) {
            supportedWeights(spec.variableFamilyName, spec.additionalWeights + requestedWeight)
        } else {
            emptySet()
        }
        val usingExpressive = roleWeights.isNotEmpty() || flexWeights.isNotEmpty()
        val family = if (usingExpressive) {
            buildRoleFontFamily(spec.variableFamilyName, roleWeights, flexWeights, fallbackName)
        } else {
            fallbackFamily
        }
        // Pinnace uses its own tighter tracking for expressive system families.
        val targetTracking = if (usingExpressive) spec.expressiveLetterSpacing else letterSpacing
        return if (family == fontFamily && targetTracking == letterSpacing) {
            this
        } else {
            copy(fontFamily = family, letterSpacing = targetTracking)
        }
    }

    val base = Typography(fontFamily = bodyFontFamily)
    if (!allowExpressive && headlineFontFamily == bodyFontFamily) return base
    return base.copy(
        displayLarge = base.displayLarge.withRole(DisplayLargeSpec),
        displayMedium = base.displayMedium.withRole(DisplayMediumSpec),
        displaySmall = base.displaySmall.withRole(DisplaySmallSpec),
        headlineLarge = base.headlineLarge.withRole(HeadlineLargeSpec),
        headlineMedium = base.headlineMedium.withRole(HeadlineMediumSpec),
        headlineSmall = base.headlineSmall.withRole(HeadlineSmallSpec),
        titleLarge = base.titleLarge.withRole(TitleLargeSpec),
        titleMedium = base.titleMedium.withRole(TitleMediumSpec),
        titleSmall = base.titleSmall.withRole(TitleSmallSpec),
        bodyLarge = base.bodyLarge.withRole(BodyLargeSpec),
        bodyMedium = base.bodyMedium.withRole(BodyMediumSpec),
        bodySmall = base.bodySmall.withRole(BodySmallSpec),
        labelLarge = base.labelLarge.withRole(LabelLargeSpec),
        labelMedium = base.labelMedium.withRole(LabelMediumSpec),
        labelSmall = base.labelSmall.withRole(LabelSmallSpec),
        displayLargeEmphasized = base.displayLargeEmphasized.withRole(DisplayLargeEmphasizedSpec),
        displayMediumEmphasized = base.displayMediumEmphasized.withRole(DisplayMediumEmphasizedSpec),
        displaySmallEmphasized = base.displaySmallEmphasized.withRole(DisplaySmallEmphasizedSpec),
        headlineLargeEmphasized = base.headlineLargeEmphasized.withRole(HeadlineLargeEmphasizedSpec),
        headlineMediumEmphasized = base.headlineMediumEmphasized.withRole(HeadlineMediumEmphasizedSpec),
        headlineSmallEmphasized = base.headlineSmallEmphasized.withRole(HeadlineSmallEmphasizedSpec),
        titleLargeEmphasized = base.titleLargeEmphasized.withRole(TitleLargeEmphasizedSpec),
        titleMediumEmphasized = base.titleMediumEmphasized.withRole(TitleMediumEmphasizedSpec),
        titleSmallEmphasized = base.titleSmallEmphasized.withRole(TitleSmallEmphasizedSpec),
        bodyLargeEmphasized = base.bodyLargeEmphasized.withRole(BodyLargeEmphasizedSpec),
        bodyMediumEmphasized = base.bodyMediumEmphasized.withRole(BodyMediumEmphasizedSpec),
        bodySmallEmphasized = base.bodySmallEmphasized.withRole(BodySmallEmphasizedSpec),
        labelLargeEmphasized = base.labelLargeEmphasized.withRole(LabelLargeEmphasizedSpec),
        labelMediumEmphasized = base.labelMediumEmphasized.withRole(LabelMediumEmphasizedSpec),
        labelSmallEmphasized = base.labelSmallEmphasized.withRole(LabelSmallEmphasizedSpec),
    )
}

// Compose selects exact weight/style descriptors before trying optional device fonts.
// Typeface.weight reports the request, even when Android picked a nearby static face.
// Inspect the shaped Latin glyph, preserving the registered optical size, width and rounding.
internal fun deviceFontWeights(name: String, candidates: Collection<FontWeight>): Set<FontWeight> {
    return try {
        val family = Typeface.create(name, Typeface.NORMAL)
        if (family == Typeface.DEFAULT) return emptySet()

        val paint = Paint()
        candidates.filterTo(mutableSetOf()) { weight ->
            paint.typeface = Typeface.create(family, weight.weight, false)
            val glyphs = TextRunShaper.shapeTextRun("A", 0, 1, 0, 1, 0f, 0f, false, paint)
            if (glyphs.glyphCount() == 0) return@filterTo false
            if (Build.VERSION.SDK_INT >= 35) {
                // Only upright role faces are probed. Synthetic styling cannot supply an exact face.
                if (glyphs.getFakeBold(0) || glyphs.getFakeItalic(0)) return@filterTo false
                val override = glyphs.getWeightOverride(0)
                if (override != PositionedGlyphs.NO_OVERRIDE) return@filterTo override == weight.weight.toFloat()
            }
            val font = glyphs.getFont(0)
            val axis = font.axes?.firstOrNull { it.tag == "wght" }
            (axis?.styleValue ?: font.style.weight.toFloat()) == weight.weight.toFloat()
        }
    } catch (_: RuntimeException) {
        // Treat a broken device font registration like a missing family.
        emptySet()
    }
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
        preferExpressiveFonts = true,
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
 * Fixed semantic colors for the two network classes shown by Data Usage. They deliberately do not
 * follow the wallpaper palette: blue must always mean unmetered and orange must always mean metered
 * for the chart, legend and share bars to stay unambiguous. The surrounding surfaces and controls
 * still use the dynamic Material 3 scheme.
 */
internal data class TrafficColors(
    val unmetered: Color,
    val unmeteredContainer: Color,
    val onUnmeteredContainer: Color,
    val metered: Color,
    val meteredContainer: Color,
    val onMeteredContainer: Color,
)

private val LightTrafficColors = TrafficColors(
    unmetered = Color(0xFF0061A4),
    unmeteredContainer = Color(0xFFD3E3FD),
    onUnmeteredContainer = Color(0xFF001D36),
    metered = Color(0xFFC05A00),
    meteredContainer = Color(0xFFFFDCC0),
    onMeteredContainer = Color(0xFF2E1500),
)

private val DarkTrafficColors = TrafficColors(
    unmetered = Color(0xFF9ECAFF),
    unmeteredContainer = Color(0xFF00497D),
    onUnmeteredContainer = Color(0xFFD3E3FD),
    metered = Color(0xFFFFB870),
    meteredContainer = Color(0xFF5E3A00),
    onMeteredContainer = Color(0xFFFFDCC0),
)

/** The blue/orange traffic colors for the current light or dark appearance. */
@Composable
internal fun pinnaceTrafficColors(): TrafficColors =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        DarkTrafficColors
    } else {
        LightTrafficColors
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
