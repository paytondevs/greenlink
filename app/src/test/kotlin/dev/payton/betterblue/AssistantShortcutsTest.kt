package dev.payton.betterblue

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.payton.betterblue.assistant.AndroidAssistantShortcutPublisher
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = TestBetterBlueApplication::class)
class AssistantShortcutsTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private fun seedSignedInApp(app: TestBetterBlueApplication) {
        val vehicle = sampleEvVehicle()
        val status = sampleEvStatus()
        val accountKey = StoredAccount.keyFor(Brand.HYUNDAI, Region.USA, "driver@example.com")
        app.fakeSessions.preferences = AppPreferences(biometricToConfirm = false)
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
    fun dynamicShortcutSpecs_includeChargingForEvAndStatusForGas() {
        val evSpecs = AndroidAssistantShortcutPublisher.buildSpecs(sampleEvVehicle())
        assertEquals(4, evSpecs.size)
        assertEquals(listOf("lock", "unlock", "climate", "charging"), evSpecs.map { it.feature })
        assertEquals("Lock IONIQ 5", evSpecs[0].shortLabel)
        assertEquals("Unlock IONIQ 5", evSpecs[1].shortLabel)

        val gasSpecs = AndroidAssistantShortcutPublisher.buildSpecs(sampleGasVehicle())
        assertEquals(4, gasSpecs.size)
        assertEquals(listOf("lock", "unlock", "climate", "status"), gasSpecs.map { it.feature })
        assertEquals("Lock Palisade", gasSpecs[0].shortLabel)
    }

    @Test
    fun mainActivity_assistantUnlockShortcut_launchesForcedVerificationOverlay() {
        val app = ApplicationProvider.getApplicationContext<TestBetterBlueApplication>()
        seedSignedInApp(app)

        val intent = Intent(app, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(MainActivity.EXTRA_ASSISTANT_FEATURE, "unlock")
            putExtra(MainActivity.EXTRA_TARGET_VIN, sampleEvVehicle().vin)
            putExtra(MainActivity.EXTRA_TARGET_VEHICLE_NAME, "2024 IONIQ 5")
        }

        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val launched = shadowOf(activity).nextStartedActivity
                assertNotNull("Unlock shortcut must launch WidgetCommandActivity overlay", launched)
                assertEquals(WidgetCommandActivity::class.java.name, launched.component?.className)
                assertEquals(
                    PendingConfirmedAction.UNLOCK.name,
                    launched.getStringExtra(WidgetCommandActivity.EXTRA_ACTION),
                )
                assertTrue(
                    launched.getBooleanExtra(WidgetCommandActivity.EXTRA_FORCE_VERIFICATION, false),
                )
            }
            assertTrue(
                "Unlock shortcut must not directly enqueue unlock before verification",
                app.enqueuedWidgetCommands.isEmpty(),
            )
        }
    }

    @Test
    fun mainActivity_assistantLockShortcut_enqueuesLockCommandDirectly() {
        val app = ApplicationProvider.getApplicationContext<TestBetterBlueApplication>()
        seedSignedInApp(app)

        val intent = Intent(app, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(MainActivity.EXTRA_ASSISTANT_FEATURE, "lock")
            putExtra(MainActivity.EXTRA_TARGET_VIN, sampleEvVehicle().vin)
        }

        ActivityScenario.launch<MainActivity>(intent).use {
            composeRule.waitForIdle()
            assertEquals(listOf(sampleEvVehicle().vin to "lock"), app.enqueuedWidgetCommands)
        }
    }

    @Test
    fun mainActivity_assistantClimateShortcut_opensClimateSheetWithoutDirectCommand() {
        val app = ApplicationProvider.getApplicationContext<TestBetterBlueApplication>()
        seedSignedInApp(app)

        val intent = Intent(app, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(MainActivity.EXTRA_ASSISTANT_FEATURE, "climate")
            putExtra(MainActivity.EXTRA_TARGET_VIN, sampleEvVehicle().vin)
        }

        ActivityScenario.launch<MainActivity>(intent).use {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("climate_sheet").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("climate_sheet").assertIsDisplayed()
            assertTrue(app.enqueuedWidgetCommands.isEmpty())
        }
    }
}
