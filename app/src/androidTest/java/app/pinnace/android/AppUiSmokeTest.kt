package app.pinnace.android

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression test for the real composition root: the activity launches the product UI, the
 * device list renders, and both the add-device and settings destinations open. It does not need a
 * host, so it stays useful when no Mac is reachable.
 */
@RunWith(AndroidJUnit4::class)
class AppUiSmokeTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun allowLocalNetwork() {
        // Add device asks for the local network permission as it opens, and the system's dialog
        // then hides every window of the app from this test. A debug build is its own package, so
        // no earlier answer is remembered for it.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val grant = "pm grant ${instrumentation.targetContext.packageName} " +
            "android.permission.ACCESS_LOCAL_NETWORK"
        ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(grant),
        ).use { it.readBytes() }
    }

    @Test
    fun deviceListOpensAddAndSettings() {
        // Screens are looked up by the app's own wording, so the test also holds on a phone set
        // to another language.
        compose.onNodeWithText(appString(R.string.devices_title)).assertIsDisplayed()

        // The FAB opens the unified Add device page, which scans and keeps the manual form one
        // tap away.
        compose.onNodeWithContentDescription(appString(R.string.add_device)).performClick()
        compose.onNodeWithText(appString(R.string.nearby_devices)).assertIsDisplayed()
        compose.onNodeWithText(appString(R.string.add_manually)).performClick()
        compose.onNodeWithText(appString(R.string.pairing_section)).performScrollTo().assertIsDisplayed()

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText(appString(R.string.nearby_devices)).assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText(appString(R.string.devices_title)).assertIsDisplayed()

        compose.onNodeWithContentDescription(appString(R.string.settings_title)).performClick()
        compose.onNodeWithText(appString(R.string.settings_appearance)).assertIsDisplayed()
        compose.onNodeWithText(appString(R.string.settings_diagnostics)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(appString(R.string.about_third_party_licenses)).performScrollTo().performClick()
        // The notices themselves are the English document's own heading, in every language.
        compose.onNodeWithText("Third-party notices").assertIsDisplayed()
    }
}
