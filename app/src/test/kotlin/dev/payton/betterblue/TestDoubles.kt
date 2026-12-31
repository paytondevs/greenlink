package dev.payton.betterblue

import android.app.Activity
import androidx.fragment.app.FragmentActivity
import dev.payton.betterblue.assistant.AssistantShortcutPublisher
import dev.payton.betterblue.bridge.APIErrorDto
import dev.payton.betterblue.bridge.AuthTokenDto
import dev.payton.betterblue.bridge.BetterBlueApiException
import dev.payton.betterblue.bridge.BetterBlueGateway
import dev.payton.betterblue.bridge.Brand
import dev.payton.betterblue.bridge.BridgeEvent
import dev.payton.betterblue.bridge.ClientConfigDto
import dev.payton.betterblue.bridge.ClimateStatusDto
import dev.payton.betterblue.bridge.DistanceDto
import dev.payton.betterblue.bridge.DoorStatusDto
import dev.payton.betterblue.bridge.EvStatusDto
import dev.payton.betterblue.bridge.EvTripSummaryDto
import dev.payton.betterblue.bridge.FuelRangeDto
import dev.payton.betterblue.bridge.HttpLogDto
import dev.payton.betterblue.bridge.LocationDto
import dev.payton.betterblue.bridge.MfaMethod
import dev.payton.betterblue.bridge.PlatformInfoDto
import dev.payton.betterblue.bridge.Region
import dev.payton.betterblue.bridge.RuntimeStatus
import dev.payton.betterblue.bridge.SurroundViewCaptureDto
import dev.payton.betterblue.bridge.SurroundViewTileDto
import dev.payton.betterblue.bridge.TemperatureDto
import dev.payton.betterblue.bridge.TirePressureWarningDto
import dev.payton.betterblue.bridge.VehicleCommandDto
import dev.payton.betterblue.bridge.VehicleDto
import dev.payton.betterblue.bridge.VehicleStatusDto
import dev.payton.betterblue.bridge.VerifyMfaResponseDto
import dev.payton.betterblue.data.AccountCredentials
import dev.payton.betterblue.data.AppPreferences
import dev.payton.betterblue.data.BiometricConfirmer
import dev.payton.betterblue.data.CarPhotoProcessor
import dev.payton.betterblue.data.CredentialVault
import dev.payton.betterblue.data.CustomCarPhoto
import dev.payton.betterblue.data.CutoutPreviewResult
import dev.payton.betterblue.data.LaunchCacheSnapshot
import dev.payton.betterblue.data.LaunchCacheStore
import dev.payton.betterblue.data.LocationAddressResolver
import dev.payton.betterblue.data.MaskBrushAction
import dev.payton.betterblue.data.MaskBrushStroke
import dev.payton.betterblue.data.NetworkStatusMonitor
import dev.payton.betterblue.data.NormalizedCropRect
import dev.payton.betterblue.data.SessionRepository
import dev.payton.betterblue.data.StoredAccount
import dev.payton.betterblue.data.StoredAccountsState
import dev.payton.betterblue.data.VehicleSummaryPrinter
import dev.payton.betterblue.widget.WidgetRefresher
import dev.payton.betterblue.widget.WidgetSnapshotStore
import dev.payton.betterblue.widget.WidgetStateSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeBetterBlueGateway : BetterBlueGateway {
    private val _events = MutableSharedFlow<BridgeEvent>(extraBufferCapacity = 64)
    override val events: SharedFlow<BridgeEvent> = _events.asSharedFlow()

    var createdConfigs = mutableListOf<ClientConfigDto>()
    var sentCommands = mutableListOf<VehicleCommandDto>()
    var requireMfaOnLogin = false
    var nextDeviceId = "DEV-REGISTERED-99"
    var vehiclesToReturn = listOf(sampleEvVehicle())
    var statusToReturn = sampleEvStatus()
    var tripsToReturn = listOf(sampleEvTrip())
    var surroundCapturesToReturn = listOf(sampleSurroundCapture(loaded = false))
    var surroundCaptureRequests = 0
    var failNextCommand = false
    var lastCachedFlag: Boolean? = null
    var loginCalls = 0
    var fetchVehiclesCalls = 0
    var fetchStatusCalls = 0
    var failNextLoginWithError: Throwable? = null
    var failNextStatusWithError: Throwable? = null
    var loginGate: CompletableDeferred<Unit>? = null
    var fetchVehiclesGate: CompletableDeferred<Unit>? = null

    private var handleSeq = 10L

    fun emitEvent(event: BridgeEvent) {
        _events.tryEmit(event)
    }

    override fun initialize(): RuntimeStatus = RuntimeStatus(
        platformInfo = PlatformInfoDto(
            library = "BetterBlueKit",
            operatingSystem = "android",
            architecture = "x86_64",
            caBundlePath = "/cache/bbk_android_cacerts.pem",
        ),
        caCertificateCount = 142,
        nativeLoaded = true,
    )

    override fun troubleshootingMarkdown(): String =
        "# BetterBlue Troubleshooting\n\nCheck PIN and vehicle modem signal."

    override fun supportedRegions(brand: Brand): List<Region> = when (brand) {
        Brand.HYUNDAI -> listOf(Region.USA, Region.CANADA, Region.EUROPE, Region.AUSTRALIA)
        Brand.KIA -> listOf(Region.USA, Region.CANADA, Region.EUROPE)
        Brand.GENESIS -> listOf(Region.USA, Region.CANADA, Region.EUROPE)
    }

    override fun betaRegions(brand: Brand): Set<Region> = when (brand) {
        Brand.GENESIS -> setOf(Region.USA, Region.CANADA, Region.EUROPE)
        else -> setOf(Region.CANADA, Region.EUROPE)
    }

    override fun requiresPin(brand: Brand, region: Region): Boolean =
        !(brand == Brand.KIA && region == Region.USA)

    override fun createClient(config: ClientConfigDto): Long {
        createdConfigs.add(config)
        return handleSeq++
    }

    override fun destroyClient(handle: Long) = Unit

    override fun optionalFeatures(handle: Long): Set<String> =
        setOf("mfa", "evTripSummary", "chargingSchedule", "surroundView", "surroundViewCapture")

    override suspend fun registerDevice(handle: Long): String = nextDeviceId

    override suspend fun login(handle: Long): AuthTokenDto {
        loginCalls++
        loginGate?.await()
        failNextLoginWithError?.let { err ->
            failNextLoginWithError = null
            throw err
        }
        emitEvent(
            BridgeEvent.HttpLog(
                HttpLogDto(
                    id = "log-login-1",
                    timestampMs = System.currentTimeMillis(),
                    accountId = "acc-1",
                    requestType = "login",
                    requestTypeDisplayName = "Login",
                    method = "POST",
                    url = "https://api.example.test/login",
                    responseStatus = 200,
                    duration = 0.24,
                    isSuccess = true,
                    statusText = "200",
                ),
            ),
        )
        if (requireMfaOnLogin) {
            throw BetterBlueApiException(
                APIErrorDto(
                    message = "Multi-Factor Authentication Required",
                    apiName = "KiaUSA",
                    errorType = "requiresMFA",
                    displayLabel = "Verification Required",
                    userInfo = mapOf(
                        "xid" to "xid-abc",
                        "otpKey" to "otp-def",
                        "hasEmail" to "true",
                        "hasPhone" to "true",
                        "email" to "u***@example.com",
                        "phone" to "***-***-1234",
                    ),
                ),
            )
        }
        return AuthTokenDto(
            accessToken = "access-live-1",
            refreshToken = "refresh-live-1",
            expiresAt = (System.currentTimeMillis() + 3_600_000L).toDouble(),
        )
    }

    override suspend fun sendMfaCode(handle: Long, xid: String, otpKey: String, method: MfaMethod) = Unit

    override suspend fun verifyMfaCode(
        handle: Long,
        xid: String,
        otpKey: String,
        code: String,
    ): VerifyMfaResponseDto = VerifyMfaResponseDto(
        rememberMeToken = "rm-token-verified",
        sid = "sid-verified",
    )

    override suspend fun completeMfaLogin(
        handle: Long,
        sid: String,
        rmToken: String,
    ): AuthTokenDto = AuthTokenDto(
        accessToken = "access-mfa-ok",
        refreshToken = "refresh-mfa-ok",
        expiresAt = (System.currentTimeMillis() + 3_600_000L).toDouble(),
    )

    override suspend fun fetchVehicles(handle: Long, authToken: AuthTokenDto): List<VehicleDto> {
        fetchVehiclesCalls++
        fetchVehiclesGate?.await()
        return vehiclesToReturn
    }

    override suspend fun fetchVehicleStatus(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
        cached: Boolean,
    ): VehicleStatusDto {
        fetchStatusCalls++
        lastCachedFlag = cached
        failNextStatusWithError?.let { err ->
            failNextStatusWithError = null
            throw err
        }
        return statusToReturn
    }

    override suspend fun sendCommand(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
        command: VehicleCommandDto,
    ) {
        if (failNextCommand) {
            failNextCommand = false
            throw BetterBlueApiException(
                APIErrorDto(
                    message = "Vehicle did not respond",
                    errorType = "general",
                    displayLabel = "Command Failed",
                ),
            )
        }
        sentCommands.add(command)
        emitEvent(
            BridgeEvent.HttpLog(
                HttpLogDto(
                    id = "log-cmd-${sentCommands.size}",
                    timestampMs = System.currentTimeMillis(),
                    accountId = vehicle.accountId,
                    requestType = "sendCommand",
                    requestTypeDisplayName = "Send Command",
                    method = "POST",
                    url = "https://api.example.test/command",
                    responseStatus = 200,
                    duration = 0.51,
                    isSuccess = true,
                    statusText = "200",
                    vin = vehicle.vin,
                ),
            ),
        )
    }

    override suspend fun fetchEvTripSummary(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    ): List<EvTripSummaryDto> = tripsToReturn

    override suspend fun requestSurroundViewCapture(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    ) {
        surroundCaptureRequests++
    }

    override suspend fun fetchSurroundViewCaptures(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    ): List<SurroundViewCaptureDto> = surroundCapturesToReturn

    override suspend fun fetchSurroundViewImagery(
        handle: Long,
        capture: SurroundViewCaptureDto,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    ): SurroundViewCaptureDto = sampleSurroundCapture(loaded = true).copy(id = capture.id)
}

