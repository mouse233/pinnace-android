package app.pinnace.android.ui.theme

import androidx.compose.ui.text.font.FontFamily
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeTypographyTest {

    @Test
    fun `app typography uses platform default font family across all roles`() {
        val styles = listOf(
            PinnaceTypography.displayLarge,
            PinnaceTypography.displayMedium,
            PinnaceTypography.displaySmall,
            PinnaceTypography.headlineLarge,
            PinnaceTypography.headlineMedium,
            PinnaceTypography.headlineSmall,
            PinnaceTypography.titleLarge,
            PinnaceTypography.titleMedium,
            PinnaceTypography.titleSmall,
            PinnaceTypography.bodyLarge,
            PinnaceTypography.bodyMedium,
            PinnaceTypography.bodySmall,
            PinnaceTypography.labelLarge,
            PinnaceTypography.labelMedium,
            PinnaceTypography.labelSmall,
            PinnaceTypography.displayLargeEmphasized,
            PinnaceTypography.displayMediumEmphasized,
            PinnaceTypography.displaySmallEmphasized,
            PinnaceTypography.headlineLargeEmphasized,
            PinnaceTypography.headlineMediumEmphasized,
            PinnaceTypography.headlineSmallEmphasized,
            PinnaceTypography.titleLargeEmphasized,
            PinnaceTypography.titleMediumEmphasized,
            PinnaceTypography.titleSmallEmphasized,
            PinnaceTypography.bodyLargeEmphasized,
            PinnaceTypography.bodyMediumEmphasized,
            PinnaceTypography.bodySmallEmphasized,
            PinnaceTypography.labelLargeEmphasized,
            PinnaceTypography.labelMediumEmphasized,
            PinnaceTypography.labelSmallEmphasized,
        )

        styles.forEach { style ->
            assertEquals(FontFamily.Default, style.fontFamily)
        }
    }
}
