package dev.payton.betterblue

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.payton.betterblue.bridge.AndroidCertStore
import dev.payton.betterblue.bridge.AuthTokenDto
import dev.payton.betterblue.bridge.Brand
import dev.payton.betterblue.bridge.Region
import dev.payton.betterblue.data.AccountCredentials
import dev.payton.betterblue.data.AppPreferences
import dev.payton.betterblue.data.CachedAccountSnapshot
import dev.payton.betterblue.data.CachedAddress
import dev.payton.betterblue.data.FileLaunchCacheStore
import dev.payton.betterblue.data.LaunchCacheSnapshot
import dev.payton.betterblue.data.StoredAccount
import dev.payton.betterblue.data.ThemePreference
import dev.payton.betterblue.ui.BetterBlueApp
import dev.payton.betterblue.ui.BetterBlueViewModel
import dev.payton.betterblue.ui.theme.BetterBlueTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class StartupCachingTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun fileLaunchCacheStore_atomicRoundTrip_andCorruptedJsonFallback() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fileName = "test_launch_cache_roundtrip.json"
        val store = FileLaunchCacheStore(context, fileName = fileName)
        store.clear()

        assertNull(store.peekSync())

        val vehicle = sampleEvVehicle()
        val status = sampleEvStatus()
        val acctKey = StoredAccount.keyFor(Brand.HYUNDAI, Region.USA, "disk@example.com")
        val saved = LaunchCacheSnapshot(
            activeAccountKey = acctKey,
            preferences = AppPreferences(themePreference = ThemePreference.DARK),
            accounts = mapOf(
                acctKey to CachedAccountSnapshot(
                    accountKey = acctKey,
                    brand = Brand.HYUNDAI,
                    region = Region.USA,
                    username = "disk@example.com",
                    staySignedIn = true,
                    hasPersistentAuth = true,
                    authTokenExpiresAtMs = 1_900_000_000_000L,
                    vehicles = listOf(vehicle),
                    selectedVin = vehicle.vin,
                    vehiclesUpdatedAtMs = 1_800_000_000_000L,
                    statusesByVin = mapOf(vehicle.vin to status),
                    addressesByVin = mapOf(
                        vehicle.vin to CachedAddress("1600 Amphitheatre Pkwy", 37.4220, -122.0841),
                    ),
                    tripsByVin = mapOf(vehicle.vin to listOf(sampleEvTrip())),
                    optionalFeatures = setOf("evTripSummary", "surroundView"),
                ),
            ),
        )
        store.save(saved)

        // Fresh store instance reads back from disk atomically
        val coldStore = FileLaunchCacheStore(context, fileName = fileName)
        val loaded = coldStore.peekSync()
        assertNotNull(loaded)
        assertEquals(acctKey, loaded?.activeAccountKey)
        assertEquals(ThemePreference.DARK, loaded?.preferences?.themePreference)
        assertEquals("IONIQ 5", loaded?.activeAccount?.vehicles?.single()?.model)
        assertEquals(82.0, loaded?.activeAccount?.statusesByVin?.get(vehicle.vin)?.evStatus?.evRange?.percentage ?: 0.0, 0.01)
        assertEquals("1600 Amphitheatre Pkwy", loaded?.activeAccount?.addressesByVin?.get(vehicle.vin)?.address)

        // Corrupted JSON file falls back gracefully to null without throwing
        val dir = context.noBackupFilesDir ?: context.filesDir
        File(dir, fileName).writeText("{corrupted-json", Charsets.UTF_8)
        val corruptedStore = FileLaunchCacheStore(context, fileName = fileName)
        assertNull(corruptedStore.peekSync())

        corruptedStore.clear()
    }

    @Test
    fun androidCertStore_cachesPemBundle_andInvalidatesOnFingerprintOrTtl() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pemFile = File(context.cacheDir, "bbk_android_cacerts.pem")
        val metaFile = File(context.cacheDir, "bbk_android_cacerts.meta")
        pemFile.delete()
        metaFile.delete()

        var nowMs = 1_800_000_000_000L
        var fp = "build-fp-1|2026-10-05"

        val first = AndroidCertStore.exportTrustedRootsPem(
            context = context,
            nowProvider = { nowMs },
            fingerprintProvider = { fp },
        )
        assertTrue(File(first.path).exists())
        assertTrue(first.certificateCount > 0)

        // Pin lastModified to a sentinel so we can prove the cache hit skips rewriting the PEM
        val sentinelMtime = 1_700_000_000_000L
        pemFile.setLastModified(sentinelMtime)

        nowMs += 60_000L // +1 minute (within 24h TTL, same fingerprint) -> cache HIT
        val second = AndroidCertStore.exportTrustedRootsPem(
            context = context,
            nowProvider = { nowMs },
            fingerprintProvider = { fp },
        )
        assertEquals(first.certificateCount, second.certificateCount)
        assertEquals(sentinelMtime, pemFile.lastModified())

        // Fingerprint changes -> cache MISS & rewrite
        fp = "build-fp-2|2026-11-05"
        AndroidCertStore.exportTrustedRootsPem(
            context = context,
            nowProvider = { nowMs },
            fingerprintProvider = { fp },
        )
        assertTrue(pemFile.lastModified() != sentinelMtime)

        // TTL expires (>24h) -> cache MISS & rewrite
        pemFile.setLastModified(sentinelMtime)
        nowMs += AndroidCertStore.CACHE_TTL_MS + 1_000L
        AndroidCertStore.exportTrustedRootsPem(
            context = context,
            nowProvider = { nowMs },
            fingerprintProvider = { fp },
        )
        assertTrue(pemFile.lastModified() != sentinelMtime)
    }

    @Test
    fun cachedColdLaunch_rendersVehiclePageImmediatelyWhileNetworkAuthSuspended() {
        val nowMs = 1_800_000_000_000L
        val gateway = FakeBetterBlueGateway()
        val sessions = InMemorySessionRepository()
        val vault = FakeCredentialVault()
        val location = FakeLocationResolver()
        val network = FakeNetworkMonitor(true)

        val vehicle = sampleEvVehicle()
        val status = sampleEvStatus().copy(lastUpdatedMs = nowMs - 120_000L)
        val acctKey = StoredAccount.keyFor(Brand.HYUNDAI, Region.USA, "instant@example.com")
        val enc = vault.encrypt(AccountCredentials("pass", "1234"))
        sessions.accountsState = dev.payton.betterblue.data.StoredAccountsState(
            activeAccountKey = acctKey,
            accounts = listOf(
                StoredAccount(
                    accountKey = acctKey,
                    brand = Brand.HYUNDAI,
                    region = Region.USA,
                    username = "instant@example.com",
                    staySignedIn = true,
                    encryptedCredentials = enc,
                    deviceId = "DEV-INSTANT",
                    authToken = AuthTokenDto("expired", "ref-1", (nowMs - 5_000L).toDouble()),
                ),
            ),
        )
        val launchCache = InMemoryLaunchCacheStore(
            LaunchCacheSnapshot(
                activeAccountKey = acctKey,
                accounts = mapOf(
                    acctKey to CachedAccountSnapshot(
                        accountKey = acctKey,
                        brand = Brand.HYUNDAI,
                        region = Region.USA,
                        username = "instant@example.com",
                        staySignedIn = true,
                        hasPersistentAuth = true,
                        vehicles = listOf(vehicle),
                        selectedVin = vehicle.vin,
                        vehiclesUpdatedAtMs = nowMs - 10_000L,
                        statusesByVin = mapOf(vehicle.vin to status),
                    ),
                ),
            ),
        )

        // Hold network login indefinitely to prove Frame 0 opens straight to the cached Vehicle Page
        val loginGate = CompletableDeferred<Unit>()
        gateway.loginGate = loginGate

        val vm = BetterBlueViewModel(
            gateway = gateway,
            sessionRepository = sessions,
            credentialVault = vault,
            locationResolver = location,
            networkMonitor = network,
            ioDispatcher = Dispatchers.Unconfined,
            launchCacheStore = launchCache,
            nowProvider = { nowMs },
        )

        composeRule.setContent {
            BetterBlueTheme {
                BetterBlueApp(
                    viewModel = vm,
                    windowLayoutInfo = null,
                    onExportLogs = {},
                    onPrintSummary = { _, _ -> },
                    onOpenInMaps = { _, _, _ -> },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hero_car_showcase").assertIsDisplayed()
        composeRule.onAllNodesWithText("82%")[0].assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("onboarding_screen").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("vehicle_cockpit_skeleton").fetchSemanticsNodes().size)

        loginGate.complete(Unit)
    }

    @Test
    fun uncachedVehicleRefresh_showsSkeletonInsteadOfBlankLoadingScreen() {
        val nowMs = 1_800_000_000_000L
        val gateway = FakeBetterBlueGateway()
        val sessions = InMemorySessionRepository()
        val vault = FakeCredentialVault()
        val location = FakeLocationResolver()
        val network = FakeNetworkMonitor(true)

        val acctKey = StoredAccount.keyFor(Brand.HYUNDAI, Region.USA, "skeleton@example.com")
        val enc = vault.encrypt(AccountCredentials("pass", "1234"))
        sessions.accountsState = dev.payton.betterblue.data.StoredAccountsState(
            activeAccountKey = acctKey,
            accounts = listOf(
                StoredAccount(
                    accountKey = acctKey,
                    brand = Brand.HYUNDAI,
                    region = Region.USA,
                    username = "skeleton@example.com",
                    staySignedIn = true,
                    encryptedCredentials = enc,
                    deviceId = "DEV-SKEL",
                    authToken = AuthTokenDto("tok-ok", "ref-1", (nowMs + 3_600_000L).toDouble()),
                ),
            ),
        )

        // Hold fetchVehicles so we can assert the skeleton is rendered instead of "Loading your vehicles…"
        val vehiclesGate = CompletableDeferred<Unit>()
        gateway.fetchVehiclesGate = vehiclesGate

        val vm = BetterBlueViewModel(
            gateway = gateway,
            sessionRepository = sessions,
            credentialVault = vault,
            locationResolver = location,
            networkMonitor = network,
            ioDispatcher = Dispatchers.Unconfined,
            launchCacheStore = InMemoryLaunchCacheStore(null),
            nowProvider = { nowMs },
        )

        composeRule.setContent {
            BetterBlueTheme {
                BetterBlueApp(
                    viewModel = vm,
                    windowLayoutInfo = null,
                    onExportLogs = {},
                    onPrintSummary = { _, _ -> },
                    onOpenInMaps = { _, _, _ -> },
                )
            }
        }
        composeRule.waitForIdle()

        // Skeleton shown, zero onboarding flash, zero old "Loading your vehicles…" screen!
        composeRule.onNodeWithTag("vehicle_cockpit_skeleton").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("onboarding_screen").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Loading your vehicles…").fetchSemanticsNodes().size)

        // Release fetchVehicles -> smoothly swaps to the real hero vehicle dashboard!
        vehiclesGate.complete(Unit)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("hero_car_showcase").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("hero_car_showcase").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("vehicle_cockpit_skeleton").fetchSemanticsNodes().size)
    }
}
