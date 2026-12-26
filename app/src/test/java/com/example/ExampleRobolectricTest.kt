package com.example

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `launch app and navigate all four screens without crashing`() {
        val appName = composeRule.activity.getString(R.string.app_name)
        assertTrue("Expected non-blank app_name", appName.isNotBlank())

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_agent").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_models").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_dashboard").performClick()
        composeRule.waitForIdle()
    }
}
