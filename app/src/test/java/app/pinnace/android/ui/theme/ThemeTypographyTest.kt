package app.pinnace.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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

    private fun firstFontFamilyDescriptorName(
        style: TextStyle,
        weight: FontWeight,
        fontStyle: FontStyle = FontStyle.Normal,
    ): String {
        val listFamily = style.fontFamily as FontListFontFamily
        val matching = listFamily.fonts.first {
            it.weight == weight && it.style == fontStyle
        }
        return matching.toString()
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
    fun `expressive device fonts map role variable families and flex fallback`() {
        val typography = createPinnaceTypography(
            bodyFontFamilyName = "google-sans-text",
            headlineFontFamilyName = "google-sans",
            preferExpressiveFonts = true,
            isFontFamilyAvailable = { true },
        )

        assertTrue(
            firstFontFamilyDescriptorName(typography.bodyLarge, FontWeight.Normal)
                .contains("variable-body-large"),
        )
        assertTrue(
            firstFontFamilyDescriptorName(typography.bodyLarge, FontWeight.Medium)
                .contains("google-sans-flex"),
        )
        assertTrue(
            firstFontFamilyDescriptorName(typography.bodyLarge, FontWeight.Normal, FontStyle.Italic)
                .contains("google-sans-flex"),
        )
        assertTrue(
            firstFontFamilyDescriptorName(typography.titleMedium, FontWeight.Medium)
                .contains("variable-title-medium"),
        )
        assertTrue(
            firstFontFamilyDescriptorName(typography.headlineSmall, FontWeight.Normal)
                .contains("variable-headline-small"),
        )
        assertTrue(
            firstFontFamilyDescriptorName(typography.titleMediumEmphasized, FontWeight.SemiBold)
                .contains("variable-title-medium-emphasized"),
        )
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
            isFontFamilyAvailable = { it == "google-sans-flex" },
        )
        assertTrue(
            firstFontFamilyDescriptorName(flexOnly.bodyLarge, FontWeight.Normal)
                .contains("google-sans-flex"),
        )

        val configOnly = createPinnaceTypography(
            bodyFontFamilyName = "google-sans-text",
            headlineFontFamilyName = "google-sans",
            preferExpressiveFonts = true,
            isFontFamilyAvailable = { false },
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
            isFontFamilyAvailable = { true },
        )

        assertEquals(deviceFontFamilyOrDefault("source-sans-pro"), customOverlay.bodyLarge.fontFamily)
        assertEquals(deviceFontFamilyOrDefault("serif"), customOverlay.headlineSmall.fontFamily)
    }
}
