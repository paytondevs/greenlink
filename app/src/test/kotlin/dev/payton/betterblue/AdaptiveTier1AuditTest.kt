package dev.payton.betterblue

import android.graphics.Rect
import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = TestBetterBlueApplication::class)
class AdaptiveTier1AuditTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun assertAllClickablesAtLeast48dp() {
        val density = composeRule.density.density
        val minPx = 47.5f * density
        val root = composeRule.onRoot(useUnmergedTree = false).fetchSemanticsNode()
        val violations = mutableListOf<String>()

        fun walk(node: SemanticsNode) {
            val hasClick = SemanticsActions.OnClick in node.config
            val bounds = node.boundsInRoot
            val unclippedW = node.size.width.toFloat()
            val unclippedH = node.size.height.toFloat()
            val isUnclipped = bounds.width >= unclippedW - 1f && bounds.height >= unclippedH - 1f
            if (hasClick && isUnclipped && unclippedW > 1f && unclippedH > 1f) {
                if (unclippedW < minPx || unclippedH < minPx) {
                    violations.add(
                        "Target too small (${unclippedW / density}dp x ${unclippedH / density}dp): ${node.config}",
                    )
                }
            }
            node.children.forEach(::walk)
        }
        walk(root)
        assertTrue("48dp touch-target violations:\n${violations.joinToString("\n")}", violations.isEmpty())
    }

    private fun completeTwoStepOnboarding() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("onboarding_continue_btn").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("onboarding_continue_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_username").assertIsFocused()
        composeRule.onNodeWithTag("onboarding_username").performTextInput("driver?@example.com")
        composeRule.onNodeWithTag("onboarding_password").performScrollTo().performClick()
        composeRule.onNodeWithTag("onboarding_password").performTextInput("secret123")
        composeRule.onNodeWithTag("onboarding_pin").performScrollTo().performClick()
        composeRule.onNodeWithTag("onboarding_pin").performTextInput("1234")
        composeRule.onNodeWithTag("onboarding_signin_btn").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("hero_car_showcase").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun compactPhone_onboardingAndBottomNav_meet48dpSweep() {
        composeRule.waitForIdle()
        assertAllClickablesAtLeast48dp()
        completeTwoStepOnboarding()

        composeRule.onNodeWithTag("bottom_nav_bar").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("nav_rail").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Vehicle").assertIsDisplayed()
        composeRule.onNodeWithText("Trips").assertIsDisplayed()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Controls").fetchSemanticsNodes().size)
        assertAllClickablesAtLeast48dp()

        // Verify compact bottom sheets open cleanly with predictive-back-enabled ModalBottomSheet
        composeRule.onNodeWithTag("action_climate").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("climate_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("climate_sheet").fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithTag("hero_car_image_tap").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vehicle_detail_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Done").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("vehicle_detail_sheet").fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithTag("charge_time_remaining_tap").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("charging_detail_sheet").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w860dp-h800dp")
    fun mediumDesktop_twoPaneHeroCockpitAndDetails_dividerResizes() {
        composeRule.waitForIdle()
        completeTwoStepOnboarding()

        composeRule.onNodeWithTag("nav_rail").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("bottom_nav_bar").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("two_pane_workspace").assertIsDisplayed()
        composeRule.onNodeWithTag("vehicle_cockpit_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("vehicle_details_pane").assertIsDisplayed()

        val density = composeRule.density.density
        val leftBefore = composeRule.onNodeWithTag("left_pane").fetchSemanticsNode().boundsInRoot.width / density
        composeRule.onNodeWithTag("split_pane_divider").performTouchInput {
            swipeRight(startX = centerX, endX = centerX + 120f)
        }
        composeRule.waitForIdle()
        val leftAfter = composeRule.onNodeWithTag("left_pane").fetchSemanticsNode().boundsInRoot.width / density
        assertTrue("Expected divider drag to grow left pane ($leftBefore -> $leftAfter)", leftAfter > leftBefore + 5f)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun desktopWide_48dpSweep_unlockDialogEsc_recreate_andPrintUsesActivity() {
        composeRule.waitForIdle()
        completeTwoStepOnboarding()

        composeRule.onNodeWithTag("nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_car_showcase").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_charge_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("charge_stat_priority_toggle").assertIsDisplayed()
        composeRule.onAllNodesWithText("82%")[0].assertIsDisplayed()
        composeRule.onNodeWithText("Charge Limit 80%").assertIsDisplayed()
        assertAllClickablesAtLeast48dp()

        // Tapping the %/mi figure swaps display priority and persists across recreate()
        composeRule.onNodeWithTag("charge_stat_priority_toggle").performClick()
        composeRule.waitForIdle()
        val appForPref = composeRule.activity.application as TestBetterBlueApplication
        assertTrue(appForPref.fakeSessions.preferences.preferRangeOverPercent)

        // Easter egg: tapping the vehicle name cycles through title styles and persists
        composeRule.onNodeWithTag("vehicle_title_style_tap").performClick()
        composeRule.waitForIdle()
        assertEquals(
            dev.payton.betterblue.data.VehicleTitleStyle.BOLD_CONDENSED,
            appForPref.fakeSessions.preferences.vehicleTitleStyle,
        )

        // Verify separate camera button, AC/DC footer text, and standalone Health & Security card are gone
        assertEquals(0, composeRule.onAllNodesWithTag("print_summary_btn").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("edit_car_photo_btn").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("health_security_card").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Warm Up").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("AC 80% · DC 90%").fetchSemanticsNodes().size)

        // Tapping Time Remaining / Plugged in opens the simplified Charging Status & Unified Estimator Sheet
        composeRule.onNodeWithTag("charge_time_remaining_tap").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("charging_detail_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("circular_charging_ring").assertIsDisplayed()
        composeRule.onNodeWithTag("estimator_target_percent").assertIsDisplayed()
        composeRule.onNodeWithTag("estimator_percent_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("estimator_pick_time_btn").assertIsDisplayed()
        composeRule.onNode(isDialog()).performKeyInput {
            pressKey(Key.Escape)
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("charging_detail_sheet").fetchSemanticsNodes().size)

        // Tapping the hero car image opens the unified Vehicle Sheet (Health & Security + EV Charging + clean Vehicle Photo launcher)
        composeRule.onNodeWithTag("hero_car_image_tap").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vehicle_detail_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("sheet_health_security").assertIsDisplayed()
        composeRule.onNodeWithTag("apply_target_soc_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("pick_car_photo_btn").performScrollTo().assertIsDisplayed()
        // Background removal now lives in the dedicated select -> crop/remove-bg editor, not inline
        assertEquals(0, composeRule.onAllNodesWithTag("remove_background_toggle").fetchSemanticsNodes().size)
        composeRule.onNode(isDialog()).performKeyInput {
            pressKey(Key.Escape)
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("vehicle_detail_sheet").fetchSemanticsNodes().size)

        // Climate tile is labeled "Climate" and opens the responsive Climate Control sheet
        composeRule.onNodeWithText("Climate").assertIsDisplayed()
        composeRule.onNodeWithTag("action_climate").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("climate_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Climate Control").assertIsDisplayed()

        // Survives recreate() and dismisses immediately on Escape
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("climate_sheet").assertIsDisplayed()
        composeRule.onNode(isDialog()).performKeyInput {
            pressKey(Key.Escape)
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("climate_sheet").fetchSemanticsNodes().size)

        // Verify Location map card is displayed on main screen
        composeRule.onNodeWithTag("location_map_card").assertIsDisplayed()

        // Verify 360° Surround View card can be hidden for trims without 360 cameras
        composeRule.onNodeWithTag("surround_view_card").assertIsDisplayed()
        composeRule.onNodeWithTag("hide_surround_view_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("surround_view_card").fetchSemanticsNodes().size)

        // Confirm Lock, Unlock, and Charge all require confirmation + Esc dismissal
        for (tag in listOf("action_lock", "action_unlock", "action_charge")) {
            composeRule.onNodeWithTag(tag).performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("command_confirm_dialog").assertIsDisplayed()
            composeRule.onNode(isDialog()).performKeyInput {
                pressKey(Key.Escape)
            }
            composeRule.waitForIdle()
            assertEquals(0, composeRule.onAllNodesWithTag("command_confirm_dialog").fetchSemanticsNodes().size)
        }

        // Start Climate in Climate sheet requires traditional confirmation when Biometric to Confirm is OFF
        composeRule.onNodeWithTag("action_climate").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("start_climate_sheet_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("command_confirm_dialog").assertIsDisplayed()
        composeRule.onNode(isDialog()).performKeyInput {
            pressKey(Key.Escape)
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("command_confirm_dialog").fetchSemanticsNodes().size)

        // Enable "Biometric to Confirm" in Settings -> skips traditional confirmation prompt completely!
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_biometric_confirm_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Vehicle").performClick()
        composeRule.waitForIdle()

        val testApp = composeRule.activity.application as TestBetterBlueApplication
        composeRule.onNodeWithTag("action_lock").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("command_confirm_dialog").fetchSemanticsNodes().size)
        assertTrue(testApp.fakeBiometricConfirmer.promptTitles.any { it.contains("Lock") })
        assertTrue(testApp.fakeGateway.sentCommands.any { it.type == "lock" })

        // Switching to Trips tab shows dedicated EV Trip History, and tapping a trip expands into fullscreen detail
        composeRule.onNodeWithText("Trips").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trips_list_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("trips_summary_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("trip_card_trip-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trip_detail_fullscreen").assertIsDisplayed()
        composeRule.onNodeWithTag("trip_detail_avg_speed").assertIsDisplayed()
        composeRule.onNodeWithTag("trip_detail_max_speed").assertIsDisplayed()
        composeRule.onNodeWithTag("trip_detail_breakdown").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("trip_detail_back_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("trip_detail_fullscreen").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("trips_list_pane").assertIsDisplayed()

        // F1 keyboard shortcuts dialog + immediate Escape dismissal
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F1))
            activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_F1))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Keyboard Shortcuts").assertIsDisplayed()
        composeRule.onNode(isDialog()).performKeyInput {
            pressKey(Key.Escape)
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("Keyboard Shortcuts").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w1440dp-h900dp")
    fun ultraWideDesktop_rendersThreePaneWorkspace() {
        composeRule.waitForIdle()
        completeTwoStepOnboarding()
        composeRule.onNodeWithTag("three_pane_workspace").assertIsDisplayed()
        composeRule.onNodeWithTag("vehicle_sidebar_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("vehicle_cockpit_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("vehicle_details_pane").assertIsDisplayed()
        assertAllClickablesAtLeast48dp()
    }

    @Test
    @Config(qualifiers = "w860dp-h800dp")
    fun foldableTabletopPosture_rendersTabletopSplit() {
        composeRule.waitForIdle()
        completeTwoStepOnboarding()
        val fakeFeature = object : FoldingFeature {
            override val bounds: Rect = Rect(0, 390, 860, 410)
            override val isSeparating: Boolean = true
            override val occlusionType: FoldingFeature.OcclusionType = FoldingFeature.OcclusionType.NONE
            override val orientation: FoldingFeature.Orientation = FoldingFeature.Orientation.HORIZONTAL
            override val state: FoldingFeature.State = FoldingFeature.State.HALF_OPENED
        }
        composeRule.activity.windowLayoutInfoState.value = WindowLayoutInfo(listOf(fakeFeature))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tabletop_layout").assertIsDisplayed()
    }
}