class InMemorySessionRepository : SessionRepository {
    var accountsState = StoredAccountsState()
    var preferences = AppPreferences()

    override suspend fun loadAccountsState(): StoredAccountsState = accountsState

    override suspend fun upsertAccount(account: StoredAccount, makeActive: Boolean): StoredAccountsState {
        val updated = accountsState.accounts.filterNot { it.accountKey == account.accountKey } + account
        accountsState = accountsState.copy(
            activeAccountKey = if (makeActive) account.accountKey else accountsState.activeAccountKey,
            accounts = updated,
        )
        return accountsState
    }

    override suspend fun setActiveAccount(accountKey: String?): StoredAccountsState {
        accountsState = accountsState.copy(activeAccountKey = accountKey)
        return accountsState
    }

    override suspend fun removeAccount(accountKey: String): StoredAccountsState {
        val remaining = accountsState.accounts.filterNot { it.accountKey == accountKey }
        val nextActive = if (accountsState.activeAccountKey == accountKey) {
            remaining.firstOrNull()?.accountKey
        } else {
            accountsState.activeAccountKey
        }
        accountsState = StoredAccountsState(activeAccountKey = nextActive, accounts = remaining)
        return accountsState
    }

    override suspend fun loadPreferences(): AppPreferences = preferences

    override suspend fun savePreferences(preferences: AppPreferences) {
        this.preferences = preferences
    }
}

