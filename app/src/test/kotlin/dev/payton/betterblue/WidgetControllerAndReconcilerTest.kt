package dev.payton.betterblue

import dev.payton.betterblue.bridge.AuthTokenDto
import dev.payton.betterblue.bridge.Brand
import dev.payton.betterblue.bridge.Region
import dev.payton.betterblue.bridge.VehicleCommandDto
import dev.payton.betterblue.data.AccountCredentials
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.data.OptimisticStatusReconciler
import dev.payton.betterblue.data.StoredAccount
import dev.payton.betterblue.data.StoredAccountsState
import dev.payton.betterblue.widget.WidgetCommandResult
import dev.payton.betterblue.widget.WidgetSnapshotJson
import dev.payton.betterblue.widget.WidgetStateSnapshot
import dev.payton.betterblue.widget.WidgetVehicleController
import dev.payton.betterblue.widget.WidgetVehicleSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetControllerAndReconcilerTest {

    @Test
    fun reconciler_preservesOptimisticStateWhenServerSyncDateIsStale_andSettlesWhenFresh() {
        val sentAt = 2_000_000L
        val baselineSync = 1_990_000L
        val patches = mutableMapOf(
            OptimisticStatusReconciler.CommandDomain.LOCK to OptimisticStatusReconciler.OptimisticPatch(
                domain = OptimisticStatusReconciler.CommandDomain.LOCK,
                command = VehicleCommandDto.unlock(),
                sentAtMs = sentAt,
                baselineSyncDateMs = baselineSync,
            ),
        )

        val staleServer = sampleEvStatus().copy(lockStatus = "locked", syncDateMs = baselineSync)
        val preserved = OptimisticStatusReconciler.reconcile(staleServer, patches, nowMs = sentAt + 10_000L)
        assertEquals("unlocked", preserved.lockStatus)
        assertEquals(1, patches.size)

        val freshServer = sampleEvStatus().copy(lockStatus = "unlocked", syncDateMs = sentAt + 5_000L)
        val settled = OptimisticStatusReconciler.reconcile(freshServer, patches, nowMs = sentAt + 12_000L)
        assertEquals("unlocked", settled.lockStatus)
        assertTrue(patches.isEmpty())
    }

    @Test
    fun widgetSnapshot_serializationRoundTrip_preservesVehiclesAndPreferences() {
        val vehicle = sampleEvVehicle()
        val status = sampleEvStatus()
        val original = WidgetStateSnapshot(
            isSignedIn = true,
            activeAccountKey = "hyundai:US:driver@example.com",
            activeVin = vehicle.vin,
            vehicles = listOf(WidgetVehicleSnapshot.from("hyundai:US:driver@example.com", vehicle, status)),
            distanceUnit = DistanceDisplayUnit.KILOMETERS,
            preferRangeOverPercent = true,
        )

        val encoded = WidgetSnapshotJson.encodeToString(original)
        val decoded = WidgetSnapshotJson.decodeFromString<WidgetStateSnapshot>(encoded)
        assertEquals(original, decoded)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun controller_executeCommand_updatesOptimistically_andPersistsSettledState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gateway = FakeBetterBlueGateway()
        val sessions = InMemorySessionRepository()
        val vault = FakeCredentialVault()
        val refresher = RecordingWidgetRefresher()

        val now = 1_800_000_000_000L
        val accountKey = StoredAccount.keyFor(Brand.HYUNDAI, Region.USA, "driver@example.com")
        val vehicle = sampleEvVehicle()
        val initialStatus = sampleEvStatus().copy(lockStatus = "locked", syncDateMs = now - 5_000L)
        gateway.statusToReturn = initialStatus // stale OEM poll right after unlock

        sessions.accountsState = StoredAccountsState(
            activeAccountKey = accountKey,
            accounts = listOf(
                StoredAccount(
                    accountKey = accountKey,
                    brand = Brand.HYUNDAI,
                    region = Region.USA,
                    username = "driver@example.com",
                    staySignedIn = true,
                    encryptedCredentials = vault.encrypt(AccountCredentials("secret", "1234")),
                    authToken = AuthTokenDto("access-ok", "refresh-ok", (now + 3_600_000L).toDouble()),
                ),
            ),
        )

        val store = InMemoryWidgetSnapshotStore(
            WidgetStateSnapshot(
                isSignedIn = true,
                activeAccountKey = accountKey,
                activeVin = vehicle.vin,
                vehicles = listOf(WidgetVehicleSnapshot.from(accountKey, vehicle, initialStatus)),
            ),
        )

        val controller = WidgetVehicleController(
            gateway = gateway,
            sessionRepository = sessions,
            credentialVault = vault,
            snapshotStore = store,
            widgetRefresher = refresher,
            ioDispatcher = dispatcher,
            nowProvider = { now },
        )

        val observedPending = mutableListOf<String?>()
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            store.snapshotFlow.collect { observedPending.add(it.pendingCommandType) }
        }

        val result = controller.executeCommand(vehicle.vin, VehicleCommandDto.unlock())
        collector.cancel()

        assertEquals(WidgetCommandResult.Success, result)
        assertEquals(listOf("unlock"), gateway.sentCommands.map { it.type })
        // Optimistic unlock is preserved even though server returned stale locked status
        assertEquals("unlocked", store.snapshot.activeVehicle?.status?.lockStatus)
        assertNull(store.snapshot.pendingCommandType)
        // Verify reactive snapshotFlow emitted loading ("unlock") and then cleared (null)
        assertTrue("Expected snapshotFlow to emit unlock then null, got: $observedPending", observedPending.contains("unlock"))
        assertNull(observedPending.last())
        assertTrue(refresher.refreshCount >= 2)
    }

    @Test
    fun controller_executeCommand_rollsBackOnApiFailure() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gateway = FakeBetterBlueGateway().apply { failNextCommand = true }
        val sessions = InMemorySessionRepository()
        val vault = FakeCredentialVault()
        val refresher = RecordingWidgetRefresher()

        val now = 1_800_000_000_000L
        val accountKey = StoredAccount.keyFor(Brand.HYUNDAI, Region.USA, "driver@example.com")
        val vehicle = sampleEvVehicle()
        val initialStatus = sampleEvStatus().copy(lockStatus = "locked")

        sessions.accountsState = StoredAccountsState(
            activeAccountKey = accountKey,
            accounts = listOf(
                StoredAccount(
                    accountKey = accountKey,
                    brand = Brand.HYUNDAI,
                    region = Region.USA,
                    username = "driver@example.com",
                    staySignedIn = true,
                    encryptedCredentials = vault.encrypt(AccountCredentials("secret", "1234")),
                    authToken = AuthTokenDto("access-ok", "refresh-ok", (now + 3_600_000L).toDouble()),
                ),
            ),
        )
        val store = InMemoryWidgetSnapshotStore(
            WidgetStateSnapshot(
                isSignedIn = true,
                activeAccountKey = accountKey,
                activeVin = vehicle.vin,
                vehicles = listOf(WidgetVehicleSnapshot.from(accountKey, vehicle, initialStatus)),
            ),
        )

        val controller = WidgetVehicleController(
            gateway = gateway,
            sessionRepository = sessions,
            credentialVault = vault,
            snapshotStore = store,
            widgetRefresher = refresher,
            ioDispatcher = dispatcher,
            nowProvider = { now },
        )

        val result = controller.executeCommand(vehicle.vin, VehicleCommandDto.unlock())
        assertTrue(result is WidgetCommandResult.Failed)
        assertEquals("locked", store.snapshot.activeVehicle?.status?.lockStatus)
        assertNull(store.snapshot.pendingCommandType)
        assertTrue(!store.snapshot.lastErrorMessage.isNullOrBlank())
    }

    @Test
    fun controller_refreshStatus_reauthenticatesExpiredTokenAndFetchesVehicles() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gateway = FakeBetterBlueGateway()
        val sessions = InMemorySessionRepository()
        val vault = FakeCredentialVault()
        val refresher = RecordingWidgetRefresher()

        val now = 1_800_000_000_000L
        val accountKey = StoredAccount.keyFor(Brand.HYUNDAI, Region.USA, "driver@example.com")
        sessions.accountsState = StoredAccountsState(
            activeAccountKey = accountKey,
            accounts = listOf(
                StoredAccount(
                    accountKey = accountKey,
                    brand = Brand.HYUNDAI,
                    region = Region.USA,
                    username = "driver@example.com",
                    staySignedIn = true,
                    encryptedCredentials = vault.encrypt(AccountCredentials("secret", "1234")),
                    authToken = AuthTokenDto("expired", "refresh-old", (now - 10_000L).toDouble()),
                ),
            ),
        )
        val store = InMemoryWidgetSnapshotStore()

        val controller = WidgetVehicleController(
            gateway = gateway,
            sessionRepository = sessions,
            credentialVault = vault,
            snapshotStore = store,
            widgetRefresher = refresher,
            ioDispatcher = dispatcher,
            nowProvider = { now },
        )

        val ok = controller.refreshStatus()
        assertTrue(ok)
        assertTrue(store.snapshot.isSignedIn)
        assertFalse(store.snapshot.isRefreshing)
        assertEquals(1, store.snapshot.vehicles.size)
        assertEquals(82.0, store.snapshot.activeVehicle?.status?.evStatus?.evRange?.percentage)
        assertEquals("access-live-1", sessions.accountsState.accounts.first().authToken?.accessToken)
    }
}
