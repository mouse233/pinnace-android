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
        compose.onNodeWithText("Devices").assertIsDisplayed()

        // The FAB opens the unified Add device page, which scans and keeps the manual form one
        // tap away.
        compose.onNodeWithContentDescription("Add device").performClick()
        compose.onNodeWithText("Nearby devices").assertIsDisplayed()
        compose.onNodeWithText("Add manually").performClick()
        compose.onNodeWithText("Pairing").performScrollTo().assertIsDisplayed()

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Nearby devices").assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Devices").assertIsDisplayed()

        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Appearance").assertIsDisplayed()
        compose.onNodeWithText("Diagnostics").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Third-party licenses").performScrollTo().performClick()
        compose.onNodeWithText("Third-party notices").assertIsDisplayed()
    }
}
