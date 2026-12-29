package dev.payton.betterblue

import dev.payton.betterblue.assistant.AssistantException
import dev.payton.betterblue.assistant.AssistantVehicleController
import dev.payton.betterblue.bridge.AuthTokenDto
import dev.payton.betterblue.bridge.Brand
import dev.payton.betterblue.bridge.Region
import dev.payton.betterblue.data.AppPreferences
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.data.StoredAccount
import dev.payton.betterblue.data.StoredAccountsState
import dev.payton.betterblue.data.TemperatureDisplayUnit
import dev.payton.betterblue.widget.WidgetStateSnapshot
import dev.payton.betterblue.widget.WidgetVehicleSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AssistantVehicleControllerTest {

    private val accountKey = StoredAccount.keyFor(Brand.HYUNDAI, Region.USA, "driver@example.com")

    private fun createHarness(
        signedIn: Boolean = true,
        seedSnapshot: Boolean = true,
        preferences: AppPreferences = AppPreferences(),
        includeGasVehicle: Boolean = true,
    ): Harness {
        val gateway = FakeBetterBlueGateway()
        val sessions = InMemorySessionRepository().apply {
            this.preferences = preferences
            if (signedIn) {
                accountsState = StoredAccountsState(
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
            }
        }
        val vault = FakeCredentialVault()
        val location = FakeLocationResolver()
        val refresher = RecordingWidgetRefresher()
        val ev = sampleEvVehicle()
        val gas = sampleGasVehicle()
        gateway.vehiclesToReturn = if (includeGasVehicle) listOf(ev, gas) else listOf(ev)

        val snapshots = if (seedSnapshot && signedIn) {
            val list = buildList {
                add(WidgetVehicleSnapshot.from(accountKey, ev, sampleEvStatus()))
                if (includeGasVehicle) {
                    add(WidgetVehicleSnapshot.from(accountKey, gas, sampleEvStatus().copy(vin = gas.vin, evStatus = null)))
                }
            }
            WidgetStateSnapshot(
                isSignedIn = true,
                activeAccountKey = accountKey,
                activeVin = ev.vin,
                vehicles = list,
            )
        } else {
            WidgetStateSnapshot()
        }
        val store = InMemoryWidgetSnapshotStore(snapshots)
        val controller = AssistantVehicleController(
            gateway = gateway,
            sessionRepository = sessions,
            credentialVault = vault,
            snapshotStore = store,
            widgetRefresher = refresher,
            locationResolver = location,
            ioDispatcher = Dispatchers.Unconfined,
        )
        return Harness(controller, gateway, sessions, store, refresher, location)
    }

    private data class Harness(
        val controller: AssistantVehicleController,
        val gateway: FakeBetterBlueGateway,
        val sessions: InMemorySessionRepository,
        val store: InMemoryWidgetSnapshotStore,
        val refresher: RecordingWidgetRefresher,
        val location: FakeLocationResolver,
    )

    @Test
    fun lockVehicle_defaultActiveVehicle_sendsLockCommandHeadlessly() = runTest {
        val h = createHarness()

        val result = h.controller.lockVehicle()

        assertTrue(result.success)
        assertEquals("lock", result.action)
        assertEquals("2024 IONIQ 5", result.vehicleName)
        assertEquals(listOf("lock"), h.gateway.sentCommands.map { it.type })
        assertTrue(h.refresher.refreshCount > 0)
    }

    @Test
    fun prepareUnlockVehicle_resolvesTargetAndNeverSendsUnlockCommand() = runTest {
        val h = createHarness()

        val target = h.controller.prepareUnlockVehicle(vehicleQuery = "Palisade")

        assertEquals(sampleGasVehicle().vin, target.vin)
        assertEquals("2023 Palisade", target.displayName)
        assertTrue(
            "prepareUnlockVehicle must never dispatch an OEM unlock command directly",
            h.gateway.sentCommands.isEmpty(),
        )
    }

    @Test
    fun listVehicles_coldCacheFetchesFromGatewayAndFormatsSummary() = runTest {
        val h = createHarness(seedSnapshot = false)

        val result = h.controller.listVehicles()

        assertEquals(2, result.vehicles.size)
        assertEquals("2024 IONIQ 5", result.activeVehicleName)
        assertTrue(result.vehicles.first().isActive)
        assertEquals(82, result.vehicles.first().batteryPercent)
    }

    @Test
    fun getVehicleStatus_formatsUnitsAndRespectsRedactPii() = runTest {
        val hRedacted = createHarness(
            preferences = AppPreferences(
                distanceUnit = DistanceDisplayUnit.KILOMETERS,
                temperatureUnit = TemperatureDisplayUnit.CELSIUS,
                redactPII = true,
            ),
        )
        val redacted = hRedacted.controller.getVehicleStatus()
        assertEquals("locked", redacted.lockStatus)
        assertEquals(82, redacted.batteryPercent)
        assertTrue(redacted.evRange!!.endsWith("km"))
        assertTrue(redacted.climateTargetTemperature.endsWith("°C"))
        assertNull(redacted.locationSummary)

        val hVisible = createHarness(preferences = AppPreferences(redactPII = false))
        val visible = hVisible.controller.getVehicleStatus()
        assertNotNull(visible.locationSummary)
        assertEquals("1600 Amphitheatre Pkwy, Mountain View", visible.locationSummary)
    }

    @Test
    fun getVehicleStatus_forceRefreshBypassesCachedPoll() = runTest {
        val h = createHarness()

        h.controller.getVehicleStatus(forceRefresh = true)

        assertEquals(false, h.gateway.lastCachedFlag)
    }

    @Test
    fun startClimate_byPresetAndCustomOverrides_sendsExpectedClimateOptions() = runTest {
        val h = createHarness()

        val result = h.controller.startClimate(
            presetName = "Winter Defrost",
            temperature = 75.0,
            durationMinutes = 12,
        )

        assertTrue(result.success)
        assertEquals("startClimate", result.action)
        assertTrue(result.message.contains("Winter Defrost"))
        val sent = h.gateway.sentCommands.single()
        assertEquals("startClimate", sent.type)
        assertEquals(75.0, sent.climateOptions?.temperature?.value)
        assertEquals(true, sent.climateOptions?.defrost)
        assertEquals(12, sent.climateOptions?.duration)
    }

    @Test
    fun startClimate_outOfRangeTemperature_throwsInvalidParameter() = runTest {
        val h = createHarness(preferences = AppPreferences(temperatureUnit = TemperatureDisplayUnit.FAHRENHEIT))
        try {
            h.controller.startClimate(temperature = 110.0)
            fail("Expected InvalidParameter")
        } catch (e: AssistantException.InvalidParameter) {
            assertTrue(e.message!!.contains("out of range"))
        }
        assertTrue(h.gateway.sentCommands.isEmpty())
    }

    @Test
    fun stopClimate_sendsStopClimateCommand() = runTest {
        val h = createHarness()

        val result = h.controller.stopClimate()

        assertTrue(result.success)
        assertEquals("stopClimate", result.action)
        assertEquals(listOf("stopClimate"), h.gateway.sentCommands.map { it.type })
    }

    @Test
    fun startAndStopCharging_succeedOnEvAndRejectGasVehicle() = runTest {
        val h = createHarness()

        val started = h.controller.startCharging(vehicleQuery = "IONIQ")
        val stopped = h.controller.stopCharging(vehicleQuery = "IONIQ")
        assertEquals("startCharge", started.action)
        assertEquals("stopCharge", stopped.action)
        assertEquals(listOf("startCharge", "stopCharge"), h.gateway.sentCommands.map { it.type })

        try {
            h.controller.startCharging(vehicleQuery = "Palisade")
            fail("Expected UnsupportedOperation for gas vehicle")
        } catch (e: AssistantException.UnsupportedOperation) {
            assertTrue(e.message!!.contains("does not support EV charging"))
        }
        assertEquals(2, h.gateway.sentCommands.size)
    }

    @Test
    fun resolveVehicle_ambiguousAndNotFound_throwTypedExceptions() = runTest {
        val h = createHarness()
        val ev1 = sampleEvVehicle().copy(vin = "VIN-1", model = "IONIQ 5", modelYear = 2024)
        val ev2 = sampleEvVehicle().copy(vin = "VIN-2", model = "IONIQ 6", modelYear = 2025)
        h.store.save(
            WidgetStateSnapshot(
                isSignedIn = true,
                activeAccountKey = accountKey,
                activeVin = ev1.vin,
                vehicles = listOf(
                    WidgetVehicleSnapshot.from(accountKey, ev1, sampleEvStatus()),
                    WidgetVehicleSnapshot.from(accountKey, ev2, sampleEvStatus().copy(vin = ev2.vin)),
                ),
            ),
        )

        try {
            h.controller.lockVehicle(vehicleQuery = "IONIQ")
            fail("Expected AmbiguousVehicle")
        } catch (e: AssistantException.AmbiguousVehicle) {
            assertEquals(listOf("2024 IONIQ 5", "2025 IONIQ 6"), e.matches)
        }

        try {
            h.controller.lockVehicle(vehicleQuery = "Tucson")
            fail("Expected VehicleNotFound")
        } catch (e: AssistantException.VehicleNotFound) {
            assertFalse(e.availableVehicles.isEmpty())
        }
    }

    @Test
    fun signedOutUser_throwsNotSignedInWithoutCallingGateway() = runTest {
        val h = createHarness(signedIn = false)

        try {
            h.controller.lockVehicle()
            fail("Expected NotSignedIn")
        } catch (_: AssistantException.NotSignedIn) {
            // expected
        }
        assertTrue(h.gateway.sentCommands.isEmpty())
    }
}
