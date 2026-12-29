package dev.payton.betterblue

import dev.payton.betterblue.bridge.AuthTokenDto
import dev.payton.betterblue.bridge.Brand
import dev.payton.betterblue.bridge.BridgeEvent
import dev.payton.betterblue.bridge.ClimateOptionsDto
import dev.payton.betterblue.bridge.MfaMethod
import dev.payton.betterblue.bridge.Region
import dev.payton.betterblue.bridge.TemperatureDto
import dev.payton.betterblue.bridge.VehicleCommandDto
import dev.payton.betterblue.data.AccountCredentials
import dev.payton.betterblue.data.ClimatePreset
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.data.MaskBrushAction
import dev.payton.betterblue.data.MaskBrushStroke
import dev.payton.betterblue.data.NormalizedCropRect
import dev.payton.betterblue.data.StoredAccount
import dev.payton.betterblue.data.TemperatureDisplayUnit
import dev.payton.betterblue.data.ThemePreference
import dev.payton.betterblue.data.VehicleImageMatcher
import dev.payton.betterblue.data.VehicleTitleStyle
import dev.payton.betterblue.data.computeVisibleCropRect
import dev.payton.betterblue.data.viewportPointToNormalizedImage
import dev.payton.betterblue.ui.AppSection
import dev.payton.betterblue.ui.BetterBlueViewModel
import dev.payton.betterblue.ui.LogFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BetterBlueViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var gateway: FakeBetterBlueGateway
    private lateinit var sessions: InMemorySessionRepository
    private lateinit var vault: FakeCredentialVault
    private lateinit var location: FakeLocationResolver
    private lateinit var network: FakeNetworkMonitor
    private lateinit var carPhotos: FakeCarPhotoProcessor
    private lateinit var viewModel: BetterBlueViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        gateway = FakeBetterBlueGateway()
        sessions = InMemorySessionRepository()
        vault = FakeCredentialVault()
        location = FakeLocationResolver()
        network = FakeNetworkMonitor(true)
        carPhotos = FakeCarPhotoProcessor()
        viewModel = BetterBlueViewModel(gateway, sessions, vault, location, network, carPhotos, testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun init_loadsSwiftRuntimeTroubleshootingAndUpdatesPinRequirement() = runTest {
        advanceUntilIdle()
        val initial = viewModel.uiState.value
        assertNotNull(initial.runtimeStatus)
        assertEquals(142, initial.runtimeStatus?.caCertificateCount)
        assertTrue(initial.troubleshootingMarkdown.contains("Troubleshooting"))
        assertTrue(initial.requiresPin)
        assertTrue(initial.showOnboarding)

        viewModel.selectBrand(Brand.KIA)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.requiresPin)
    }

    @Test
    fun signIn_encryptsCredentialsInVault_loadsVehiclesStatusAndAddress() = runTest {
        advanceUntilIdle()
        viewModel.updateUsername("owner@example.com")
        viewModel.updatePassword("s3cret")
        viewModel.updatePin("1234")
        viewModel.updateStaySignedIn(true)
        viewModel.signIn()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isSignedIn)
        assertFalse(state.showOnboarding)
        assertEquals(AppSection.VEHICLE, state.selectedSection)
        assertEquals("IONIQ 5", state.selectedVehicle?.model)
        assertEquals(82.0, state.selectedStatus?.evStatus?.evRange?.percentage ?: 0.0, 0.01)
        assertEquals("1600 Amphitheatre Pkwy, Mountain View", state.selectedAddress)

        // Device registration rebuilt client
        assertEquals(2, gateway.createdConfigs.size)
        assertNull(gateway.createdConfigs[0].deviceId)
        assertEquals("DEV-REGISTERED-99", gateway.createdConfigs[1].deviceId)

        val saved = sessions.accountsState.accounts.single()
        assertNotNull(saved.encryptedCredentials)
        assertEquals("s3cret", vault.decrypt(saved.encryptedCredentials!!)?.password)
    }

    @Test
    fun autoResume_restoresSavedAccountStraightToVehicleDashboard() = runTest {
        val ciphertext = vault.encrypt(AccountCredentials("savedPass", "9999"))
        val acct = StoredAccount(
            accountKey = StoredAccount.keyFor(Brand.HYUNDAI, Region.USA, "auto@example.com"),
            brand = Brand.HYUNDAI,
            region = Region.USA,
            username = "auto@example.com",
            staySignedIn = true,
            encryptedCredentials = ciphertext,
            deviceId = "DEV-EXIST",
            authToken = AuthTokenDto("tok-valid", "ref-valid", (System.currentTimeMillis() + 3_600_000L).toDouble()),
        )
        sessions.upsertAccount(acct, makeActive = true)

        val resumedVm = BetterBlueViewModel(gateway, sessions, vault, location, network, carPhotos, testDispatcher)
        advanceUntilIdle()

        val state = resumedVm.uiState.value
        assertTrue(state.isSignedIn)
        assertFalse(state.showOnboarding)
        assertEquals("IONIQ 5", state.selectedVehicle?.model)
    }

    @Test
    fun signIn_mfaFlowPersistsRememberMeTokenAndCompletesLogin() = runTest {
        advanceUntilIdle()
        gateway.requireMfaOnLogin = true
        viewModel.selectBrand(Brand.KIA)
        viewModel.updateUsername("kia@example.com")
        viewModel.updatePassword("pass")
        advanceUntilIdle()

        viewModel.signIn()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.mfaChallenge)
        assertFalse(viewModel.uiState.value.isSignedIn)

        viewModel.selectMfaMethod(MfaMethod.SMS)
        viewModel.sendMfaCode()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.mfaCodeSent)

        viewModel.updateMfaCode("654-321")
        assertEquals("654321", viewModel.uiState.value.mfaCode)
        viewModel.submitMfaCode()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNull(state.mfaChallenge)
        assertTrue(state.isSignedIn)
        assertEquals("access-mfa-ok", state.authToken?.accessToken)
        assertEquals("rm-token-verified", sessions.accountsState.accounts.single().rememberMeToken)
    }

    @Test
    fun presets_targetSoc_schedule_trips_surroundView_and_preferencesWorkEndToEnd() = runTest {
        advanceUntilIdle()
        viewModel.updateUsername("owner@example.com")
        viewModel.updatePassword("s3cret")
        viewModel.updatePin("1234")
        viewModel.signIn()
        advanceUntilIdle()

        // Climate presets CRUD & apply
        val customPreset = ClimatePreset(
            id = "custom-1",
            name = "Gym Run",
            options = ClimateOptionsDto(temperature = TemperatureDto("celsius", 21.0), duration = 10),
        )
        viewModel.saveClimatePreset(customPreset)
        viewModel.applyClimatePreset(customPreset)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.preferences.climatePresets.any { it.id == "custom-1" })

        // Target SOC & Off-Peak Schedule
        viewModel.setTargetSoc(80, 90)
        advanceUntilIdle()
        viewModel.setChargingSchedule(23, 0, 7, 0)
        advanceUntilIdle()
        assertEquals(
            listOf("startClimate", "setTargetSOC", "setChargingSchedule"),
            gateway.sentCommands.map { it.type },
        )

        // EV Trips & 360° Surround View
        viewModel.fetchEvTrips()
        viewModel.loadSurroundViewCaptures()
        viewModel.requestNewSurroundViewCapture()
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.selectedTrips.size)
        assertEquals(1, viewModel.uiState.value.selectedSurroundCaptures.size)
        assertEquals(1, gateway.surroundCaptureRequests)

        val unloaded = viewModel.uiState.value.selectedSurroundCaptures.first()
        assertFalse(unloaded.isLoaded)
        viewModel.loadSurroundViewImagery(unloaded)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.selectedSurroundCaptures.first().isLoaded)

        // Preferences & Token rotations
        viewModel.setTemperatureUnit(TemperatureDisplayUnit.CELSIUS)
        viewModel.setDistanceUnit(DistanceDisplayUnit.KILOMETERS)
        viewModel.setThemePreference(ThemePreference.DARK)
        gateway.emitEvent(BridgeEvent.RememberMeTokenRotated("rotated-rm-2"))
        gateway.emitEvent(BridgeEvent.RefreshTokenRotated("rotated-ref-2"))
        advanceUntilIdle()

        assertEquals(TemperatureDisplayUnit.CELSIUS, sessions.preferences.temperatureUnit)
        assertEquals(DistanceDisplayUnit.KILOMETERS, sessions.preferences.distanceUnit)
        assertEquals(ThemePreference.DARK, sessions.preferences.themePreference)
        assertEquals("rotated-rm-2", sessions.accountsState.accounts.single().rememberMeToken)
        assertEquals("rotated-ref-2", sessions.accountsState.accounts.single().refreshToken)

        viewModel.setLogFilter(LogFilter.COMMANDS)
        assertEquals(3, viewModel.uiState.value.filteredHttpLogs.size)
        assertTrue(viewModel.buildExportableLogsJson().contains("sendCommand"))
    }

    @Test
    fun temperatureFormatting_handlesMislabeledOemFahrenheitAsCelsius() {
        // Real OEM quirk: US server sends 77 with unit=0 (parsed as celsius) -> must not show 171°F
        assertEquals("77°F", TemperatureDisplayUnit.FAHRENHEIT.format(77.0, "celsius"))
        assertEquals("25°C", TemperatureDisplayUnit.CELSIUS.format(77.0, "celsius"))
        // Normal conversions remain accurate
        assertEquals("72°F", TemperatureDisplayUnit.FAHRENHEIT.format(22.0, "celsius"))
        assertEquals("22°C", TemperatureDisplayUnit.CELSIUS.format(72.0, "fahrenheit"))
        assertEquals("72°F", TemperatureDisplayUnit.FAHRENHEIT.format(72.0, "fahrenheit"))
    }

    @Test
    fun vehicleImageMatcher_mapsPopularHyundaiKiaGenesisModels() {
        assertEquals(R.drawable.car_ev_crossover, VehicleImageMatcher.resolveDrawableRes("IONIQ 5", "electric"))
        assertEquals(R.drawable.car_ev_crossover, VehicleImageMatcher.resolveDrawableRes("EV6", "electric"))
        assertEquals(R.drawable.car_ev_sedan, VehicleImageMatcher.resolveDrawableRes("IONIQ 6", "electric"))
        assertEquals(R.drawable.car_suv, VehicleImageMatcher.resolveDrawableRes("Palisade", "gas"))
        assertEquals(R.drawable.car_suv, VehicleImageMatcher.resolveDrawableRes("EV9", "electric"))
        assertEquals(R.drawable.car_sedan, VehicleImageMatcher.resolveDrawableRes("Sonata", "gas"))
    }

    @Test
    fun computeVisibleCropRect_mapsPanAndZoomAccurately() {
        // Unzoomed 16:9 image in 16:9 viewport -> full image
        val full = computeVisibleCropRect(
            imageWidth = 1600,
            imageHeight = 900,
            viewportWidth = 320f,
            viewportHeight = 180f,
            scale = 1f,
            offsetX = 0f,
            offsetY = 0f,
            fitInside = false,
        )
        assertTrue(full.isFullImage)

        // 2x centered zoom -> center 50% crop [0.25..0.75]
        val zoomed = computeVisibleCropRect(
            imageWidth = 1600,
            imageHeight = 900,
            viewportWidth = 320f,
            viewportHeight = 180f,
            scale = 2f,
            offsetX = 0f,
            offsetY = 0f,
            fitInside = false,
        )
        assertEquals(0.25f, zoomed.left, 0.005f)
        assertEquals(0.75f, zoomed.right, 0.005f)
        assertEquals(0.25f, zoomed.top, 0.005f)
        assertEquals(0.75f, zoomed.bottom, 0.005f)

        // Panning right reveals more of the left half of the photo
        val panned = computeVisibleCropRect(
            imageWidth = 1600,
            imageHeight = 900,
            viewportWidth = 320f,
            viewportHeight = 180f,
            scale = 2f,
            offsetX = 80f,
            offsetY = 0f,
            fitInside = false,
        )
        assertEquals(0.125f, panned.left, 0.005f)
        assertEquals(0.625f, panned.right, 0.005f)

        // Brush pointer mapping matches exact zoomed/panned coordinates
        val centerPt = viewportPointToNormalizedImage(
            vx = 160f,
            vy = 90f,
            imageWidth = 1600,
            imageHeight = 900,
            viewportWidth = 320f,
            viewportHeight = 180f,
            scale = 2f,
            offsetX = 0f,
            offsetY = 0f,
            fitInside = false,
        )
        assertNotNull(centerPt)
        assertEquals(0.5f, centerPt!!.first, 0.005f)
        assertEquals(0.5f, centerPt.second, 0.005f)

        val topLeftZoomed = viewportPointToNormalizedImage(
            vx = 0f,
            vy = 0f,
            imageWidth = 1600,
            imageHeight = 900,
            viewportWidth = 320f,
            viewportHeight = 180f,
            scale = 2f,
            offsetX = 0f,
            offsetY = 0f,
            fitInside = false,
        )
        assertNotNull(topLeftZoomed)
        assertEquals(0.25f, topLeftZoomed!!.first, 0.005f)
        assertEquals(0.25f, topLeftZoomed.second, 0.005f)
    }

    @Test
    fun customCarPhoto_selectCropRemoveBgSaveAndReset_workEndToEnd() = runTest {
        advanceUntilIdle()
        val vin = "KM8KRDAF5PU000123"
        val fakeUri = "content://media/picker/0/photo/1"

        // Step 1: Select photo from gallery -> opens draft editor without saving yet
        viewModel.startCarPhotoEditFromUri(vin, fakeUri)
        advanceUntilIdle()
        assertNull(sessions.preferences.customCarPhotos[vin])
        val draft = viewModel.uiState.value.carPhotoDraft
        assertNotNull(draft)
        assertEquals("/tmp/car_photos/${vin}_draft.jpg", draft!!.sourcePath)
        assertFalse(draft.removeBackground)

        // Step 2: Crop & toggle Remove Background inside editor -> segments cropped area
        val userCrop = NormalizedCropRect(0.15f, 0.2f, 0.85f, 0.8f)
        viewModel.toggleDraftRemoveBackground(enabled = true, cropRect = userCrop)
        advanceUntilIdle()
        val cutoutDraft = viewModel.uiState.value.carPhotoDraft!!
        assertTrue(cutoutDraft.removeBackground)
        assertEquals("/tmp/car_photos/${vin}_draft_cutout.png", cutoutDraft.activePreviewPath)
        assertEquals(1, carPhotos.removedBgCalls)
        assertEquals(userCrop, carPhotos.lastRemoveBgCropRect)

        // Step 3: Touch up with Erase + Restore brush strokes and Save -> commits edited cutout and closes editor
        val touchUpStrokes = listOf(
            MaskBrushStroke(MaskBrushAction.ERASE, 0.04f, listOf(0.1f to 0.1f, 0.2f to 0.15f)),
            MaskBrushStroke(MaskBrushAction.RESTORE, 0.03f, listOf(0.5f to 0.5f)),
        )
        viewModel.commitCarPhotoDraft(NormalizedCropRect(), touchUpStrokes)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.carPhotoDraft)
        assertEquals(touchUpStrokes, carPhotos.lastMaskStrokes)
        val saved = sessions.preferences.customCarPhotos[vin]
        assertNotNull(saved)
        assertTrue(saved!!.removeBackground)
        assertEquals("/tmp/car_photos/${vin}_cutout.png", saved.activePath)

        // Step 4: Re-edit existing photo, turn background removal OFF, save with crop
        viewModel.startCarPhotoEditExisting(vin)
        assertNotNull(viewModel.uiState.value.carPhotoDraft)
        viewModel.toggleDraftRemoveBackground(enabled = false)
        viewModel.commitCarPhotoDraft(userCrop)
        advanceUntilIdle()
        val savedOrig = sessions.preferences.customCarPhotos[vin]!!
        assertFalse(savedOrig.removeBackground)
        assertEquals("/tmp/car_photos/${vin}_orig.jpg", savedOrig.activePath)
        assertEquals(userCrop, carPhotos.lastCropRect)

        // Step 5: Cancelling a new draft discards temp files without altering saved photo
        viewModel.startCarPhotoEditFromUri(vin, fakeUri)
        advanceUntilIdle()
        viewModel.cancelCarPhotoDraft()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.carPhotoDraft)
        assertEquals(listOf(vin), carPhotos.discardedVins)
        assertEquals(savedOrig.originalPath, sessions.preferences.customCarPhotos[vin]?.originalPath)

        // Step 6: Reset restores bundled studio render and deletes files
        viewModel.resetCustomCarPhoto(vin)
        advanceUntilIdle()
        assertNull(sessions.preferences.customCarPhotos[vin])
        assertEquals(listOf(vin), carPhotos.deletedVins)

        // Hiding & restoring 360° Surround View persists per VIN
        viewModel.setSurroundViewHidden(vin, hidden = true)
        advanceUntilIdle()
        assertTrue(vin in sessions.preferences.hiddenSurroundViewVins)

        viewModel.setSurroundViewHidden(vin, hidden = false)
        advanceUntilIdle()
        assertFalse(vin in sessions.preferences.hiddenSurroundViewVins)

        // Toggling % / range display priority persists in preferences
        assertFalse(sessions.preferences.preferRangeOverPercent)
        viewModel.toggleChargeStatPriority()
        advanceUntilIdle()
        assertTrue(sessions.preferences.preferRangeOverPercent)

        // Biometric to Confirm setting persists in preferences
        assertFalse(sessions.preferences.biometricToConfirm)
        viewModel.setBiometricToConfirm(true)
        advanceUntilIdle()
        assertTrue(sessions.preferences.biometricToConfirm)

        // Vehicle title style easter egg cycles through all 5 styles and wraps back to NORMAL
        assertEquals(VehicleTitleStyle.NORMAL, sessions.preferences.vehicleTitleStyle)
        val expectedOrder = listOf(
            VehicleTitleStyle.BOLD_CONDENSED,
            VehicleTitleStyle.THIN_CONDENSED,
            VehicleTitleStyle.BOLD_EXPANDED_ROUNDED,
            VehicleTitleStyle.THIN_EXPANDED_SHARP,
            VehicleTitleStyle.NORMAL,
        )
        expectedOrder.forEach { expected ->
            viewModel.cycleVehicleTitleStyle()
            advanceUntilIdle()
            assertEquals(expected, sessions.preferences.vehicleTitleStyle)
        }
    }

    @Test
    fun commands_updateStateOptimisticallyWithoutAcceptedBanner_andRollbackOnError() = runTest {
        advanceUntilIdle()
        viewModel.updateUsername("owner@example.com")
        viewModel.updatePassword("s3cret")
        viewModel.updatePin("1234")
        viewModel.signIn()
        advanceUntilIdle()

        assertEquals("locked", viewModel.uiState.value.selectedStatus?.lockStatus)
        assertFalse(viewModel.uiState.value.selectedStatus?.climateStatus?.airControlOn == true)

        // Unlock updates optimistically, keeps state even if a stale cached refresh arrives with newer wall-clock lastUpdatedMs
        viewModel.sendCommand(VehicleCommandDto.unlock(), "Unlock")
        advanceUntilIdle()
        assertEquals("unlocked", viewModel.uiState.value.selectedStatus?.lockStatus)
        assertNull(viewModel.uiState.value.statusBanner)

        // Simulate real OEM cloud cache lag: refresh returns old syncDateMs & "locked", with wall-clock lastUpdatedMs bumped
        gateway.statusToReturn = sampleEvStatus().copy(
            lastUpdatedMs = System.currentTimeMillis() + 5_000L,
            lockStatus = "locked",
        )
        viewModel.refreshSelectedVehicleStatus(cached = true)
        advanceUntilIdle()
        assertEquals("unlocked", viewModel.uiState.value.selectedStatus?.lockStatus)

        // Start climate updates optimistically
        viewModel.sendCommand(
            VehicleCommandDto.startClimate(ClimateOptionsDto(temperature = TemperatureDto("fahrenheit", 74.0))),
            "Climate (74°F)",
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.selectedStatus?.climateStatus?.airControlOn == true)
        assertNull(viewModel.uiState.value.statusBanner)

        // Failed command rolls back optimistic state cleanly
        gateway.failNextCommand = true
        viewModel.sendCommand(VehicleCommandDto.lock(), "Lock")
        advanceUntilIdle()
        assertEquals("unlocked", viewModel.uiState.value.selectedStatus?.lockStatus)
        assertNotNull(viewModel.uiState.value.errorCard)
    }
}
