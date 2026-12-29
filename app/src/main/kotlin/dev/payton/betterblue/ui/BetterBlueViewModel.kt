package dev.payton.betterblue.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.payton.betterblue.bridge.APIErrorDto
import dev.payton.betterblue.bridge.AuthTokenDto
import dev.payton.betterblue.bridge.BetterBlueApiException
import dev.payton.betterblue.bridge.BetterBlueGateway
import dev.payton.betterblue.bridge.Brand
import dev.payton.betterblue.bridge.BridgeEvent
import dev.payton.betterblue.bridge.ChargingScheduleDto
import dev.payton.betterblue.bridge.ClientConfigDto
import dev.payton.betterblue.bridge.ClimateOptionsDto
import dev.payton.betterblue.bridge.EvTripSummaryDto
import dev.payton.betterblue.bridge.HttpLogDto
import dev.payton.betterblue.bridge.MfaChallenge
import dev.payton.betterblue.bridge.MfaMethod
import dev.payton.betterblue.bridge.OffPeakWindowDto
import dev.payton.betterblue.bridge.Region
import dev.payton.betterblue.bridge.RuntimeStatus
import dev.payton.betterblue.bridge.SurroundViewCaptureDto
import dev.payton.betterblue.bridge.SwiftLogDto
import dev.payton.betterblue.bridge.TimeOfDayDto
import dev.payton.betterblue.bridge.VehicleCommandDto
import dev.payton.betterblue.bridge.VehicleDto
import dev.payton.betterblue.bridge.VehicleStatusDto
import dev.payton.betterblue.data.AccountCredentials
import dev.payton.betterblue.data.AppPreferences
import dev.payton.betterblue.data.CarPhotoProcessor
import dev.payton.betterblue.data.ClimatePreset
import dev.payton.betterblue.data.CredentialVault
import dev.payton.betterblue.data.CustomCarPhoto
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.data.LocationAddressResolver
import dev.payton.betterblue.data.MaskBrushStroke
import dev.payton.betterblue.data.NetworkStatusMonitor
import dev.payton.betterblue.data.NormalizedCropRect
import dev.payton.betterblue.data.SessionRepository
import dev.payton.betterblue.data.StoredAccount
import dev.payton.betterblue.data.StoredAccountsState
import dev.payton.betterblue.data.TemperatureDisplayUnit
import dev.payton.betterblue.data.ThemePreference
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

enum class AppSection(val label: String) {
    VEHICLE("Vehicle"),
    TRIPS("Trips"),
    SETTINGS("Settings"),
}

enum class OnboardingStep {
    PICK_BRAND_REGION,
    ENTER_CREDENTIALS,
}

data class CarPhotoDraft(
    val vin: String,
    val sourcePath: String,
    val cutoutPath: String? = null,
    val cutoutBasePath: String? = null,
    val removeBackground: Boolean = false,
    val isExistingPhoto: Boolean = false,
    val isGeneratingCutout: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val previewRevision: Int = 0,
) {
    val activePreviewPath: String
        get() = if (removeBackground && !cutoutPath.isNullOrBlank()) cutoutPath else sourcePath

    val activeRestoreBasePath: String
        get() = if (removeBackground && !cutoutBasePath.isNullOrBlank()) cutoutBasePath else sourcePath
}

enum class LogFilter(val label: String) {
    ALL("All"),
    ERRORS("Errors"),
    LOGIN("Login"),
    STATUS("Status"),
    COMMANDS("Commands"),
}

enum class RecoveryAction(val buttonLabel: String) {
    RETRY("Retry"),
    REAUTHENTICATE("Sign In Again"),
    OPEN_DIAGNOSTICS("View Logs"),
}

data class UserFeedbackError(
    val title: String,
    val message: String,
    val action: RecoveryAction = RecoveryAction.RETRY,
)

data class BetterBlueUiState(
    val selectedSection: AppSection = AppSection.VEHICLE,
    val isBootstrapping: Boolean = true,
    val isAddingAccount: Boolean = false,
    val onboardingStep: OnboardingStep = OnboardingStep.PICK_BRAND_REGION,

    // Runtime & connectivity
    val runtimeStatus: RuntimeStatus? = null,
    val runtimeError: String? = null,
    val troubleshootingMarkdown: String = "",
    val isOnline: Boolean = true,

    // Preferences & Multi-account
    val preferences: AppPreferences = AppPreferences(),
    val accountsState: StoredAccountsState = StoredAccountsState(),

    // Onboarding / Sign-In form
    val brand: Brand = Brand.HYUNDAI,
    val supportedRegions: List<Region> = listOf(Region.USA),
    val betaRegions: Set<Region> = emptySet(),
    val region: Region = Region.USA,
    val requiresPin: Boolean = true,
    val username: String = "",
    val password: String = "",
    val pin: String = "",
    val manualRefreshToken: String = "",
    val staySignedIn: Boolean = true,

    // Auth & MFA
    val isAuthenticating: Boolean = false,
    val authToken: AuthTokenDto? = null,
    val activeClientHandle: Long = 0L,
    val optionalFeatures: Set<String> = emptySet(),
    val mfaChallenge: MfaChallenge? = null,
    val selectedMfaMethod: MfaMethod = MfaMethod.EMAIL,
    val mfaCodeSent: Boolean = false,
    val mfaCode: String = "",
    val isSubmittingMfa: Boolean = false,

    // Vehicles, live telemetry, commands, trips & 360 surround view
    val vehicles: List<VehicleDto> = emptyList(),
    val selectedVin: String? = null,
    val statusesByVin: Map<String, VehicleStatusDto> = emptyMap(),
    val addressesByVin: Map<String, String> = emptyMap(),
    val tripsByVin: Map<String, List<EvTripSummaryDto>> = emptyMap(),
    val surroundViewByVin: Map<String, List<SurroundViewCaptureDto>> = emptyMap(),
    val isLoadingVehicles: Boolean = false,
    val isRefreshingStatus: Boolean = false,
    val isLiveWaking: Boolean = false,
    val isLoadingTrips: Boolean = false,
    val isLoadingSurroundView: Boolean = false,
    val isRequestingSurroundCapture: Boolean = false,
    val isProcessingCarPhoto: Boolean = false,
    val carPhotoDraft: CarPhotoDraft? = null,
    val carPhotoError: String? = null,
    val activeCommandType: String? = null,
    val commandStageLabel: String? = null,
    val statusBanner: String? = null,
    val errorCard: UserFeedbackError? = null,

    // Diagnostics & Logs (under Settings)
    val httpLogs: List<HttpLogDto> = emptyList(),
    val swiftLogs: List<SwiftLogDto> = emptyList(),
    val logFilter: LogFilter = LogFilter.ALL,
    val selectedLogId: String? = null,
) {
    val activeAccount: StoredAccount?
        get() = accountsState.accounts.firstOrNull { it.accountKey == accountsState.activeAccountKey }
            ?: accountsState.accounts.firstOrNull()

    val isSignedIn: Boolean get() = authToken != null && activeClientHandle != 0L
    val showOnboarding: Boolean get() = (!isBootstrapping && !isSignedIn && !isAuthenticating) || isAddingAccount

    val selectedVehicle: VehicleDto?
        get() = vehicles.firstOrNull { it.vin == selectedVin } ?: vehicles.firstOrNull()
    val selectedStatus: VehicleStatusDto?
        get() = selectedVehicle?.let { statusesByVin[it.vin] }
    val selectedAddress: String?
        get() = selectedVehicle?.let { addressesByVin[it.vin] }
    val selectedTrips: List<EvTripSummaryDto>
        get() = selectedVehicle?.let { tripsByVin[it.vin] }.orEmpty()
    val selectedSurroundCaptures: List<SurroundViewCaptureDto>
        get() = selectedVehicle?.let { surroundViewByVin[it.vin] }.orEmpty()
    val selectedCustomCarPhoto: CustomCarPhoto?
        get() = selectedVehicle?.let { preferences.customCarPhotos[it.vin] }

    val supportsSurroundView: Boolean get() = "surroundView" in optionalFeatures
    val supportsSurroundViewCapture: Boolean get() = "surroundViewCapture" in optionalFeatures
    val isSurroundViewHiddenForSelected: Boolean
        get() = selectedVehicle?.vin?.let { it in preferences.hiddenSurroundViewVins } == true
    val showSurroundViewCard: Boolean
        get() = supportsSurroundView && !isSurroundViewHiddenForSelected
    val supportsChargingSchedule: Boolean get() = "chargingSchedule" in optionalFeatures
    val supportsEvTrips: Boolean get() = "evTripSummary" in optionalFeatures

    val filteredHttpLogs: List<HttpLogDto>
        get() = when (logFilter) {
            LogFilter.ALL -> httpLogs
            LogFilter.ERRORS -> httpLogs.filter { !it.isSuccess || it.error != null || it.apiError != null }
            LogFilter.LOGIN -> httpLogs.filter {
                it.requestType in setOf("login", "sendMFA", "verifyMFA")
            }
            LogFilter.STATUS -> httpLogs.filter {
                it.requestType in setOf("fetchVehicles", "fetchVehicleStatus", "fetchEVTripSummary", "fetchSurroundView")
            }
            LogFilter.COMMANDS -> httpLogs.filter {
                it.requestType in setOf("sendCommand", "requestSurroundView")
            }
        }
}

