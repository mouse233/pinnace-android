package app.pinnace.android.ui.theme

import android.annotation.SuppressLint
import android.graphics.Typeface
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemeFontTest {

    @get:Rule
    val compose = createComposeRule()

    @SuppressLint("DiscouragedApi")
    @Test
    fun pinnaceThemeResolvesConfiguredSystemFontFamilies() {
        var resolvedBody: Typeface? = null
        var resolvedBodyMedium: Typeface? = null
        var resolvedTitleMedium: Typeface? = null
        var resolvedHeadline: Typeface? = null
        var resolvedEmphasized: Typeface? = null
        var bodyLargeTracking: TextUnit? = null
        var titleMediumTracking: TextUnit? = null
        var bodySmallTracking: TextUnit? = null
        var configuredBody: String? = null
        var configuredHeadline: String? = null

        compose.setContent {
            val resources = LocalResources.current
            configuredBody = readSystemFontName(resources, "config_bodyFontFamily")
            configuredHeadline = readSystemFontName(resources, "config_headlineFontFamily")

            PinnaceTheme {
                val resolver = LocalFontFamilyResolver.current
                val typography = MaterialTheme.typography
                resolvedBody = resolver.resolve(
                    fontFamily = typography.bodyLarge.fontFamily,
                    fontWeight = FontWeight.Normal,
                    fontStyle = FontStyle.Normal,
                    fontSynthesis = FontSynthesis.All,
                ).value as Typeface
                resolvedBodyMedium = resolver.resolve(
                    fontFamily = typography.bodyLarge.fontFamily,
                    fontWeight = FontWeight.Medium,
                    fontStyle = FontStyle.Normal,
                    fontSynthesis = FontSynthesis.All,
                ).value as Typeface
                resolvedTitleMedium = resolver.resolve(
                    fontFamily = typography.titleMedium.fontFamily,
                    fontWeight = FontWeight.Medium,
                    fontStyle = FontStyle.Normal,
                    fontSynthesis = FontSynthesis.All,
                ).value as Typeface
                resolvedHeadline = resolver.resolve(
                    fontFamily = typography.headlineSmall.fontFamily,
                    fontWeight = FontWeight.Normal,
                    fontStyle = FontStyle.Normal,
                    fontSynthesis = FontSynthesis.All,
                ).value as Typeface
                resolvedEmphasized = resolver.resolve(
                    fontFamily = typography.bodyLargeEmphasized.fontFamily,
                    fontWeight = FontWeight.Medium,
                    fontStyle = FontStyle.Normal,
                    fontSynthesis = FontSynthesis.All,
                ).value as Typeface
                bodyLargeTracking = typography.bodyLarge.letterSpacing
                titleMediumTracking = typography.titleMedium.letterSpacing
                bodySmallTracking = typography.bodySmall.letterSpacing
            }
        }

        compose.waitForIdle()

        val allowsExpressive = isGoogleSansOrUnset(configuredBody) && isGoogleSansOrUnset(configuredHeadline)
        val flexAvailable = allowsExpressive && isAvailable("google-sans-flex")
        val bodyTarget = when {
            allowsExpressive && isAvailable("variable-body-large") -> "variable-body-large"
            flexAvailable -> "google-sans-flex"
            else -> configuredBody
        }
        val bodyMediumTarget = when {
            flexAvailable -> "google-sans-flex"
            else -> configuredBody
        }
        val titleMediumTarget = when {
            allowsExpressive && isAvailable("variable-title-medium") -> "variable-title-medium"
            flexAvailable -> "google-sans-flex"
            else -> configuredBody
        }
        val headlineTarget = when {
            allowsExpressive && isAvailable("variable-headline-small") -> "variable-headline-small"
            flexAvailable -> "google-sans-flex"
            else -> configuredHeadline ?: configuredBody
        }
        val emphasizedTarget = when {
            allowsExpressive && isAvailable("variable-body-large-emphasized") -> "variable-body-large-emphasized"
            flexAvailable -> "google-sans-flex"
            else -> configuredBody
        }

        assertEquals(expectedDeviceTypeface(bodyTarget, weight = 400), resolvedBody)
        assertEquals(expectedDeviceTypeface(bodyMediumTarget, weight = 500), resolvedBodyMedium)
        assertEquals(expectedDeviceTypeface(titleMediumTarget, weight = 500), resolvedTitleMedium)
        assertEquals(expectedDeviceTypeface(headlineTarget, weight = 400), resolvedHeadline)
        assertEquals(expectedDeviceTypeface(emphasizedTarget, weight = 500), resolvedEmphasized)

        if (bodyTarget != null && isAvailable(bodyTarget)) {
            assertNotEquals(Typeface.DEFAULT, resolvedBody)
        }
        if (allowsExpressive && (flexAvailable || isAvailable("variable-body-large"))) {
            assertEquals(0.sp, bodyLargeTracking)
            assertEquals(0.sp, titleMediumTracking)
            assertEquals(0.1.sp, bodySmallTracking)
        }
    }

    private fun isGoogleSansOrUnset(familyName: String?): Boolean =
        familyName == null || familyName.startsWith("google-sans", ignoreCase = true)

    private fun isAvailable(familyName: String): Boolean =
        Typeface.create(familyName, Typeface.NORMAL) != Typeface.DEFAULT

    @Test
    fun unknownDeviceFontFamilyFallsBackToDefaultTypeface() {
        var fallbackTypeface: Typeface? = null

        compose.setContent {
            val resolver = LocalFontFamilyResolver.current
            val fallbackFamily = deviceFontFamilyOrDefault("non-existent-pinnace-test-font")
            fallbackTypeface = resolver.resolve(
                fontFamily = fallbackFamily,
                fontWeight = FontWeight.Normal,
                fontStyle = FontStyle.Normal,
                fontSynthesis = FontSynthesis.All,
            ).value as Typeface
        }

        compose.waitForIdle()
        assertEquals(Typeface.DEFAULT, fallbackTypeface)
    }

    @SuppressLint("DiscouragedApi")
    private fun readSystemFontName(resources: android.content.res.Resources, key: String): String? {
        val id = resources.getIdentifier(key, "string", "android")
        if (id == 0) return null
        return resources.getString(id).trim().takeIf {
            it.isNotEmpty() && !it.equals("sans-serif", ignoreCase = true)
        }
    }

    private fun expectedDeviceTypeface(familyName: String?, weight: Int): Typeface {
        val availableName = familyName?.takeIf(::isAvailable)
        if (availableName == null && weight == 400) return Typeface.DEFAULT
        val base = if (availableName != null) Typeface.create(availableName, Typeface.NORMAL) else Typeface.DEFAULT
        return Typeface.create(base, weight, false)
    }
}
