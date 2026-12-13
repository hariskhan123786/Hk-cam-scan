package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("HK CamScan", appName)
    }

    @Test
    fun `main activity progresses through splash onboarding to auth and guest home`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(true, FirebaseApp.getApps(context).isNotEmpty())

        composeTestRule.mainClock.advanceTimeBy(1500L)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("onboarding_skip_button").assertExists().performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            composeTestRule.onAllNodesWithTag("google_sign_in_button").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithTag("google_sign_in_button").assertExists()
        composeTestRule.onNodeWithTag("continue_guest_button").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            composeTestRule.onAllNodesWithTag("home_sign_in_chip").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithTag("home_sign_in_chip").assertExists()
        composeTestRule.onNodeWithTag("home_scan_button").performScrollTo().assertExists()
    }
}