class BetterBlueViewModel(
    private val gateway: BetterBlueGateway,
    private val sessionRepository: SessionRepository,
    private val credentialVault: CredentialVault,
    private val locationResolver: LocationAddressResolver,
    private val networkMonitor: NetworkStatusMonitor,
    private val carPhotoProcessor: CarPhotoProcessor? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private companion object {
        const val MAX_LOGS = 200
        const val OPTIMISTIC_SETTLE_WINDOW_MS = 45_000L
        val ExportJson = Json { prettyPrint = true; encodeDefaults = true }
    }

    private enum class CommandDomain { LOCK, CLIMATE, CHARGE, TARGET_SOC, SCHEDULE }

    private data class OptimisticPatch(
        val domain: CommandDomain,
        val command: VehicleCommandDto,
        val sentAtMs: Long,
        val baselineSyncDateMs: Long?,
    )

    private val _uiState = MutableStateFlow(BetterBlueUiState(isOnline = networkMonitor.isOnline.value))
    val uiState: StateFlow<BetterBlueUiState> = _uiState.asStateFlow()

    private val activeOptimisticPatches = mutableMapOf<String, MutableMap<CommandDomain, OptimisticPatch>>()
    private var lastRetryAction: (() -> Unit)? = null

    init {
        observeNetwork()
        observeBridgeEvents()
        bootstrapAndAutoResume()
    }

    private fun observeNetwork() {
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
    }

    private fun observeBridgeEvents() {
        viewModelScope.launch {
            gateway.events.collect { event ->
                when (event) {
                    is BridgeEvent.HttpLog -> _uiState.update { state ->
                        val updated = (listOf(event.log) + state.httpLogs).take(MAX_LOGS)
                        state.copy(
                            httpLogs = updated,
                            selectedLogId = state.selectedLogId ?: event.log.id,
                        )
                    }

                    is BridgeEvent.SwiftLog -> _uiState.update { state ->
                        state.copy(swiftLogs = (listOf(event.log) + state.swiftLogs).take(MAX_LOGS))
                    }

                    is BridgeEvent.RememberMeTokenRotated -> persistActiveAccountMutation { acct ->
                        acct.copy(rememberMeToken = event.token)
                    }

                    is BridgeEvent.RefreshTokenRotated -> persistActiveAccountMutation { acct ->
                        acct.copy(refreshToken = event.token)
                    }
                }
            }
        }
    }

    private fun bootstrapAndAutoResume() {
        viewModelScope.launch {
            val runtimeResult = withContext(ioDispatcher) { runCatching { gateway.initialize() } }
            val prefs = withContext(ioDispatcher) {
                runCatching { sessionRepository.loadPreferences() }.getOrDefault(AppPreferences())
            }
            val accountsState = withContext(ioDispatcher) {
                runCatching { sessionRepository.loadAccountsState() }.getOrDefault(StoredAccountsState())
            }
            val troubleshooting = withContext(ioDispatcher) {
                runCatching { gateway.troubleshootingMarkdown() }.getOrDefault("")
            }

            val active = accountsState.accounts.firstOrNull { it.accountKey == accountsState.activeAccountKey }
                ?: accountsState.accounts.firstOrNull()
            val initialBrand = active?.brand ?: Brand.HYUNDAI

            runtimeResult.fold(
                onSuccess = { status ->
                    val supported = withContext(ioDispatcher) {
                        runCatching { gateway.supportedRegions(initialBrand) }.getOrDefault(listOf(Region.USA))
                    }
                    val beta = withContext(ioDispatcher) {
                        runCatching { gateway.betaRegions(initialBrand) }.getOrDefault(emptySet())
                    }
                    val initialRegion = active?.region?.takeIf { it in supported }
                        ?: supported.firstOrNull()
                        ?: Region.USA
                    val pinReq = withContext(ioDispatcher) {
                        runCatching { gateway.requiresPin(initialBrand, initialRegion) }.getOrDefault(true)
                    }

                    _uiState.update {
                        it.copy(
                            isBootstrapping = false,
                            runtimeStatus = status,
                            runtimeError = null,
                            troubleshootingMarkdown = troubleshooting,
                            preferences = prefs,
                            accountsState = accountsState,
                            brand = initialBrand,
                            supportedRegions = supported,
                            betaRegions = beta,
                            region = initialRegion,
                            requiresPin = pinReq,
                            username = active?.username.orEmpty(),
                            staySignedIn = active?.staySignedIn ?: true,
                        )
                    }

                    if (active != null) {
                        attemptAutoResume(active)
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isBootstrapping = false,
                            runtimeError = err.message ?: "Unable to start BetterBlueKit engine",
                            preferences = prefs,
                            accountsState = accountsState,
                        )
                    }
                },
            )
        }
    }

    private suspend fun attemptAutoResume(account: StoredAccount) {
        val decrypted = account.encryptedCredentials?.let { ciphertext ->
            withContext(ioDispatcher) { credentialVault.decrypt(ciphertext) }
        }
        val hasReusableToken = account.authToken?.isValid() == true
        val hasRefreshToken = !account.refreshToken.isNullOrBlank() || !account.authToken?.refreshToken.isNullOrBlank()
        if (!hasReusableToken && !hasRefreshToken && decrypted == null) {
            // Needs user password; pre-fill Step 2 directly so sign-in takes 1 tap.
            _uiState.update {
                it.copy(
                    onboardingStep = OnboardingStep.ENTER_CREDENTIALS,
                    username = account.username,
                    brand = account.brand,
                    region = account.region,
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                brand = account.brand,
                region = account.region,
                username = account.username,
                password = decrypted?.password.orEmpty(),
                pin = decrypted?.pin.orEmpty(),
                staySignedIn = account.staySignedIn,
            )
        }
        executeSignIn(
            brand = account.brand,
            region = account.region,
            username = account.username,
            password = decrypted?.password.orEmpty(),
            pin = decrypted?.pin.orEmpty(),
            manualRefresh = "",
            staySignedIn = account.staySignedIn,
            forceFreshLogin = false,
        )
    }

    // MARK: - Navigation & Onboarding

    fun selectSection(section: AppSection) {
        _uiState.update { it.copy(selectedSection = section, isAddingAccount = false) }
    }

    fun setOnboardingStep(step: OnboardingStep) {
        _uiState.update { it.copy(onboardingStep = step, errorCard = null) }
    }

    fun startAddAccount() {
        _uiState.update {
            it.copy(
                isAddingAccount = true,
                onboardingStep = OnboardingStep.PICK_BRAND_REGION,
                username = "",
                password = "",
                pin = "",
                manualRefreshToken = "",
                staySignedIn = true,
                errorCard = null,
            )
        }
    }

    fun cancelAddAccount() {
        _uiState.update { it.copy(isAddingAccount = false, errorCard = null) }
    }

    fun selectBrand(brand: Brand) {
        viewModelScope.launch {
            val supported = withContext(ioDispatcher) {
                runCatching { gateway.supportedRegions(brand) }.getOrDefault(listOf(Region.USA))
            }
            val beta = withContext(ioDispatcher) {
                runCatching { gateway.betaRegions(brand) }.getOrDefault(emptySet())
            }
            val current = _uiState.value
            val region = if (current.region in supported) current.region else supported.firstOrNull() ?: Region.USA
            val pinReq = withContext(ioDispatcher) {
                runCatching { gateway.requiresPin(brand, region) }.getOrDefault(false)
            }
            _uiState.update {
                it.copy(
                    brand = brand,
                    supportedRegions = supported,
                    betaRegions = beta,
                    region = region,
                    requiresPin = pinReq,
                    errorCard = null,
                )
            }
        }
    }

    fun selectRegion(region: Region) {
        viewModelScope.launch {
            val brand = _uiState.value.brand
            val pinReq = withContext(ioDispatcher) {
                runCatching { gateway.requiresPin(brand, region) }.getOrDefault(false)
            }
            _uiState.update {
                it.copy(region = region, requiresPin = pinReq, errorCard = null)
            }
        }
    }

    fun updateUsername(value: String) = _uiState.update { it.copy(username = value, errorCard = null) }
    fun updatePassword(value: String) = _uiState.update { it.copy(password = value, errorCard = null) }
    fun updatePin(value: String) = _uiState.update { it.copy(pin = value, errorCard = null) }
    fun updateManualRefreshToken(value: String) = _uiState.update { it.copy(manualRefreshToken = value, errorCard = null) }
    fun updateStaySignedIn(value: Boolean) = _uiState.update { it.copy(staySignedIn = value) }

    fun dismissBanners() = _uiState.update { it.copy(statusBanner = null, errorCard = null) }

    fun triggerRecoveryAction(action: RecoveryAction) {
        _uiState.update { it.copy(errorCard = null) }
        when (action) {
            RecoveryAction.RETRY -> lastRetryAction?.invoke()
            RecoveryAction.REAUTHENTICATE -> {
                _uiState.update {
                    it.copy(
                        isAddingAccount = true,
                        onboardingStep = OnboardingStep.ENTER_CREDENTIALS,
                    )
                }
            }
            RecoveryAction.OPEN_DIAGNOSTICS -> {
                _uiState.update { it.copy(selectedSection = AppSection.SETTINGS, isAddingAccount = false) }
            }
        }
    }

    // MARK: - Sign In & Multi-Account

    fun signIn(forceFreshLogin: Boolean = false) {
        val state = _uiState.value
        if (state.isAuthenticating) return
        if (state.username.isBlank()) {
            _uiState.update {
                it.copy(
                    errorCard = UserFeedbackError(
                        title = "Email required",
                        message = "Enter your account email or username to continue.",
                    ),
                )
            }
            return
        }
        viewModelScope.launch {
            executeSignIn(
                brand = state.brand,
                region = state.region,
                username = state.username.trim(),
                password = state.password,
                pin = state.pin.trim(),
                manualRefresh = state.manualRefreshToken.trim(),
                staySignedIn = state.staySignedIn,
                forceFreshLogin = forceFreshLogin,
            )
        }
    }

    fun switchAccount(accountKey: String) {
        val target = _uiState.value.accountsState.accounts.firstOrNull { it.accountKey == accountKey } ?: return
        viewModelScope.launch {
            val updatedAccounts = withContext(ioDispatcher) {
                sessionRepository.setActiveAccount(accountKey)
            }
            releaseActiveClient()
            _uiState.update {
                it.copy(
                    accountsState = updatedAccounts,
                    authToken = null,
                    vehicles = emptyList(),
                    selectedVin = null,
                    statusesByVin = emptyMap(),
                    addressesByVin = emptyMap(),
                    tripsByVin = emptyMap(),
                    surroundViewByVin = emptyMap(),
                    selectedSection = AppSection.VEHICLE,
                    isAddingAccount = false,
                )
            }
            attemptAutoResume(target)
        }
    }

    fun removeAccount(accountKey: String) {
        viewModelScope.launch {
            val wasActive = _uiState.value.accountsState.activeAccountKey == accountKey
            val updated = withContext(ioDispatcher) { sessionRepository.removeAccount(accountKey) }
            if (wasActive) {
                releaseActiveClient()
            }
            _uiState.update { state ->
                state.copy(
                    accountsState = updated,
                    authToken = if (wasActive) null else state.authToken,
                    vehicles = if (wasActive) emptyList() else state.vehicles,
                    selectedVin = if (wasActive) null else state.selectedVin,
                    statusesByVin = if (wasActive) emptyMap() else state.statusesByVin,
                    addressesByVin = if (wasActive) emptyMap() else state.addressesByVin,
                    tripsByVin = if (wasActive) emptyMap() else state.tripsByVin,
                    surroundViewByVin = if (wasActive) emptyMap() else state.surroundViewByVin,
                    statusBanner = "Removed saved account.",
                )
            }
            if (wasActive) {
                val next = updated.accounts.firstOrNull()
                if (next != null) {
                    attemptAutoResume(next)
                }
            }
        }
    }

    fun signOut() {
        val activeKey = _uiState.value.activeAccount?.accountKey
        viewModelScope.launch {
            releaseActiveClient()
            if (activeKey != null) {
                val current = _uiState.value.activeAccount
                if (current != null) {
                    val cleared = current.copy(authToken = null, encryptedCredentials = null, staySignedIn = false)
                    val updated = withContext(ioDispatcher) {
                        sessionRepository.upsertAccount(cleared, makeActive = true)
                    }
                    _uiState.update { it.copy(accountsState = updated) }
                }
            }
            _uiState.update {
                it.copy(
                    authToken = null,
                    activeClientHandle = 0L,
                    optionalFeatures = emptySet(),
                    vehicles = emptyList(),
                    selectedVin = null,
                    statusesByVin = emptyMap(),
                    addressesByVin = emptyMap(),
                    tripsByVin = emptyMap(),
                    surroundViewByVin = emptyMap(),
                    password = "",
                    pin = "",
                    onboardingStep = OnboardingStep.ENTER_CREDENTIALS,
                    statusBanner = "Signed out.",
                    errorCard = null,
                )
            }
        }
    }

    private suspend fun executeSignIn(
        brand: Brand,
        region: Region,
        username: String,
        password: String,
        pin: String,
        manualRefresh: String,
        staySignedIn: Boolean,
        forceFreshLogin: Boolean,
    ) {
        lastRetryAction = { signIn(forceFreshLogin) }
        val key = StoredAccount.keyFor(brand, region, username)
        val existing = _uiState.value.accountsState.accounts.firstOrNull { it.accountKey == key }

        val encryptedCreds = if (staySignedIn && (password.isNotBlank() || pin.isNotBlank())) {
            withContext(ioDispatcher) {
                credentialVault.encrypt(AccountCredentials(password = password, pin = pin))
            }
        } else if (staySignedIn) {
            existing?.encryptedCredentials
        } else {
            null
        }

        var account = (existing ?: StoredAccount(
            accountKey = key,
            brand = brand,
            region = region,
            username = username,
        )).copy(
            staySignedIn = staySignedIn,
            encryptedCredentials = encryptedCreds,
        )

        val effectiveRefresh = manualRefresh.ifBlank {
            account.refreshToken ?: account.authToken?.refreshToken
        }
        if (password.isBlank() && effectiveRefresh.isNullOrBlank() && account.authToken?.isValid() != true) {
            _uiState.update {
                it.copy(
                    isAuthenticating = false,
                    errorCard = UserFeedbackError(
                        title = "Password required",
                        message = "Enter your password or a refresh token to sign in.",
                    ),
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isAuthenticating = true,
                errorCard = null,
                statusBanner = "Connecting to ${brand.displayName} ${region.displayName}...",
                mfaChallenge = null,
                mfaCodeSent = false,
                mfaCode = "",
            )
        }

        try {
            releaseActiveClient()

            val redact = _uiState.value.preferences.redactPII
            fun buildConfig(acct: StoredAccount): ClientConfigDto = ClientConfigDto(
                brand = acct.brand.wireValue,
                region = acct.region.wireValue,
                username = acct.username,
                password = password,
                pin = pin,
                accountId = acct.accountId,
                refreshToken = manualRefresh.ifBlank { acct.refreshToken ?: acct.authToken?.refreshToken },
                rememberMeToken = acct.rememberMeToken,
                deviceId = acct.deviceId,
                redactPII = redact,
            )

            var handle = withContext(ioDispatcher) { gateway.createClient(buildConfig(account)) }
            if (account.deviceId.isNullOrBlank()) {
                _uiState.update { it.copy(statusBanner = "Registering this device...") }
                val registeredId = withContext(ioDispatcher) {
                    gateway.registerDevice(handle)
                } ?: UUID.randomUUID().toString().uppercase()
                account = account.copy(deviceId = registeredId)
                val updated = withContext(ioDispatcher) { sessionRepository.upsertAccount(account, makeActive = true) }
                _uiState.update { it.copy(accountsState = updated) }
                withContext(ioDispatcher) { gateway.destroyClient(handle) }
                handle = withContext(ioDispatcher) { gateway.createClient(buildConfig(account)) }
            }

            val features = withContext(ioDispatcher) { gateway.optionalFeatures(handle) }
            val updatedAccounts = withContext(ioDispatcher) { sessionRepository.upsertAccount(account, makeActive = true) }
            _uiState.update {
                it.copy(
                    activeClientHandle = handle,
                    optionalFeatures = features,
                    accountsState = updatedAccounts,
                )
            }

            val reusable = account.authToken?.takeIf { !forceFreshLogin && it.isValid() }
            val token = reusable ?: run {
                _uiState.update { it.copy(statusBanner = "Signing in...") }
                withContext(ioDispatcher) { gateway.login(handle) }
            }

            completeAuthenticatedSession(account, token)
        } catch (e: BetterBlueApiException) {
            val challenge = e.error.toMfaChallenge()
            if (challenge != null) {
                val defaultMethod = if (challenge.hasEmail) MfaMethod.EMAIL else MfaMethod.SMS
                _uiState.update {
                    it.copy(
                        isAuthenticating = false,
                        mfaChallenge = challenge,
                        selectedMfaMethod = defaultMethod,
                        mfaCodeSent = false,
                        mfaCode = "",
                        statusBanner = null,
                        errorCard = null,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isAuthenticating = false,
                        statusBanner = null,
                        errorCard = mapFriendlyError(e.error),
                    )
                }
            }
        } catch (t: Throwable) {
            _uiState.update {
                it.copy(
                    isAuthenticating = false,
                    statusBanner = null,
                    errorCard = UserFeedbackError(
                        title = "Connection failed",
                        message = t.message ?: "Check your internet connection and try again.",
                        action = RecoveryAction.RETRY,
                    ),
                )
            }
        }
    }

    // MARK: - MFA

    fun selectMfaMethod(method: MfaMethod) = _uiState.update { it.copy(selectedMfaMethod = method) }
    fun updateMfaCode(code: String) = _uiState.update { it.copy(mfaCode = code.filter(Char::isDigit).take(12)) }
    fun dismissMfaDialog() = _uiState.update {
        it.copy(mfaChallenge = null, mfaCodeSent = false, mfaCode = "", isSubmittingMfa = false)
    }

    fun sendMfaCode() {
        val state = _uiState.value
        val challenge = state.mfaChallenge ?: return
        val handle = state.activeClientHandle
        if (handle == 0L || state.isSubmittingMfa) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingMfa = true, errorCard = null) }
            try {
                withContext(ioDispatcher) {
                    gateway.sendMfaCode(handle, challenge.xid, challenge.otpKey, state.selectedMfaMethod)
                }
                _uiState.update {
                    it.copy(
                        isSubmittingMfa = false,
                        mfaCodeSent = true,
                        statusBanner = "Code sent via ${state.selectedMfaMethod.displayName}.",
                    )
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isSubmittingMfa = false, errorCard = mapThrowable(t)) }
            }
        }
    }

    fun submitMfaCode() {
        val state = _uiState.value
        val challenge = state.mfaChallenge ?: return
        val handle = state.activeClientHandle
        val digits = state.mfaCode.filter(Char::isDigit)
        if (handle == 0L || state.isSubmittingMfa || digits.isBlank()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingMfa = true, errorCard = null) }
            try {
                val verified = withContext(ioDispatcher) {
                    gateway.verifyMfaCode(handle, challenge.xid, challenge.otpKey, digits)
                }
                val base = state.activeAccount ?: StoredAccount(
                    accountKey = StoredAccount.keyFor(state.brand, state.region, state.username),
                    brand = state.brand,
                    region = state.region,
                    username = state.username,
                )
                val updatedAcct = base.copy(rememberMeToken = verified.rememberMeToken)
                val updatedAccounts = withContext(ioDispatcher) {
                    sessionRepository.upsertAccount(updatedAcct, makeActive = true)
                }
                _uiState.update { it.copy(accountsState = updatedAccounts) }

                val token = withContext(ioDispatcher) {
                    gateway.completeMfaLogin(handle, verified.sid, verified.rememberMeToken)
                }
                _uiState.update {
                    it.copy(mfaChallenge = null, mfaCodeSent = false, mfaCode = "", isSubmittingMfa = false)
                }
                completeAuthenticatedSession(updatedAcct, token)
            } catch (t: Throwable) {
                _uiState.update { it.copy(isSubmittingMfa = false, errorCard = mapThrowable(t)) }
            }
        }
    }

    private suspend fun completeAuthenticatedSession(account: StoredAccount, token: AuthTokenDto) {
        val persisted = account.copy(
            authToken = token,
            refreshToken = token.refreshToken.ifBlank { account.refreshToken },
        )
        val updatedAccounts = withContext(ioDispatcher) {
            sessionRepository.upsertAccount(persisted, makeActive = true)
        }
        _uiState.update {
            it.copy(
                isAuthenticating = false,
                isAddingAccount = false,
                authToken = token,
                accountsState = updatedAccounts,
                selectedSection = AppSection.VEHICLE,
                statusBanner = null,
                errorCard = null,
            )
        }
        loadVehiclesInternal(autoFetchStatus = true)
    }

    // MARK: - Vehicles, Status, Geocoding, Trips & Surround View

    fun refreshVehicles() {
        viewModelScope.launch { loadVehiclesInternal(autoFetchStatus = true) }
    }

    private suspend fun loadVehiclesInternal(autoFetchStatus: Boolean) {
        val state = _uiState.value
        val handle = state.activeClientHandle
        val token = state.authToken
        if (handle == 0L || token == null) return

        lastRetryAction = { refreshVehicles() }
        _uiState.update { it.copy(isLoadingVehicles = true, errorCard = null) }
        try {
            val vehicles = withContext(ioDispatcher) { gateway.fetchVehicles(handle, token) }
            val chosenVin = vehicles.firstOrNull { it.vin == state.selectedVin }?.vin
                ?: vehicles.firstOrNull()?.vin
            _uiState.update {
                it.copy(
                    vehicles = vehicles,
                    selectedVin = chosenVin,
                    isLoadingVehicles = false,
                )
            }
            if (autoFetchStatus && chosenVin != null) {
                refreshSelectedVehicleStatus(cached = true)
            }
        } catch (t: Throwable) {
            _uiState.update { it.copy(isLoadingVehicles = false, errorCard = mapThrowable(t)) }
        }
    }

    fun selectVehicle(vin: String) {
        _uiState.update { it.copy(selectedVin = vin) }
        if (_uiState.value.statusesByVin[vin] == null) {
            refreshSelectedVehicleStatus(cached = true)
        }
    }

    fun refreshSelectedVehicleStatus(cached: Boolean) {
        val state = _uiState.value
        val vehicle = state.selectedVehicle ?: return
        val handle = state.activeClientHandle
        val token = state.authToken
        if (handle == 0L || token == null || state.isRefreshingStatus) return

        lastRetryAction = { refreshSelectedVehicleStatus(cached) }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRefreshingStatus = true,
                    isLiveWaking = !cached,
                    errorCard = null,
                    commandStageLabel = if (cached) null else "Waking ${vehicle.model} modem… (this can take up to 30s)",
                )
            }
            try {
                val rawStatus = withContext(ioDispatcher) {
                    gateway.fetchVehicleStatus(handle, vehicle, token, cached)
                }
                val reconciled = reconcileWithOptimisticPatches(vehicle.vin, rawStatus)
                _uiState.update { current ->
                    current.copy(
                        statusesByVin = current.statusesByVin + (vehicle.vin to reconciled),
                        isRefreshingStatus = false,
                        isLiveWaking = false,
                        commandStageLabel = null,
                        statusBanner = if (cached) null else "Live status updated",
                    )
                }
                if (reconciled.hasCoordinates) {
                    resolveVehicleAddress(vehicle.vin, reconciled.location.latitude, reconciled.location.longitude)
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isRefreshingStatus = false,
                        isLiveWaking = false,
                        commandStageLabel = null,
                        errorCard = mapThrowable(t),
                    )
                }
            }
        }
    }

    private fun resolveVehicleAddress(vin: String, lat: Double, lng: Double) {
        viewModelScope.launch {
            val resolved = withContext(ioDispatcher) {
                runCatching { locationResolver.resolveAddress(lat, lng) }.getOrNull()
            }
            if (!resolved.isNullOrBlank()) {
                _uiState.update { it.copy(addressesByVin = it.addressesByVin + (vin to resolved)) }
            }
        }
    }

    fun sendCommand(command: VehicleCommandDto, label: String, autoRefreshAfter: Boolean = false) {
        val state = _uiState.value
        val vehicle = state.selectedVehicle ?: return
        val handle = state.activeClientHandle
        val token = state.authToken
        if (handle == 0L || token == null || state.activeCommandType != null) return

        val previousStatus = state.statusesByVin[vehicle.vin]
        val domain = commandDomain(command.type)
        val patch = domain?.let {
            OptimisticPatch(
                domain = it,
                command = command,
                sentAtMs = System.currentTimeMillis(),
                baselineSyncDateMs = previousStatus?.syncDateMs,
            )
        }
        val previousPatch = domain?.let { activeOptimisticPatches[vehicle.vin]?.get(it) }
        if (patch != null) {
            activeOptimisticPatches.getOrPut(vehicle.vin) { mutableMapOf() }[patch.domain] = patch
        }
        val optimisticStatus = previousStatus?.let { applyOptimisticCommand(it, command) }

        lastRetryAction = { sendCommand(command, label, autoRefreshAfter) }
        viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    activeCommandType = command.type,
                    commandStageLabel = null,
                    errorCard = null,
                    statusesByVin = if (optimisticStatus != null) {
                        current.statusesByVin + (vehicle.vin to optimisticStatus)
                    } else {
                        current.statusesByVin
                    },
                )
            }
            try {
                withContext(ioDispatcher) {
                    gateway.sendCommand(handle, vehicle, token, command)
                }
                _uiState.update {
                    it.copy(
                        activeCommandType = null,
                        commandStageLabel = null,
                    )
                }
                if (autoRefreshAfter) {
                    val freshStatus = runCatching {
                        withContext(ioDispatcher) {
                            gateway.fetchVehicleStatus(handle, vehicle, token, true)
                        }
                    }.getOrNull()
                    if (freshStatus != null) {
                        val reconciled = reconcileWithOptimisticPatches(vehicle.vin, freshStatus)
                        _uiState.update { current ->
                            current.copy(
                                statusesByVin = current.statusesByVin + (vehicle.vin to reconciled),
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                // Roll back optimistic patch & UI state on failure so the UI animates cleanly back
                if (domain != null) {
                    val map = activeOptimisticPatches[vehicle.vin]
                    if (previousPatch != null) {
                        map?.put(domain, previousPatch)
                    } else {
                        map?.remove(domain)
                    }
                }
                _uiState.update { current ->
                    val rolledBack = if (previousStatus != null) {
                        current.statusesByVin + (vehicle.vin to previousStatus)
                    } else {
                        current.statusesByVin
                    }
                    current.copy(
                        activeCommandType = null,
                        commandStageLabel = null,
                        statusesByVin = rolledBack,
                        errorCard = mapThrowable(t),
                    )
                }
            }
        }
    }

    private fun commandDomain(type: String): CommandDomain? = when (type) {
        "lock", "unlock" -> CommandDomain.LOCK
        "startClimate", "stopClimate" -> CommandDomain.CLIMATE
        "startCharge", "stopCharge" -> CommandDomain.CHARGE
        "setTargetSOC" -> CommandDomain.TARGET_SOC
        "setChargingSchedule" -> CommandDomain.SCHEDULE
        else -> null
    }

    private fun patchIsReflectedInServerStatus(patch: OptimisticPatch, server: VehicleStatusDto): Boolean =
        when (patch.command.type) {
            "lock" -> server.lockStatus.equals("locked", ignoreCase = true)
            "unlock" -> server.lockStatus.equals("unlocked", ignoreCase = true)
            "startClimate" -> server.climateStatus.airControlOn
            "stopClimate" -> !server.climateStatus.airControlOn
            "startCharge" -> server.evStatus?.charging == true
            "stopCharge" -> server.evStatus?.charging == false
            "setTargetSOC" -> {
                val acOk = patch.command.acLevel == null || server.evStatus?.targetSocAC?.toInt() == patch.command.acLevel
                val dcOk = patch.command.dcLevel == null || server.evStatus?.targetSocDC?.toInt() == patch.command.dcLevel
                acOk && dcOk
            }
            else -> false
        }

    private fun reconcileWithOptimisticPatches(
        vin: String,
        serverStatus: VehicleStatusDto,
        nowMs: Long = System.currentTimeMillis(),
    ): VehicleStatusDto {
        val patches = activeOptimisticPatches[vin] ?: return serverStatus
        if (patches.isEmpty()) return serverStatus
        var result = serverStatus
        val toRemove = mutableListOf<CommandDomain>()
        for ((domain, patch) in patches) {
            val settledByMatch = patchIsReflectedInServerStatus(patch, serverStatus)
            val syncedAfterCommand = serverStatus.syncDateMs != null &&
                serverStatus.syncDateMs!! >= patch.sentAtMs &&
                serverStatus.syncDateMs != patch.baselineSyncDateMs
            val expired = (nowMs - patch.sentAtMs) >= OPTIMISTIC_SETTLE_WINDOW_MS
            if (settledByMatch || syncedAfterCommand || expired) {
                toRemove.add(domain)
            } else {
                // Server cache is still stale from before the command — preserve the optimistic state
                result = applyOptimisticCommand(result, patch.command)
            }
        }
        toRemove.forEach { patches.remove(it) }
        return result
    }

    private fun applyOptimisticCommand(
        status: VehicleStatusDto,
        command: VehicleCommandDto,
    ): VehicleStatusDto = when (command.type) {
        "lock" -> status.copy(lockStatus = "locked")
        "unlock" -> status.copy(lockStatus = "unlocked")
        "startClimate" -> {
            val opts = command.climateOptions
            status.copy(
                climateStatus = status.climateStatus.copy(
                    airControlOn = true,
                    defrostOn = opts?.defrost ?: status.climateStatus.defrostOn,
                    steeringWheelHeatingOn = (opts?.steeringWheel ?: 0) > 0,
                    temperature = opts?.temperature ?: status.climateStatus.temperature,
                ),
            )
        }
        "stopClimate" -> status.copy(
            climateStatus = status.climateStatus.copy(
                airControlOn = false,
                defrostOn = false,
                steeringWheelHeatingOn = false,
            ),
        )
        "startCharge" -> status.copy(
            evStatus = status.evStatus?.copy(charging = true),
        )
        "stopCharge" -> status.copy(
            evStatus = status.evStatus?.copy(charging = false, chargeSpeed = 0.0),
        )
        "setTargetSOC" -> {
            val ev = status.evStatus
            status.copy(
                evStatus = ev?.copy(
                    targetSocAC = command.acLevel?.toDouble() ?: ev.targetSocAC,
                    targetSocDC = command.dcLevel?.toDouble() ?: ev.targetSocDC,
                ),
            )
        }
        "setChargingSchedule" -> {
            val ev = status.evStatus
            val sh = command.startHour
            val sm = command.startMinute
            val eh = command.endHour
            val em = command.endMinute
            if (ev != null && sh != null && sm != null && eh != null && em != null) {
                status.copy(
                    evStatus = ev.copy(
                        chargingSchedule = ChargingScheduleDto(
                            offPeakWindow = OffPeakWindowDto(
                                start = TimeOfDayDto(sh, sm),
                                end = TimeOfDayDto(eh, em),
                            ),
                            offPeakPreference = ev.chargingSchedule?.offPeakPreference,
                        ),
                    ),
                )
            } else {
                status
            }
        }
        else -> status
    }

    fun applyClimatePreset(preset: ClimatePreset) {
        sendCommand(VehicleCommandDto.startClimate(preset.options), preset.name)
    }

    fun setTargetSoc(acLevel: Int, dcLevel: Int) {
        sendCommand(
            VehicleCommandDto.setTargetSoc(acLevel, dcLevel),
            "Charge Limits (AC $acLevel% / DC $dcLevel%)",
        )
    }

    fun setChargingSchedule(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) {
        sendCommand(
            VehicleCommandDto.setChargingSchedule(startHour, startMinute, endHour, endMinute),
            "Off-Peak Schedule",
        )
    }

    fun fetchEvTrips() {
        val state = _uiState.value
        val vehicle = state.selectedVehicle ?: return
        val handle = state.activeClientHandle
        val token = state.authToken
        if (handle == 0L || token == null || state.isLoadingTrips) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingTrips = true, errorCard = null) }
            try {
                val trips = withContext(ioDispatcher) {
                    gateway.fetchEvTripSummary(handle, vehicle, token)
                }
                _uiState.update {
                    it.copy(
                        tripsByVin = it.tripsByVin + (vehicle.vin to trips),
                        isLoadingTrips = false,
                    )
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isLoadingTrips = false, errorCard = mapThrowable(t)) }
            }
        }
    }

    fun loadSurroundViewCaptures() {
        val state = _uiState.value
        val vehicle = state.selectedVehicle ?: return
        val handle = state.activeClientHandle
        val token = state.authToken
        if (handle == 0L || token == null || state.isLoadingSurroundView) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSurroundView = true, errorCard = null) }
            try {
                val captures = withContext(ioDispatcher) {
                    gateway.fetchSurroundViewCaptures(handle, vehicle, token)
                }
                _uiState.update {
                    it.copy(
                        surroundViewByVin = it.surroundViewByVin + (vehicle.vin to captures),
                        isLoadingSurroundView = false,
                    )
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isLoadingSurroundView = false, errorCard = mapThrowable(t)) }
            }
        }
    }

    fun loadSurroundViewImagery(capture: SurroundViewCaptureDto) {
        val state = _uiState.value
        val vehicle = state.selectedVehicle ?: return
        val handle = state.activeClientHandle
        val token = state.authToken
        if (handle == 0L || token == null || capture.isLoaded) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSurroundView = true, errorCard = null) }
            try {
                val loaded = withContext(ioDispatcher) {
                    gateway.fetchSurroundViewImagery(handle, capture, vehicle, token)
                }
                _uiState.update { current ->
                    val existing = current.surroundViewByVin[vehicle.vin].orEmpty()
                    val replaced = existing.map { if (it.id == loaded.id) loaded else it }
                    current.copy(
                        surroundViewByVin = current.surroundViewByVin + (vehicle.vin to replaced),
                        isLoadingSurroundView = false,
                    )
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isLoadingSurroundView = false, errorCard = mapThrowable(t)) }
            }
        }
    }

    fun requestNewSurroundViewCapture() {
        val state = _uiState.value
        val vehicle = state.selectedVehicle ?: return
        val handle = state.activeClientHandle
        val token = state.authToken
        if (handle == 0L || token == null || state.isRequestingSurroundCapture) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRequestingSurroundCapture = true,
                    commandStageLabel = "Requesting 360° camera capture from ${vehicle.model}…",
                    errorCard = null,
                )
            }
            try {
                withContext(ioDispatcher) {
                    gateway.requestSurroundViewCapture(handle, vehicle, token)
                }
                _uiState.update {
                    it.copy(
                        isRequestingSurroundCapture = false,
                        commandStageLabel = null,
                        statusBanner = "360° capture requested — check gallery in ~1 minute.",
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isRequestingSurroundCapture = false,
                        commandStageLabel = null,
                        errorCard = mapThrowable(t),
                    )
                }
            }
        }
    }

    // MARK: - Preferences & Presets

    fun setTemperatureUnit(unit: TemperatureDisplayUnit) = updatePreferences { it.copy(temperatureUnit = unit) }
    fun setDistanceUnit(unit: DistanceDisplayUnit) = updatePreferences { it.copy(distanceUnit = unit) }
    fun setThemePreference(theme: ThemePreference) = updatePreferences { it.copy(themePreference = theme) }
    fun setRedactPii(redact: Boolean) = updatePreferences { it.copy(redactPII = redact) }
    fun toggleChargeStatPriority() = updatePreferences {
        it.copy(preferRangeOverPercent = !it.preferRangeOverPercent)
    }
    fun setBiometricToConfirm(enabled: Boolean) = updatePreferences {
        it.copy(biometricToConfirm = enabled)
    }
    fun cycleVehicleTitleStyle() = updatePreferences {
        it.copy(vehicleTitleStyle = it.vehicleTitleStyle.next())
    }

    fun setSurroundViewHidden(vin: String, hidden: Boolean) {
        updatePreferences { prefs ->
            val updated = if (hidden) {
                prefs.hiddenSurroundViewVins + vin
            } else {
                prefs.hiddenSurroundViewVins - vin
            }
            prefs.copy(hiddenSurroundViewVins = updated)
        }
    }

    fun saveClimatePreset(preset: ClimatePreset) {
        updatePreferences { prefs ->
            val updated = prefs.climatePresets.filterNot { it.id == preset.id } + preset
            prefs.copy(climatePresets = updated)
        }
    }

    fun deleteClimatePreset(presetId: String) {
        updatePreferences { prefs ->
            prefs.copy(climatePresets = prefs.climatePresets.filterNot { it.id == presetId })
        }
    }

    // MARK: - Custom Car Photo Pipeline (Select -> Crop / Remove Background -> Save)

    fun clearCarPhotoError() = _uiState.update { it.copy(carPhotoError = null) }

    fun startCarPhotoEditFromUri(vin: String, sourceUri: String) {
        val processor = carPhotoProcessor ?: return
        if (_uiState.value.isProcessingCarPhoto) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingCarPhoto = true, carPhotoError = null) }
            val stageResult = withContext(ioDispatcher) { processor.stageDraftPhoto(vin, sourceUri) }
            stageResult.fold(
                onSuccess = { draftPath ->
                    _uiState.update {
                        it.copy(
                            isProcessingCarPhoto = false,
                            carPhotoError = null,
                            carPhotoDraft = CarPhotoDraft(
                                vin = vin,
                                sourcePath = draftPath,
                                cutoutPath = null,
                                removeBackground = false,
                                isExistingPhoto = false,
                            ),
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isProcessingCarPhoto = false,
                            carPhotoError = err.message ?: "Unable to open the selected photo.",
                        )
                    }
                },
            )
        }
    }

    fun startCarPhotoEditExisting(vin: String) {
        val existing = _uiState.value.preferences.customCarPhotos[vin] ?: return
        val alignedBase = carPhotoProcessor?.existingCutoutBasePath(vin)
        _uiState.update {
            it.copy(
                carPhotoError = null,
                carPhotoDraft = CarPhotoDraft(
                    vin = vin,
                    sourcePath = existing.originalPath,
                    cutoutPath = existing.cutoutPath,
                    cutoutBasePath = alignedBase,
                    removeBackground = existing.removeBackground,
                    isExistingPhoto = true,
                ),
            )
        }
    }

    fun toggleDraftRemoveBackground(
        enabled: Boolean,
        cropRect: NormalizedCropRect = NormalizedCropRect(),
    ) {
        val draft = _uiState.value.carPhotoDraft ?: return
        if (draft.isGeneratingCutout || draft.isSaving) return
        if (!enabled) {
            _uiState.update {
                it.copy(
                    carPhotoDraft = draft.copy(
                        removeBackground = false,
                        errorMessage = null,
                    ),
                )
            }
            return
        }
        val canReuseCachedCutout = cropRect.isFullImage &&
            !draft.cutoutPath.isNullOrBlank() &&
            java.io.File(draft.cutoutPath).exists()
        if (canReuseCachedCutout) {
            _uiState.update {
                it.copy(
                    carPhotoDraft = draft.copy(
                        removeBackground = true,
                        errorMessage = null,
                    ),
                )
            }
            return
        }
        val processor = carPhotoProcessor ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    carPhotoDraft = draft.copy(
                        isGeneratingCutout = true,
                        errorMessage = null,
                    ),
                )
            }
            val result = withContext(ioDispatcher) {
                processor.removeBackground(
                    vin = draft.vin,
                    sourcePath = draft.sourcePath,
                    cropRect = cropRect,
                    isDraft = true,
                )
            }
            result.fold(
                onSuccess = { cutout ->
                    _uiState.update { current ->
                        val active = current.carPhotoDraft ?: return@update current
                        current.copy(
                            carPhotoDraft = active.copy(
                                cutoutPath = cutout.cutoutPath,
                                cutoutBasePath = cutout.alignedBasePath,
                                removeBackground = true,
                                isGeneratingCutout = false,
                                errorMessage = null,
                                previewRevision = active.previewRevision + 1,
                            ),
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { current ->
                        val active = current.carPhotoDraft ?: return@update current
                        current.copy(
                            carPhotoDraft = active.copy(
                                removeBackground = false,
                                isGeneratingCutout = false,
                                errorMessage = err.message
                                    ?: "Background removal isn't ready on this device yet — kept the original photo.",
                            ),
                        )
                    }
                },
            )
        }
    }

    fun commitCarPhotoDraft(
        cropRect: NormalizedCropRect,
        maskStrokes: List<MaskBrushStroke> = emptyList(),
    ) {
        val draft = _uiState.value.carPhotoDraft ?: return
        val processor = carPhotoProcessor ?: return
        if (draft.isGeneratingCutout || draft.isSaving) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    carPhotoDraft = draft.copy(isSaving = true, errorMessage = null),
                )
            }
            val result = withContext(ioDispatcher) {
                processor.commitEditedPhoto(
                    vin = draft.vin,
                    sourcePath = draft.sourcePath,
                    cropRect = cropRect,
                    removeBackground = draft.removeBackground,
                    previewCutoutPath = draft.cutoutPath,
                    alignedBasePath = draft.activeRestoreBasePath,
                    maskStrokes = maskStrokes,
                )
            }
            result.fold(
                onSuccess = { savedPhoto ->
                    updatePreferences { prefs ->
                        prefs.copy(customCarPhotos = prefs.customCarPhotos + (draft.vin to savedPhoto))
                    }
                    _uiState.update {
                        it.copy(
                            carPhotoDraft = null,
                            carPhotoError = null,
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { current ->
                        val active = current.carPhotoDraft ?: return@update current
                        current.copy(
                            carPhotoDraft = active.copy(
                                isSaving = false,
                                errorMessage = err.message ?: "Unable to save cropped vehicle photo.",
                            ),
                        )
                    }
                },
            )
        }
    }

    fun cancelCarPhotoDraft() {
        val draft = _uiState.value.carPhotoDraft ?: return
        _uiState.update { it.copy(carPhotoDraft = null, carPhotoError = null) }
        viewModelScope.launch {
            carPhotoProcessor?.let { processor ->
                withContext(ioDispatcher) { processor.discardDraft(draft.vin) }
            }
        }
    }

    fun resetCustomCarPhoto(vin: String) {
        viewModelScope.launch {
            carPhotoProcessor?.let { processor ->
                withContext(ioDispatcher) { processor.deletePhotos(vin) }
            }
            updatePreferences { prefs ->
                prefs.copy(customCarPhotos = prefs.customCarPhotos - vin)
            }
            _uiState.update { it.copy(carPhotoDraft = null, carPhotoError = null) }
        }
    }

    private fun updatePreferences(mutate: (AppPreferences) -> AppPreferences) {
        val updated = mutate(_uiState.value.preferences)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch {
            withContext(ioDispatcher) { sessionRepository.savePreferences(updated) }
        }
    }

    // MARK: - Logs

    fun setLogFilter(filter: LogFilter) = _uiState.update { it.copy(logFilter = filter) }
    fun selectLog(id: String) = _uiState.update { it.copy(selectedLogId = id) }
    fun clearLogs() = _uiState.update { it.copy(httpLogs = emptyList(), swiftLogs = emptyList(), selectedLogId = null) }
    fun buildExportableLogsJson(): String = ExportJson.encodeToString(_uiState.value.httpLogs)

    // MARK: - Internal Helpers

    private suspend fun persistActiveAccountMutation(mutate: (StoredAccount) -> StoredAccount) {
        val active = _uiState.value.activeAccount ?: return
        val updated = mutate(active)
        val newState = withContext(ioDispatcher) {
            sessionRepository.upsertAccount(updated, makeActive = true)
        }
        _uiState.update { it.copy(accountsState = newState) }
    }

    private suspend fun releaseActiveClient() {
        val handle = _uiState.value.activeClientHandle
        if (handle != 0L) {
            withContext(ioDispatcher) { gateway.destroyClient(handle) }
            _uiState.update { it.copy(activeClientHandle = 0L) }
        }
    }

    private fun mapThrowable(t: Throwable): UserFeedbackError = when (t) {
        is BetterBlueApiException -> mapFriendlyError(t.error)
        else -> UserFeedbackError(
            title = "Something went wrong",
            message = t.message ?: "Please check your connection and try again.",
            action = RecoveryAction.RETRY,
        )
    }

    private fun mapFriendlyError(error: APIErrorDto): UserFeedbackError = when (error.errorType) {
        "invalidCredentials" -> UserFeedbackError(
            title = "Check your email or password",
            message = error.message.ifBlank { "The brand server rejected your sign-in credentials." },
            action = RecoveryAction.REAUTHENTICATE,
        )
        "invalidPin" -> UserFeedbackError(
            title = "Service PIN not accepted",
            message = error.message.ifBlank { "Update your service PIN in Sign-In settings and try again." },
            action = RecoveryAction.REAUTHENTICATE,
        )
        "invalidVehicleSession", "failedRetryLogin" -> UserFeedbackError(
            title = "Session expired",
            message = "Your connection to the vehicle cloud expired. Sign in again to refresh it.",
            action = RecoveryAction.REAUTHENTICATE,
        )
        "concurrentRequest" -> UserFeedbackError(
            title = "Vehicle is busy",
            message = "Another remote request is already running. Wait a moment and try again.",
            action = RecoveryAction.RETRY,
        )
        "statusVerificationTimeout" -> UserFeedbackError(
            title = "Command sent — awaiting confirmation",
            message = "The vehicle accepted your request, though status updates can take a minute to appear.",
            action = RecoveryAction.RETRY,
        )
        "featureNotSupported" -> UserFeedbackError(
            title = "Not supported by this vehicle",
            message = error.message,
            action = RecoveryAction.OPEN_DIAGNOSTICS,
        )
        else -> UserFeedbackError(
            title = error.displayLabel.ifBlank { "Request failed" },
            message = error.message.ifBlank { "Unexpected response from the vehicle server." },
            action = RecoveryAction.RETRY,
        )
    }

    override fun onCleared() {
        val handle = _uiState.value.activeClientHandle
        if (handle != 0L) {
            runCatching { gateway.destroyClient(handle) }
        }
        networkMonitor.stop()
        super.onCleared()
    }

    class Factory(
        private val gateway: BetterBlueGateway,
        private val sessionRepository: SessionRepository,
        private val credentialVault: CredentialVault,
        private val locationResolver: LocationAddressResolver,
        private val networkMonitor: NetworkStatusMonitor,
        private val carPhotoProcessor: CarPhotoProcessor? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = BetterBlueViewModel(
            gateway = gateway,
            sessionRepository = sessionRepository,
            credentialVault = credentialVault,
            locationResolver = locationResolver,
            networkMonitor = networkMonitor,
            carPhotoProcessor = carPhotoProcessor,
        ) as T
    }
}
