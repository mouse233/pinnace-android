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
        var resolvedHeadline: Typeface? = null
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
                resolvedHeadline = resolver.resolve(
                    fontFamily = typography.headlineSmall.fontFamily,
                    fontWeight = FontWeight.Normal,
                    fontStyle = FontStyle.Normal,
                    fontSynthesis = FontSynthesis.All,
                ).value as Typeface
            }
        }

        compose.waitForIdle()

        val expectedBody = expectedDeviceTypeface(configuredBody, weight = 400)
        val expectedBodyMedium = expectedDeviceTypeface(configuredBody, weight = 500)
        val expectedHeadline = expectedDeviceTypeface(configuredHeadline ?: configuredBody, weight = 400)

        assertEquals(expectedBody, resolvedBody)
        assertEquals(expectedBodyMedium, resolvedBodyMedium)
        assertEquals(expectedHeadline, resolvedHeadline)

        if (!configuredBody.isNullOrBlank() && !configuredBody.equals("sans-serif", ignoreCase = true)) {
            val base = Typeface.create(configuredBody, Typeface.NORMAL)
            if (base != Typeface.DEFAULT) {
                assertNotEquals(Typeface.DEFAULT, resolvedBody)
            }
        }
    }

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
        val base = if (familyName != null) Typeface.create(familyName, Typeface.NORMAL) else Typeface.DEFAULT
        return Typeface.create(base, weight, false)
    }
}
