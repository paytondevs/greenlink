package dev.payton.betterblue

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasText
import androidx.glance.testing.unit.hasTextEqualTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.payton.betterblue.bridge.DistanceDto
import dev.payton.betterblue.bridge.FuelRangeDto
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.widget.GreenlinkGlanceTheme
import dev.payton.betterblue.widget.VehicleControlsWidget
import dev.payton.betterblue.widget.VehicleControlsWidgetContent
import dev.payton.betterblue.widget.VehicleRangeWidget
import dev.payton.betterblue.widget.VehicleRangeWidgetContent
import dev.payton.betterblue.widget.WidgetStateSnapshot
import dev.payton.betterblue.widget.WidgetVehicleSnapshot
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = TestBetterBlueApplication::class)
class GlanceWidgetsTest {

    private fun signedInEvSnapshot(
        charging: Boolean = false,
        chargeTimeSeconds: Long = 0L,
        chargeSpeed: Double = 0.0,
        pluggedIn: Boolean = true,
        climateOn: Boolean = false,
        preferRangeOverPercent: Boolean = false,
        distanceUnit: DistanceDisplayUnit = DistanceDisplayUnit.MILES,
    ): WidgetStateSnapshot {
        val vehicle = sampleEvVehicle()
        val baseStatus = sampleEvStatus()
        val status = baseStatus.copy(
            evStatus = baseStatus.evStatus?.copy(
                charging = charging,
                chargeTimeSeconds = chargeTimeSeconds,
                chargeSpeed = chargeSpeed,
                pluggedIn = pluggedIn,
            ),
            climateStatus = baseStatus.climateStatus.copy(airControlOn = climateOn),
        )
        return WidgetStateSnapshot(
            isSignedIn = true,
            activeAccountKey = "hyundai:US:driver@example.com",
            activeVin = vehicle.vin,
            vehicles = listOf(WidgetVehicleSnapshot.from("hyundai:US:driver@example.com", vehicle, status)),
            distanceUnit = distanceUnit,
            preferRangeOverPercent = preferRangeOverPercent,
        )
    }

    @Test
    fun controlsWidget_2x2_rendersStrictlyOnlyThe4Buttons_withNoHeaderOrLabels() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(VehicleControlsWidget.SIZE_COMPACT_2X2)
        val snap = signedInEvSnapshot()

        provideComposable {
            GreenlinkGlanceTheme {
                VehicleControlsWidgetContent(snapshot = snap, size = VehicleControlsWidget.SIZE_COMPACT_2X2)
            }
        }

        // All 4 controls exist as accessible icon buttons
        onNode(hasContentDescription("Unlock vehicle")).assertExists()
        onNode(hasContentDescription("Lock vehicle (currently locked)")).assertExists()
        onNode(hasContentDescription("Open climate controls")).assertExists()
        onNode(hasContentDescription("Start charging")).assertExists()