class FakeCredentialVault : CredentialVault {
    private val map = mutableMapOf<String, AccountCredentials>()
    private var seq = 1
    var encryptCalls = 0
    var decryptCalls = 0

    override fun encrypt(credentials: AccountCredentials): String {
        encryptCalls++
        val token = "enc-${seq++}"
        map[token] = credentials
        return token
    }

    override fun decrypt(ciphertext: String): AccountCredentials? {
        decryptCalls++
        return map[ciphertext]
    }
}

class FakeLocationResolver(
    var addressToReturn: String? = "1600 Amphitheatre Pkwy, Mountain View",
) : LocationAddressResolver {
    var resolveCalls = 0
    override suspend fun resolveAddress(latitude: Double, longitude: Double): String? {
        resolveCalls++
        return addressToReturn
    }
}

class InMemoryLaunchCacheStore(
    initial: LaunchCacheSnapshot? = null,
) : LaunchCacheStore {
    var snapshot: LaunchCacheSnapshot? = initial
    var saveCount: Int = 0

    override fun peekSync(): LaunchCacheSnapshot? = snapshot
    override fun preload(): LaunchCacheSnapshot? = snapshot
    override fun save(snapshot: LaunchCacheSnapshot) {
        this.snapshot = snapshot
        saveCount++
    }
    override fun clear() {
        snapshot = null
    }
}

