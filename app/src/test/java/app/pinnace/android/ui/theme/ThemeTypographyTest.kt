package app.pinnace.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ThemeTypographyTest {

    private fun Typography.headlineStyles(): List<TextStyle> = listOf(
        displayLarge,
        displayMedium,
        displaySmall,
        headlineLarge,
        headlineMedium,
        headlineSmall,
        titleLarge,
        displayLargeEmphasized,
        displayMediumEmphasized,
        displaySmallEmphasized,
        headlineLargeEmphasized,
        headlineMediumEmphasized,
        headlineSmallEmphasized,
        titleLargeEmphasized,
    )

    private fun Typography.bodyAndLabelStyles(): List<TextStyle> = listOf(
        titleMedium,
        titleSmall,
        bodyLarge,
        bodyMedium,
        bodySmall,
        labelLarge,
        labelMedium,
        labelSmall,
        titleMediumEmphasized,
        titleSmallEmphasized,
        bodyLargeEmphasized,
        bodyMediumEmphasized,
        bodySmallEmphasized,
        labelLargeEmphasized,
        labelMediumEmphasized,
        labelSmallEmphasized,
    )

    private fun Typography.allStyles(): List<TextStyle> = headlineStyles() + bodyAndLabelStyles()

    private fun assertFirstFont(
        style: TextStyle,
        weight: FontWeight,
        familyName: String,
        fontStyle: FontStyle = FontStyle.Normal,
    ) {
        val family = style.fontFamily as FontListFontFamily
        val matching = family.fonts.first { it.weight == weight && it.style == fontStyle }
        assertEquals(familyName, Font(DeviceFontFamilyName(familyName), weight, fontStyle), matching)
    }

    @Test
    fun `app typography falls back to platform default font family across all roles`() {
        PinnaceTypography.allStyles().forEach { style ->
            assertEquals(FontFamily.Default, style.fontFamily)
        }
    }

    @Test
    fun `blank or sans-serif system font names fall back to platform default`() {
        listOf(null, "", "   ", "sans-serif", "SANS-SERIF").forEach { name ->
            assertEquals(FontFamily.Default, deviceFontFamilyOrDefault(name))
        }
        createPinnaceTypography(
            bodyFontFamilyName = "sans-serif",
            headlineFontFamilyName = "",
        ).allStyles().forEach { style ->
            assertEquals(FontFamily.Default, style.fontFamily)
        }
    }

    @Test
    fun `custom headline and body system fonts map to headline and body typography roles`() {
        val typography = createPinnaceTypography(
            bodyFontFamilyName = "google-sans-text",
            headlineFontFamilyName = "google-sans",
        )
        val expectedBody = deviceFontFamilyOrDefault("google-sans-text")
        val expectedHeadline = deviceFontFamilyOrDefault("google-sans")

        assertNotEquals(FontFamily.Default, expectedBody)
        assertNotEquals(FontFamily.Default, expectedHeadline)
        assertNotEquals(expectedBody, expectedHeadline)

        typography.headlineStyles().forEach { style ->
            assertEquals(expectedHeadline, style.fontFamily)
        }
        typography.bodyAndLabelStyles().forEach { style ->
            assertEquals(expectedBody, style.fontFamily)
        }
    }

    @Test
    fun `headline roles inherit body system font when headline font name is absent`() {
        val typography = createPinnaceTypography(
            bodyFontFamilyName = "google-sans-text",
            headlineFontFamilyName = null,
        )
        val expectedBody = deviceFontFamilyOrDefault("google-sans-text")

        typography.allStyles().forEach { style ->
            assertEquals(expectedBody, style.fontFamily)
        }
    }

    @Test
    fun `all thirty roles match the installed Material defaults and keep their metrics`() {
        // The no-argument overload inherits regular roles for emphasized styles.
        val base = Typography(fontFamily = FontFamily.Default)
        val expressive = createPinnaceTypography(preferExpressiveFonts = true) { _, weights -> weights.toSet() }
        val expected = listOf(
            400, 400, 400, 400, 400, 400, 400,
            500, 500, 500, 500, 500, 500, 500,
            500, 500, 400, 400, 400, 500, 500, 500,
            700, 700, 500, 500, 500, 700, 700, 700,
        )
        val roles = listOf(
            "display-large", "display-medium", "display-small",
            "headline-large", "headline-medium", "headline-small", "title-large",
        )
        val plain = listOf(
            "title-medium", "title-small", "body-large", "body-medium", "body-small",
            "label-large", "label-medium", "label-small",
        )
        val names = roles + roles.map { "$it-emphasized" } + plain + plain.map { "$it-emphasized" }
        val defaults = base.allStyles()
        assertEquals(expected, defaults.map { it.fontWeight?.weight })
        expressive.allStyles().forEachIndexed { index, style ->
            val name = names[index]
            val weight = FontWeight(expected[index])
            assertEquals(name, weight, style.fontWeight)
            assertFirstFont(style, weight, "variable-$name")
            val tracking = when (name) {
                "body-small", "label-medium", "label-small", "label-medium-emphasized", "label-small-emphasized" -> 0.1.sp
                else -> 0.sp
            }
            assertEquals(name, defaults[index].copy(fontFamily = style.fontFamily, letterSpacing = tracking), style)
        }
    }

    @Test
    fun `weight overrides use only supported upright role faces and keep exact fallback candidates`() {
        val t = createPinnaceTypography(preferExpressiveFonts = true) { name, weights ->
            when (name) {
                "variable-title-small-emphasized" -> setOf(FontWeight.SemiBold, FontWeight.Black)
                "variable-body-large" -> setOf(FontWeight.Normal)
                else -> weights.toSet()
            }
        }
        assertFirstFont(t.titleSmallEmphasized, FontWeight.Bold, "google-sans-flex")
        assertFirstFont(t.titleSmallEmphasized, FontWeight.SemiBold, "variable-title-small-emphasized")
        assertFirstFont(t.bodyLarge, FontWeight.Bold, "google-sans-flex")
        assertFirstFont(t.bodyMedium, FontWeight.Medium, "variable-body-medium")
        assertFirstFont(t.bodyMedium, FontWeight.Bold, "variable-body-medium")
        assertFirstFont(t.headlineSmall, FontWeight.SemiBold, "variable-headline-small")
        assertFirstFont(t.titleLarge, FontWeight.SemiBold, "variable-title-large")
        assertFirstFont(t.titleMedium, FontWeight.SemiBold, "variable-title-medium")
        assertFirstFont(t.titleMedium, FontWeight.Bold, "variable-title-medium")
        assertFirstFont(t.titleSmall, FontWeight.Normal, "variable-title-small")
        assertFirstFont(t.titleSmall, FontWeight.Bold, "variable-title-small")
        assertFirstFont(t.labelLarge, FontWeight.SemiBold, "variable-label-large")
        assertFirstFont(t.labelLarge, FontWeight.Bold, "variable-label-large")
        assertFirstFont(t.labelSmall, FontWeight.SemiBold, "google-sans-flex")
        assertFirstFont(t.bodyMedium, FontWeight.Bold, "google-sans-flex", FontStyle.Italic)
    }

    @Test
    fun `a partial role without flex keeps exact fallback for unsupported overrides`() {
        val t = createPinnaceTypography(preferExpressiveFonts = true) { name, _ ->
            if (name == "variable-body-medium") setOf(FontWeight.Normal) else emptySet()
        }
        assertFirstFont(t.bodyMedium, FontWeight.Normal, "variable-body-medium")
        assertFirstFont(t.bodyMedium, FontWeight.Medium, "sans-serif")
        assertFirstFont(t.bodyMedium, FontWeight.Bold, "sans-serif")
        assertEquals(FontFamily.Default, t.titleSmall.fontFamily)
    }

    @Test
    fun `expressive device fonts map role variable families and flex fallback`() {
        val typography = createPinnaceTypography(
            bodyFontFamilyName = "google-sans-text",
            headlineFontFamilyName = "google-sans",
            preferExpressiveFonts = true,
            supportedWeights = { _, weights -> weights.toSet() },
        )

        assertFirstFont(typography.bodyLarge, FontWeight.Light, "google-sans-flex")
        assertFirstFont(typography.bodyLarge, FontWeight.Normal, "google-sans-flex", FontStyle.Italic)
        assertFirstFont(typography.titleMediumEmphasized, FontWeight.SemiBold, "variable-title-medium-emphasized")
        assertFirstFont(typography.titleMediumEmphasized, FontWeight.Black, "variable-title-medium-emphasized")
        assertEquals(0.sp, typography.bodyLarge.letterSpacing)
        assertEquals(0.sp, typography.bodyMedium.letterSpacing)
        assertEquals(0.sp, typography.titleMedium.letterSpacing)
        assertEquals(0.sp, typography.labelLarge.letterSpacing)
        assertEquals(0.1.sp, typography.bodySmall.letterSpacing)
        assertEquals(0.1.sp, typography.labelMedium.letterSpacing)
        assertEquals(0.1.sp, typography.labelSmall.letterSpacing)
    }

    @Test
    fun `expressive probing falls back to flex only or config fonts when variable families are missing`() {
        val flexOnly = createPinnaceTypography(
            bodyFontFamilyName = "google-sans-text",
            headlineFontFamilyName = "google-sans",
            preferExpressiveFonts = true,
            supportedWeights = { name, weights -> if (name == "google-sans-flex") weights.toSet() else emptySet() },
        )
        assertFirstFont(flexOnly.bodyLarge, FontWeight.Normal, "google-sans-flex")

        val configOnly = createPinnaceTypography(
            bodyFontFamilyName = "google-sans-text",
            headlineFontFamilyName = "google-sans",
            preferExpressiveFonts = true,
            supportedWeights = { _, _ -> emptySet() },
        )
        assertEquals(deviceFontFamilyOrDefault("google-sans-text"), configOnly.bodyLarge.fontFamily)
        assertEquals(deviceFontFamilyOrDefault("google-sans"), configOnly.headlineSmall.fontFamily)
        assertEquals(0.5.sp, configOnly.bodyLarge.letterSpacing)
        assertEquals(0.25.sp, configOnly.bodyMedium.letterSpacing)
        assertEquals(0.15.sp, configOnly.titleMedium.letterSpacing)
    }

    @Test
    fun `non google sans system overlay is not overridden by expressive fonts`() {
        val customOverlay = createPinnaceTypography(
            bodyFontFamilyName = "source-sans-pro",
            headlineFontFamilyName = "serif",
            preferExpressiveFonts = true,
            supportedWeights = { _, _ -> error("OEM overlay should skip probing") },
        )

        assertEquals(deviceFontFamilyOrDefault("source-sans-pro"), customOverlay.bodyLarge.fontFamily)
        assertEquals(deviceFontFamilyOrDefault("serif"), customOverlay.headlineSmall.fontFamily)
    }
}