        // Strictly ONLY the 4 buttons in 2x2: zero vehicle name or text labels
        onNode(hasText("IONIQ 5", ignoreCase = true)).assertDoesNotExist()
        onNode(hasText("Unlock")).assertDoesNotExist()
        onNode(hasText("Lock")).assertDoesNotExist()
        onNode(hasText("Climate")).assertDoesNotExist()
        onNode(hasText("Charge")).assertDoesNotExist()
    }

    @Test
    fun controlsWidget_4x2_rendersHeaderAndLabeledButtons_includingStopClimate() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(VehicleControlsWidget.SIZE_WIDE_4X2)
        val snap = signedInEvSnapshot(climateOn = true)

        provideComposable {
            GreenlinkGlanceTheme {
                VehicleControlsWidgetContent(snapshot = snap, size = VehicleControlsWidget.SIZE_WIDE_4X2)
            }
        }

        onNode(hasTextEqualTo("2024 IONIQ 5")).assertExists()
        onNode(hasTextEqualTo("Unlock")).assertExists()
        onNode(hasTextEqualTo("Lock")).assertExists()
        onNode(hasTextEqualTo("Stop")).assertExists()
        onNode(hasTextEqualTo("Charge")).assertExists()
        onNode(hasContentDescription("Stop climate")).assertExists()
    }

    @Test
    fun controlsWidget_4x1_rendersAllFourActionsInPill() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(VehicleControlsWidget.SIZE_WIDE_STRIP_4X1)
        val snap = signedInEvSnapshot()

        provideComposable {
            GreenlinkGlanceTheme {
                VehicleControlsWidgetContent(snapshot = snap, size = VehicleControlsWidget.SIZE_WIDE_STRIP_4X1)
            }
        }

        onNode(hasContentDescription("Unlock vehicle")).assertExists()
        onNode(hasContentDescription("Lock vehicle (currently locked)")).assertExists()
        onNode(hasContentDescription("Open climate controls")).assertExists()
        onNode(hasContentDescription("Start charging")).assertExists()
    }

    @Test
    fun controlsWidget_2x3_rendersTitleCloverControlsAndStatus() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(VehicleControlsWidget.SIZE_TALL_2X3)
        val snap = signedInEvSnapshot()

        provideComposable {
            GreenlinkGlanceTheme {
                VehicleControlsWidgetContent(snapshot = snap, size = VehicleControlsWidget.SIZE_TALL_2X3)
            }
        }

        onNode(hasTextEqualTo("IONIQ 5")).assertExists()
        onNode(hasContentDescription("Unlock vehicle")).assertExists()
        onNode(hasContentDescription("Start charging")).assertExists()
    }

    @Test
    fun rangeWidget_2x2_rendersRangePercentageAndChargingStatus() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(VehicleRangeWidget.SIZE_COMPACT_2X2)
        val snap = signedInEvSnapshot(
            charging = true,
            chargeTimeSeconds = 5100L, // 1h 25m
            chargeSpeed = 11.2,
            preferRangeOverPercent = true,
        )

        provideComposable {
            GreenlinkGlanceTheme {
                VehicleRangeWidgetContent(snapshot = snap, size = VehicleRangeWidget.SIZE_COMPACT_2X2)
            }
        }

        onNode(hasTextEqualTo("228 mi")).assertExists()
        onNode(hasTextEqualTo("82%")).assertExists()
        onNode(hasTextEqualTo("1h 25m left")).assertExists()
    }

    @Test
    fun rangeWidget_4x2_rendersDetailedChargingStatusAndLimitAndKilometers() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(VehicleRangeWidget.SIZE_WIDE_4X2)
        val snap = signedInEvSnapshot(
            charging = true,
            chargeTimeSeconds = 3600L,
            chargeSpeed = 11.2,
            distanceUnit = DistanceDisplayUnit.KILOMETERS,
        )

        provideComposable {
            GreenlinkGlanceTheme {
                VehicleRangeWidgetContent(snapshot = snap, size = VehicleRangeWidget.SIZE_WIDE_4X2)
            }
        }

        onNode(hasTextEqualTo("2024 IONIQ 5")).assertExists()
        onNode(hasTextEqualTo("82%")).assertExists()
        onNode(hasTextEqualTo("367 km")).assertExists()
        onNode(hasTextEqualTo("Charging · 11.2 kW · 1h left")).assertExists()
        onNode(hasTextEqualTo("Limit 80%")).assertExists()
    }

    @Test
    fun rangeWidget_4x1_rendersPillWithCookieBadgeAndPluggedInStatus() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(VehicleRangeWidget.SIZE_WIDE_STRIP_4X1)
        val evSnap = signedInEvSnapshot(charging = false, pluggedIn = true)

        provideComposable {
            GreenlinkGlanceTheme {
                VehicleRangeWidgetContent(snapshot = evSnap, size = VehicleRangeWidget.SIZE_WIDE_STRIP_4X1)
            }
        }

        onNode(hasTextEqualTo("82%")).assertExists()
        onNode(hasTextEqualTo("228 mi")).assertExists()
        onNode(hasTextEqualTo("Plugged in")).assertExists()
    }

    @Test
    fun rangeWidget_2x2_gasVehicle_rendersFuelPercentageAndRange() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(DpSize(130.dp, 130.dp))
        val gasVehicle = sampleEvVehicle().copy(model = "PALISADE", fuelType = "gas")
        val gasStatus = sampleEvStatus().copy(
            evStatus = null,
            gasRange = FuelRangeDto(DistanceDto(315.0, "miles"), 76.0),
        )
        val gasSnap = WidgetStateSnapshot(
            isSignedIn = true,
            activeAccountKey = "hyundai:US:driver@example.com",
            activeVin = gasVehicle.vin,
            vehicles = listOf(WidgetVehicleSnapshot.from("hyundai:US:driver@example.com", gasVehicle, gasStatus)),
        )

        provideComposable {
            GreenlinkGlanceTheme {
                VehicleRangeWidgetContent(snapshot = gasSnap, size = DpSize(130.dp, 130.dp))
            }
        }

        onNode(hasTextEqualTo("76%")).assertExists()
        onNode(hasTextEqualTo("315 mi")).assertExists()
        onNode(hasTextEqualTo("Fuel")).assertExists()
    }

    @Test
    fun rangeWidget_2x2_signedOut_promptsSignIn() = runGlanceAppWidgetUnitTest {
        setContext(ApplicationProvider.getApplicationContext())
        setAppWidgetSize(VehicleRangeWidget.SIZE_COMPACT_2X2)

        provideComposable {
            GreenlinkGlanceTheme {
                VehicleRangeWidgetContent(snapshot = WidgetStateSnapshot(), size = VehicleRangeWidget.SIZE_COMPACT_2X2)
            }
        }

        onNode(hasTextEqualTo("Sign in")).assertExists()
    }
}