class FakeNetworkMonitor(initialOnline: Boolean = true) : NetworkStatusMonitor {
    private val _online = MutableStateFlow(initialOnline)
    override val isOnline: StateFlow<Boolean> = _online.asStateFlow()
    fun setOnline(online: Boolean) {
        _online.value = online
    }
    override fun stop() = Unit
}

class RecordingSummaryPrinter : VehicleSummaryPrinter {
    var lastActivity: Activity? = null
    var lastVehicle: VehicleDto? = null
    override fun printSummary(activity: Activity, vehicle: VehicleDto, status: VehicleStatusDto?) {
        lastActivity = activity
        lastVehicle = vehicle
    }
}

class FakeCarPhotoProcessor : CarPhotoProcessor {
    var shouldFailBackgroundRemoval = false
    var removedBgCalls = 0
    var lastCropRect: NormalizedCropRect? = null
    var lastRemoveBgCropRect: NormalizedCropRect? = null
    var lastMaskStrokes: List<MaskBrushStroke> = emptyList()
    var discardedVins = mutableListOf<String>()
    var deletedVins = mutableListOf<String>()

    override suspend fun stageDraftPhoto(vin: String, sourceUri: String): Result<String> =
        Result.success("/tmp/car_photos/${vin}_draft.jpg")

    override fun existingCutoutBasePath(vin: String): String =
        "/tmp/car_photos/${vin}_cutout_base.jpg"

    override suspend fun removeBackground(
        vin: String,
        sourcePath: String,
        cropRect: NormalizedCropRect,
        isDraft: Boolean,
    ): Result<CutoutPreviewResult> {
        removedBgCalls++
        lastRemoveBgCropRect = cropRect
        return if (shouldFailBackgroundRemoval) {
            Result.failure(IllegalStateException("Subject segmentation model unavailable"))
        } else {
            val suffix = if (isDraft) "_draft_cutout.png" else "_cutout.png"
            val baseSuffix = if (isDraft) "_draft_base.jpg" else "_cutout_base.jpg"
            Result.success(
                CutoutPreviewResult(
                    cutoutPath = "/tmp/car_photos/${vin}$suffix",
                    alignedBasePath = "/tmp/car_photos/${vin}$baseSuffix",
                ),
            )
        }
    }

