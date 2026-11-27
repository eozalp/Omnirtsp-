package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.example.i18n.AppLocaleManager
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun resetLocale() {
        AppLocaleManager.setLanguage(composeTestRule.activity, AppLocaleManager.LANG_ENGLISH)
        com.example.service.FloatingOverlayStateHolder.setGlobalMuted(composeTestRule.activity, false)
        com.example.node.CameraNodeRuntime.getInstance(composeTestRule.activity).updateConfig {
            it.copy(role = com.example.node.DeviceNodeRole.MASTER_NVR)
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun mainActivity_launchesWithoutActivityResultRegistryCrash_andSwitchesLanguageLive() {
        composeTestRule.waitForIdle()

        // Verify LiveMultiCamScreen mounted (with rememberLauncherForActivityResult) cleanly
        composeTestRule.onNodeWithTag("live_multicam_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("quick_language_toggle_btn").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Find Network Cameras").assertIsDisplayed()

        // Toggle live to Turkish via quick badge
        composeTestRule.onNodeWithTag("quick_language_toggle_btn").performClick()
        composeTestRule.waitForIdle()

        // Turkish navigation item and live screen content should both update immediately without restarting
        composeTestRule.onNodeWithText("Canlı").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Ağdaki Kameraları Bul").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_multicam_screen").assertIsDisplayed()

        // Toggle back to English
        composeTestRule.onNodeWithTag("quick_language_toggle_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Live").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Find Network Cameras").assertIsDisplayed()

        // Toggle global mute from live header and verify shared FloatingOverlayStateHolder stays muted
        composeTestRule.onNodeWithTag("global_mute_toggle_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("global_mute_toggle_btn").performClick()
        composeTestRule.waitForIdle()
        org.junit.Assert.assertTrue(com.example.service.FloatingOverlayStateHolder.isGlobalMuted.value)
        composeTestRule.onNodeWithText("Muted").assertIsDisplayed()

        // Unmute and verify state flips back cleanly
        composeTestRule.onNodeWithTag("global_mute_toggle_btn").performClick()
        composeTestRule.waitForIdle()
        org.junit.Assert.assertFalse(com.example.service.FloatingOverlayStateHolder.isGlobalMuted.value)
        composeTestRule.onNodeWithText("Sound").assertIsDisplayed()

        // Complete app exit button opens confirmation dialog and can be cancelled safely
        composeTestRule.onNodeWithTag("exit_app_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("exit_app_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("exit_app_confirm_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_exit_app_btn").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cancel").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun mainActivity_addingSecondCamera_mountsBothCardsWithoutCrash() {
        composeTestRule.waitForIdle()

        // Add first camera
        composeTestRule.onNodeWithTag("add_camera_fab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("camera_settings_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("cam_name_input").performTextReplacement("CamOne")
        composeTestRule.onNodeWithTag("cam_rtsp_url_input").performTextInput("rtsp://192.168.1.50:554/stream1")
        composeTestRule.onNodeWithTag("save_camera_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // Add second camera
        composeTestRule.onNodeWithTag("add_camera_fab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("camera_settings_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("cam_name_input").performTextReplacement("CamTwo")
        composeTestRule.onNodeWithTag("cam_rtsp_url_input").performTextInput("rtsp://192.168.1.51:554/stream1")
        composeTestRule.onNodeWithTag("save_camera_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("camera_matrix_grid").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("CamOne").onFirst().assertIsDisplayed()
        composeTestRule.onAllNodesWithText("CamTwo").onFirst().assertIsDisplayed()
        composeTestRule.onAllNodesWithText("2 Cams", substring = true).onFirst().assertIsDisplayed()
    }

    @Test
    fun liveControlCenterSheet_andClassifiedStorageTabs_workCleanly() {
        composeTestRule.waitForIdle()

        // Open classified Live Control Center sheet via quick action chip
        composeTestRule.onNodeWithTag("live_quick_actions_row").performScrollToKey("control_center")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_control_center_btn").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("live_control_center_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toggle_details_btn").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("tv_mode_toggle").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("over_apps_overlay_btn").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("float_all_btn").performScrollTo().assertIsDisplayed()

        // Toggle details inside Control Center sheet and then close sheet cleanly
        composeTestRule.onNodeWithTag("toggle_details_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Close").performClick()
        composeTestRule.waitForIdle()

        // Navigate through all redesigned tabs
        composeTestRule.onNodeWithTag("bottom_nav_alerts").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("motion_alerts_screen").assertIsDisplayed()

        composeTestRule.onNodeWithTag("bottom_nav_schedules").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("schedule_screen").assertIsDisplayed()

        composeTestRule.onNodeWithTag("bottom_nav_recordings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("recordings_screen").assertIsDisplayed()

        // Navigate to Storage & verify 3 classified menu tabs
        composeTestRule.onNodeWithTag("bottom_nav_cloud").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cloud_storage_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("storage_tab_hub").assertIsDisplayed()
        composeTestRule.onNodeWithTag("storage_tab_local").assertIsDisplayed()
        composeTestRule.onNodeWithTag("storage_tab_system").assertIsDisplayed()

        // Switch to Local & Rules tab
        composeTestRule.onNodeWithTag("storage_tab_local").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("local_storage_options_card").assertIsDisplayed()

        // Switch to Cloud & System tab
        composeTestRule.onNodeWithTag("storage_tab_system").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("language_selector_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun cameraNodeStudio_switchesRoles_andActivatesOledBlackout() {
        composeTestRule.waitForIdle()

        // Open Camera Node Studio from Live quick action chip
        composeTestRule.onNodeWithTag("live_quick_actions_row").performScrollToKey("camera_node_mode")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("open_camera_node_btn").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("camera_node_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("node_role_master").assertIsDisplayed()
        composeTestRule.onNodeWithTag("node_role_camera").assertIsDisplayed()
        composeTestRule.onNodeWithTag("node_role_hybrid").assertIsDisplayed()

        // Switch to Hybrid (Master + Camera) and verify 1-tap self-add CTA renders
        composeTestRule.onNodeWithTag("node_role_hybrid").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("camera_node_list").performScrollToKey("pairing_section")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("node_add_self_to_grid_btn").assertIsDisplayed()

        // Scroll back to broadcast hero and activate OLED Blackout overlay from quick action chip
        composeTestRule.onNodeWithTag("camera_node_list").performScrollToKey("broadcast_hero")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("node_blackout_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("node_oled_blackout_overlay").assertIsDisplayed()
    }
}

