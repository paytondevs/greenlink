package dev.payton.betterblue

import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.payton.betterblue.bridge.AuthTokenDto
import dev.payton.betterblue.bridge.Brand
import dev.payton.betterblue.bridge.Region
import dev.payton.betterblue.data.AppPreferences
import dev.payton.betterblue.data.StoredAccount
import dev.payton.betterblue.data.StoredAccountsState
import dev.payton.betterblue.ui.screens.PendingConfirmedAction
import dev.payton.betterblue.widget.WidgetCommandActivity
import dev.payton.betterblue.widget.WidgetStateSnapshot
import dev.payton.betterblue.widget.WidgetVehicleSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = TestBetterBlueApplication::class)
class WidgetInteractionTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private fun awaitCondition(timeoutMillis: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun confirmDialogNodeCount(): Int =
        runCatching {
            composeRule.onAllNodesWithTag("command_confirm_dialog").fetchSemanticsNodes().size
        }.getOrDefault(0)

    private fun seedSignedInApp(app: TestBetterBlueApplication, biometricToConfirm: Boolean) {
        val vehicle = sampleEvVehicle()
        val status = sampleEvStatus()
        val accountKey = StoredAccount.keyFor(Brand.HYUNDAI, Region.USA, "driver@example.com")
        app.fakeSessions.preferences = AppPreferences(biometricToConfirm = biometricToConfirm)
        app.fakeSessions.accountsState = StoredAccountsState(
            activeAccountKey = accountKey,
            accounts = listOf(
                StoredAccount(
                    accountKey = accountKey,
                    brand = Brand.HYUNDAI,
                    region = Region.USA,
                    username = "driver@example.com",
                    staySignedIn = true,
                    authToken = AuthTokenDto(
                        accessToken = "access-valid",
                        refreshToken = "refresh-valid",
                        expiresAt = (System.currentTimeMillis() + 3_600_000L).toDouble(),
                    ),
                ),
            ),
        )
        app.fakeWidgetStore.snapshot = WidgetStateSnapshot(
            isSignedIn = true,
            activeAccountKey = accountKey,
            activeVin = vehicle.vin,
            vehicles = listOf(WidgetVehicleSnapshot.from(accountKey, vehicle, status)),
        )
    }

    @Test
    fun widgetCommandActivity_traditionalConfirmation_dispatchesCommandOnConfirm() {
        val app = ApplicationProvider.getApplicationContext<TestBetterBlueApplication>()
        seedSignedInApp(app, biometricToConfirm = false)
        val intent = WidgetCommandActivity.createIntent(
            context = app,
            action = PendingConfirmedAction.LOCK,
            vin = sampleEvVehicle().vin,
            vehicleName = "IONIQ 5",
        )

        ActivityScenario.launch<WidgetCommandActivity>(intent).use {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("command_confirm_dialog").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("command_confirm_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("confirm_command_btn").performClick()
            composeRule.waitForIdle()
            assertEquals(listOf(sampleEvVehicle().vin to "lock"), app.enqueuedWidgetCommands)
        }
    }

    @Test
    fun widgetCommandActivity_biometricToConfirmEnabled_skipsDialogAndDispatchesDirectly() {
        val app = ApplicationProvider.getApplicationContext<TestBetterBlueApplication>()
        seedSignedInApp(app, biometricToConfirm = true)
        app.fakeBiometricConfirmer.available = true
        app.fakeBiometricConfirmer.autoConfirm = true

        val intent = WidgetCommandActivity.createIntent(
            context = app,
            action = PendingConfirmedAction.UNLOCK,
            vin = sampleEvVehicle().vin,
            vehicleName = "IONIQ 5",
        )

        ActivityScenario.launch<WidgetCommandActivity>(intent).use {
            awaitCondition { app.enqueuedWidgetCommands.isNotEmpty() }
            assertTrue(app.fakeBiometricConfirmer.promptTitles.any { it.contains("Unlock") })
            assertEquals(0, confirmDialogNodeCount())
            assertEquals(listOf(sampleEvVehicle().vin to "unlock"), app.enqueuedWidgetCommands)
        }
    }

    @Test
    fun mainActivity_climateWidgetDeepLink_opensClimateSheetAutomatically() {
        val app = ApplicationProvider.getApplicationContext<TestBetterBlueApplication>()
        seedSignedInApp(app, biometricToConfirm = false)

        val intent = Intent(app, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_CLIMATE_SHEET, true)
            putExtra(MainActivity.EXTRA_TARGET_VIN, sampleEvVehicle().vin)
        }

        ActivityScenario.launch<MainActivity>(intent).use {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("climate_sheet").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("climate_sheet").assertIsDisplayed()
        }
    }

    @Test
    fun widgetCommandActivity_assistantForcedUnlock_promptsBiometricEvenWhenSettingDisabled() {
        val app = ApplicationProvider.getApplicationContext<TestBetterBlueApplication>()
        seedSignedInApp(app, biometricToConfirm = false)
        app.fakeBiometricConfirmer.available = true
        app.fakeBiometricConfirmer.autoConfirm = true

        val intent = WidgetCommandActivity.createAssistantUnlockIntent(
            context = app,
            vin = sampleEvVehicle().vin,
            vehicleName = "2024 IONIQ 5",
        )

        ActivityScenario.launch<WidgetCommandActivity>(intent).use {
            awaitCondition { app.enqueuedWidgetCommands.isNotEmpty() }
            assertTrue(app.fakeBiometricConfirmer.promptTitles.any { it.contains("Unlock") })
            assertEquals(0, confirmDialogNodeCount())
            assertEquals(listOf(sampleEvVehicle().vin to "unlock"), app.enqueuedWidgetCommands)
        }
    }

    @Test
    fun widgetCommandActivity_assistantForcedUnlockCancelled_doesNotDispatchUnlock() {
        val app = ApplicationProvider.getApplicationContext<TestBetterBlueApplication>()
        seedSignedInApp(app, biometricToConfirm = false)
        app.fakeBiometricConfirmer.available = true
        app.fakeBiometricConfirmer.autoConfirm = false

        val intent = WidgetCommandActivity.createAssistantUnlockIntent(
            context = app,
            vin = sampleEvVehicle().vin,
            vehicleName = "2024 IONIQ 5",
        )

        ActivityScenario.launch<WidgetCommandActivity>(intent).use {
            awaitCondition { app.fakeBiometricConfirmer.promptTitles.isNotEmpty() }
            assertTrue(app.fakeBiometricConfirmer.promptTitles.any { it.contains("Unlock") })
            assertEquals(0, confirmDialogNodeCount())
            assertTrue(app.enqueuedWidgetCommands.isEmpty())
        }
    }

    @Test
    fun widgetCommandActivity_assistantForcedUnlock_fallsBackToConfirmDialogWhenNoScreenLock() {
        val app = ApplicationProvider.getApplicationContext<TestBetterBlueApplication>()
        seedSignedInApp(app, biometricToConfirm = false)
        app.fakeBiometricConfirmer.available = false

        val intent = WidgetCommandActivity.createAssistantUnlockIntent(
            context = app,
            vin = sampleEvVehicle().vin,
            vehicleName = "2024 IONIQ 5",
        )

        ActivityScenario.launch<WidgetCommandActivity>(intent).use {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("command_confirm_dialog").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("command_confirm_dialog").assertIsDisplayed()
            assertTrue(app.enqueuedWidgetCommands.isEmpty())
            composeRule.onNodeWithTag("confirm_command_btn").performClick()
            composeRule.waitForIdle()
            assertEquals(listOf(sampleEvVehicle().vin to "unlock"), app.enqueuedWidgetCommands)
        }
    }
}
