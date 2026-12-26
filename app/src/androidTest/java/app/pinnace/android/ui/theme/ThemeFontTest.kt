package app.pinnace.android.ui.theme

import android.annotation.SuppressLint
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.PositionedGlyphs
import android.graphics.text.TextRunShaper
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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
        compose.setContent {
            val resources = LocalResources.current
            val body = readSystemFontName(resources, "config_bodyFontFamily")
            val headline = readSystemFontName(resources, "config_headlineFontFamily") ?: body
            val expressive = isGoogleSansOrUnset(body) && isGoogleSansOrUnset(headline)
            PinnaceTheme {
                val resolver = LocalFontFamilyResolver.current
                val t = MaterialTheme.typography
                fun checkRole(role: String, family: FontFamily?, weight: FontWeight, config: String?): Boolean {
                    val candidates = listOf("variable-$role", "google-sans-flex")
                    val selected = if (expressive) candidates.firstOrNull { name ->
                        val base = Typeface.create(name, Typeface.NORMAL)
                        if (base == Typeface.DEFAULT) return@firstOrNull false
                        val run = glyph(Typeface.create(base, weight.weight, false))
                        run.effectiveWeight() == weight.weight.toFloat() && !run.isSynthetic()
                    } else null
                    val expected = expectedDeviceTypeface(selected ?: config, weight.weight)
                    val actual = resolver.resolve(family, weight).value as Typeface
                    assertGlyphs(expected, actual)
                    return selected != null
                }
                val roles = mapOf(
                    "display-large" to t.displayLarge,
                    "display-medium" to t.displayMedium,
                    "display-small" to t.displaySmall,
                    "headline-large" to t.headlineLarge,
                    "headline-medium" to t.headlineMedium,
                    "headline-small" to t.headlineSmall,
                    "title-large" to t.titleLarge,
                    "title-medium" to t.titleMedium,
                    "title-small" to t.titleSmall,
                    "body-large" to t.bodyLarge,
                    "body-medium" to t.bodyMedium,
                    "body-small" to t.bodySmall,
                    "label-large" to t.labelLarge,
                    "label-medium" to t.labelMedium,
                    "label-small" to t.labelSmall,
                    "display-large-emphasized" to t.displayLargeEmphasized,
                    "display-medium-emphasized" to t.displayMediumEmphasized,
                    "display-small-emphasized" to t.displaySmallEmphasized,
                    "headline-large-emphasized" to t.headlineLargeEmphasized,
                    "headline-medium-emphasized" to t.headlineMediumEmphasized,
                    "headline-small-emphasized" to t.headlineSmallEmphasized,
                    "title-large-emphasized" to t.titleLargeEmphasized,
                    "title-medium-emphasized" to t.titleMediumEmphasized,
                    "title-small-emphasized" to t.titleSmallEmphasized,
                    "body-large-emphasized" to t.bodyLargeEmphasized,
                    "body-medium-emphasized" to t.bodyMediumEmphasized,
                    "body-small-emphasized" to t.bodySmallEmphasized,
                    "label-large-emphasized" to t.labelLargeEmphasized,
                    "label-medium-emphasized" to t.labelMediumEmphasized,
                    "label-small-emphasized" to t.labelSmallEmphasized,
                )
                for ((role, style) in roles) {
                    val config = when (role.substringBefore('-')) {
                        "display", "headline" -> headline
                        "title" if role.startsWith("title-large") -> headline
                        else -> body
                    }
                    val active = checkRole(role, style.fontFamily, requireNotNull(style.fontWeight), config)
                    if (active) {
                        val small = role in setOf("body-small", "label-medium", "label-small",
                            "label-medium-emphasized", "label-small-emphasized")
                        assertEquals(role, if (small) 0.1.sp else 0.sp, style.letterSpacing)
                    }
                }
                checkRole("body-medium", t.bodyMedium.fontFamily, FontWeight.Medium, body)
                checkRole("body-medium", t.bodyMedium.fontFamily, FontWeight.Bold, body)
                checkRole("title-medium", t.titleMedium.fontFamily, FontWeight.SemiBold, body)
                checkRole("title-small", t.titleSmall.fontFamily, FontWeight.Normal, body)
                checkRole("headline-small", t.headlineSmall.fontFamily, FontWeight.SemiBold, headline)
                checkRole("title-large", t.titleLarge.fontFamily, FontWeight.SemiBold, headline)
                checkRole("label-large", t.labelLarge.fontFamily, FontWeight.SemiBold, body)
                checkRole("label-large", t.labelLarge.fontFamily, FontWeight.Bold, body)
            }
        }
        compose.waitForIdle()
    }

    private fun glyph(typeface: Typeface, text: String = "A"): PositionedGlyphs {
        val paint = Paint().apply { this.typeface = typeface }
        return TextRunShaper.shapeTextRun(text, 0, 1, 0, 1, 0f, 0f, false, paint)
    }

    // Overlay both drawing coordinates on the registered axes for comparison.
    private fun PositionedGlyphs.effectiveAxes(): Map<String, Float> = buildMap {
        getFont(0).axes?.forEach { put(it.tag, it.styleValue) }
        if (Build.VERSION.SDK_INT >= 35) {
            val weight = getWeightOverride(0)
            val italic = getItalicOverride(0)
            if (weight != PositionedGlyphs.NO_OVERRIDE) put("wght", weight)
            if (italic != PositionedGlyphs.NO_OVERRIDE) put("ital", italic)
        }
    }

    private fun PositionedGlyphs.effectiveWeight(): Float =
        effectiveAxes()["wght"] ?: getFont(0).style.weight.toFloat()

    private fun PositionedGlyphs.isSynthetic(): Boolean =
        Build.VERSION.SDK_INT >= 35 && (getFakeBold(0) || getFakeItalic(0))

    private fun assertGlyphs(expected: Typeface, actual: Typeface) {
        for (text in listOf("A", "中")) {
            val reference = glyph(expected, text)
            val resolved = glyph(actual, text)
            val expectedFont = reference.getFont(0)
            val actualFont = resolved.getFont(0)
            assertEquals(text, expectedFont.file, actualFont.file)
            assertEquals(text, expectedFont.ttcIndex, actualFont.ttcIndex)
            assertEquals(text, expectedFont.style, actualFont.style)
            assertEquals(text, reference.effectiveAxes(), resolved.effectiveAxes())
            assertEquals(text, reference.effectiveWeight(), resolved.effectiveWeight(), 0f)
            if (Build.VERSION.SDK_INT >= 35) {
                assertEquals(text, reference.getWeightOverride(0), resolved.getWeightOverride(0), 0f)
                assertEquals(text, reference.getItalicOverride(0), resolved.getItalicOverride(0), 0f)
                assertEquals(text, reference.getFakeBold(0), resolved.getFakeBold(0))
                assertEquals(text, reference.getFakeItalic(0), resolved.getFakeItalic(0))
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 35)
    fun drawTimeWeightOverridesTheRegisteredFaceStyle() {
        // Exercise the platform's variable family, including an unmodified default instance.
        assumeTrue(isAvailable("roboto-flex"))
        val medium = glyph(expectedDeviceTypeface("roboto-flex", 500))
        assumeTrue(medium.getWeightOverride(0) != PositionedGlyphs.NO_OVERRIDE)
        assertEquals(500f, medium.getWeightOverride(0), 0f)
        assertFalse(medium.getFakeBold(0))
        assertFalse(medium.getFakeItalic(0))
        assertEquals(500f, medium.effectiveWeight(), 0f)
        assertEquals(400f, glyph(expectedDeviceTypeface("roboto-flex", 400)).effectiveWeight(), 0f)
        val requests = setOf(FontWeight.Normal, FontWeight.Medium)
        assertEquals(requests, deviceFontWeights("roboto-flex", requests))
    }

    @Test
    @SdkSuppress(minSdkVersion = 35)
    fun syntheticBoldDoesNotCountAsAnExactWeight() {
        assumeTrue(isAvailable("source-sans-pro"))
        val heavy = glyph(expectedDeviceTypeface("source-sans-pro", 900))
        assumeTrue(heavy.getFakeBold(0))
        assertTrue(deviceFontWeights("source-sans-pro", setOf(FontWeight.Black)).isEmpty())
    }

    @Test
    fun staticRoleFallsThroughToVariableFamilyOnlyForMissingWeights() {
        // Use two distinct system families as stand-ins on images without Pixel overlays.
        val requests = setOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
        val role = deviceFontWeights("source-sans-pro", requests)
        val flex = deviceFontWeights("roboto-flex", requests)
        assumeTrue(isAvailable("source-sans-pro") && isAvailable("roboto-flex"))
        assertEquals(requests - FontWeight.Medium, role)
        assertEquals(requests, flex)
        val family = buildRoleFontFamily("source-sans-pro", role, flex, null, "roboto-flex")
        val roleOnly = buildRoleFontFamily("source-sans-pro", role, emptySet(), null)
        val flexOnly = buildRoleFontFamily("absent-role", emptySet(), flex, null, "roboto-flex")
        compose.setContent {
            val resolver = LocalFontFamilyResolver.current
            for (weight in requests) {
                val actual = resolver.resolve(family, weight).value as Typeface
                val expected = if (weight == FontWeight.Medium) "roboto-flex" else "source-sans-pro"
                assertGlyphs(expectedDeviceTypeface(expected, weight.weight), actual)
                assertEquals(weight.weight.toFloat(), glyph(actual).effectiveWeight(), 0f)
                val flexFace = resolver.resolve(flexOnly, weight).value as Typeface
                assertGlyphs(expectedDeviceTypeface("roboto-flex", weight.weight), flexFace)
            }
            val fallback = resolver.resolve(roleOnly, FontWeight.Medium).value as Typeface
            assertGlyphs(expectedDeviceTypeface(null, 500), fallback)
        }
        compose.waitForIdle()
    }

    @Test
    fun customOverlayAndMissingFamiliesResolveThroughCompose() {
        val oem = createPinnaceTypography("serif", "monospace", preferExpressiveFonts = true) { _, _ ->
            error("Unexpected expressive lookup")
        }
        val missing = createPinnaceTypography(preferExpressiveFonts = true) { _, _ -> emptySet() }
        assertTrue(deviceFontWeights("pinnace-unknown-font", setOf(FontWeight.Bold)).isEmpty())
        compose.setContent {
            val resolver = LocalFontFamilyResolver.current
            assertGlyphs(expectedDeviceTypeface("serif", 700), resolver.resolve(oem.bodyMedium.fontFamily, FontWeight.Bold).value as Typeface)
            assertGlyphs(expectedDeviceTypeface("monospace", 600), resolver.resolve(oem.titleLarge.fontFamily, FontWeight.SemiBold).value as Typeface)
            assertGlyphs(expectedDeviceTypeface(null, 700), resolver.resolve(missing.labelLargeEmphasized.fontFamily, FontWeight.Bold).value as Typeface)
        }
        compose.waitForIdle()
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
