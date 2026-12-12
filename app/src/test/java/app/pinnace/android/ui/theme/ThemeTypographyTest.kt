package app.pinnace.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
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
}
