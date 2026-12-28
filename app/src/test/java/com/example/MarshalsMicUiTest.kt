package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import com.example.audio.AudioRouteController
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class MarshalsMicUiTest {

    @Before
    fun setUp() {
        AudioRouteController.resetInstanceForTesting()
    }

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `route screen renders core mic controls`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("refresh_devices_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("route_list").performScrollToKey("meter_strip")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("toggle_monitor_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toggle_mute_button").assertIsDisplayed()
    }

    @Test
    fun `rules screen renders safe cellular toggle, fallback, battery, and diagnostics`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_list").performScrollToKey("system_section")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("switch_only_when_earphones").assertIsDisplayed()
        composeTestRule.onNodeWithTag("switch_experimental_cellular").assertExists()
        composeTestRule.onNodeWithTag("fallback_speaker_first").assertExists()
        composeTestRule.onNodeWithTag("fallback_earpiece_first").assertExists()
        composeTestRule.onNodeWithTag("switch_recording_alert").assertExists()

        composeTestRule.onNodeWithTag("settings_list").performScrollToKey("battery_section")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("battery_optimization_card").assertIsDisplayed()

        composeTestRule.onNodeWithTag("settings_list").performScrollToKey("diagnostics_section")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_diagnostics_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("run_self_test_button").assertExists()
    }

    @Test
    fun `refresh diagnostics and run self-test display results and live event log`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_list").performScrollToKey("diagnostics_section")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("refresh_diagnostics_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("run_self_test_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("self_test_result_card").assertExists()
        composeTestRule.onNodeWithTag("diagnostics_event_log").assertExists()
    }

    @Test
    fun `navigating across all 3 tabs works without crashes`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_test").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_route").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("refresh_devices_button").assertIsDisplayed()
    }
}