    override suspend fun commitEditedPhoto(
        vin: String,
        sourcePath: String,
        cropRect: NormalizedCropRect,
        removeBackground: Boolean,
        previewCutoutPath: String?,
        alignedBasePath: String?,
        maskStrokes: List<MaskBrushStroke>,
    ): Result<CustomCarPhoto> {
        lastCropRect = cropRect
        lastMaskStrokes = maskStrokes
        val producesCutout = removeBackground || maskStrokes.any { it.action == MaskBrushAction.ERASE }
        return Result.success(
            CustomCarPhoto(
                originalPath = "/tmp/car_photos/${vin}_orig.jpg",
                cutoutPath = if (producesCutout) "/tmp/car_photos/${vin}_cutout.png" else null,
                removeBackground = producesCutout,
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun discardDraft(vin: String) {
        discardedVins.add(vin)
    }

    override suspend fun deletePhotos(vin: String) {
        deletedVins.add(vin)
    }
}

class FakeBiometricConfirmer : BiometricConfirmer {
    var available = true
    var autoConfirm = true
    val promptTitles = mutableListOf<String>()

    override fun canAuthenticate(activity: FragmentActivity): Boolean = available

    override fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onConfirmed: () -> Unit,
        onCancelled: () -> Unit,
        onUnavailable: () -> Unit,
    ) {
        promptTitles.add(title)
        when {
            !available -> onUnavailable()
            autoConfirm -> onConfirmed()
            else -> onCancelled()
        }
    }
}

class InMemoryWidgetSnapshotStore(
    initial: WidgetStateSnapshot = WidgetStateSnapshot(),
) : WidgetSnapshotStore {
    private val _flow = MutableStateFlow(initial)
    override val snapshotFlow: StateFlow<WidgetStateSnapshot> = _flow.asStateFlow()

    var snapshot: WidgetStateSnapshot
        get() = _flow.value
        set(value) {
            _flow.value = value
        }

    override suspend fun load(): WidgetStateSnapshot = _flow.value

    override suspend fun save(snapshot: WidgetStateSnapshot) {
        _flow.value = snapshot
    }

    override suspend fun update(
        transform: (WidgetStateSnapshot) -> WidgetStateSnapshot,
    ): WidgetStateSnapshot {
        val next = transform(_flow.value)
        _flow.value = next
        return next
    }
}

class RecordingWidgetRefresher : WidgetRefresher {
    var refreshCount = 0
    override suspend fun refreshAll() {
        refreshCount++
    }
}

class RecordingShortcutPublisher : AssistantShortcutPublisher {
    val publishedSnapshots = mutableListOf<Pair<List<VehicleDto>, String?>>()
    var clearCount = 0

    override fun publishForVehicles(vehicles: List<VehicleDto>, activeVin: String?) {
        publishedSnapshots.add(vehicles to activeVin)
    }

    override fun clearDynamicShortcuts() {
        clearCount++
    }
}

class TestBetterBlueApplication : BetterBlueApplication() {
    val fakeGateway = FakeBetterBlueGateway()
    val fakeSessions = InMemorySessionRepository()
    val fakeVault = FakeCredentialVault()
    val fakeLocation = FakeLocationResolver()
    val fakeNetwork = FakeNetworkMonitor(true)
    val recordingPrinter = RecordingSummaryPrinter()
    val fakeCarPhotoProcessor = FakeCarPhotoProcessor()
    val fakeBiometricConfirmer = FakeBiometricConfirmer()
    val fakeWidgetStore = InMemoryWidgetSnapshotStore()
    val fakeLaunchCache = InMemoryLaunchCacheStore()
    val recordingWidgetRefresher = RecordingWidgetRefresher()
    val recordingShortcutPublisher = RecordingShortcutPublisher()
    val enqueuedWidgetCommands = mutableListOf<Pair<String?, String>>()
    val enqueuedWidgetRefreshes = mutableListOf<String?>()

    override fun warmUpStartupCaches() = Unit

    override fun createGateway(): BetterBlueGateway = fakeGateway
    override fun createSessionRepository(): SessionRepository = fakeSessions
    override fun createCredentialVault(): CredentialVault = fakeVault
    override fun createLocationResolver(): LocationAddressResolver = fakeLocation
    override fun createNetworkMonitor(): NetworkStatusMonitor = fakeNetwork
    override fun createSummaryPrinter(): VehicleSummaryPrinter = recordingPrinter
    override fun createCarPhotoProcessor(): CarPhotoProcessor = fakeCarPhotoProcessor
    override fun createBiometricConfirmer(): BiometricConfirmer = fakeBiometricConfirmer
    override fun createWidgetSnapshotStore(): WidgetSnapshotStore = fakeWidgetStore
    override fun createWidgetRefresher(): WidgetRefresher = recordingWidgetRefresher
    override fun createShortcutPublisher(): AssistantShortcutPublisher = recordingShortcutPublisher
    override fun createLaunchCacheStore(): LaunchCacheStore = fakeLaunchCache
    override fun enqueueWidgetCommand(vin: String?, commandType: String) {
        enqueuedWidgetCommands.add(vin to commandType)
    }
    override fun enqueueWidgetRefresh(vin: String?) {
        enqueuedWidgetRefreshes.add(vin)
    }
}

fun sampleEvVehicle() = VehicleDto(
    regId = "REG-1",
    vin = "KM8KRDAF5PU000123",
    model = "IONIQ 5",
    accountId = "11111111-1111-1111-1111-111111111111",
    fuelType = "electric",
    generation = 3,
    odometer = DistanceDto(12450.0, "miles"),
    modelYear = 2024,
)

fun sampleGasVehicle() = VehicleDto(
    regId = "REG-2",
    vin = "5NPE34AF0KH000999",
    model = "Palisade",
    accountId = "11111111-1111-1111-1111-111111111111",
    fuelType = "gas",
    generation = 2,
    odometer = DistanceDto(31200.0, "miles"),
    modelYear = 2023,
)

fun sampleEvStatus() = VehicleStatusDto(
    vin = "KM8KRDAF5PU000123",
    lastUpdatedMs = 1798404000000L,
    syncDateMs = 1798403900000L,
    evStatus = EvStatusDto(
        charging = false,
        chargeSpeed = 0.0,
        pluggedIn = true,
        plugType = 2,
        evRange = FuelRangeDto(DistanceDto(228.0, "miles"), 82.0),
        chargeTimeSeconds = 0L,
        targetSocAC = 80.0,
        targetSocDC = 90.0,
    ),
    location = LocationDto(37.4220, -122.0841),
    hasCoordinates = true,
    lockStatus = "locked",
    climateStatus = ClimateStatusDto(
        defrostOn = false,
        airControlOn = false,
        steeringWheelHeatingOn = false,
        temperature = TemperatureDto("fahrenheit", 72.0),
    ),
    odometer = DistanceDto(12450.0, "miles"),
    battery12V = 91,
    doorOpen = DoorStatusDto(false, false, false, false),
    trunkOpen = false,
    hoodOpen = false,
    tirePressureWarning = TirePressureWarningDto(false, false, false, false, false),
)

fun sampleEvTrip() = EvTripSummaryDto(
    id = "trip-1",
    distance = DistanceDto(18.5, "miles"),
    odometer = DistanceDto(12450.0, "miles"),
    accessoriesEnergy = 320,
    totalEnergyUsed = 4600,
    regenEnergy = 980,
    climateEnergy = 540,
    drivetrainEnergy = 3600,
    batteryCareEnergy = 140,
    startDateMs = 1798390000000L,
    durationSeconds = 1800L,
    avgSpeed = 37.0,
    maxSpeed = 65.0,
)

fun sampleSurroundCapture(loaded: Boolean) = SurroundViewCaptureDto(
    id = "cap-1",
    vin = "KM8KRDAF5PU000123",
    capturedAtMs = 1798401000000L,
    framesBase64 = if (loaded) listOf("AAAA") else emptyList(),
    tiles = listOf(SurroundViewTileDto(position = "front", frameIndex = 0)),
    isLoaded = loaded,
    byteCount = if (loaded) 4096 else 0,
)
