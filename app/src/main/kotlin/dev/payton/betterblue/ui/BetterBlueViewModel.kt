package dev.payton.betterblue.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.payton.betterblue.assistant.AssistantShortcutPublisher
import dev.payton.betterblue.bridge.APIErrorDto
import dev.payton.betterblue.bridge.AuthTokenDto
import dev.payton.betterblue.bridge.BetterBlueApiException
import dev.payton.betterblue.bridge.BetterBlueGateway
import dev.payton.betterblue.bridge.Brand
import dev.payton.betterblue.bridge.BridgeEvent
import dev.payton.betterblue.bridge.ClientConfigDto
import dev.payton.betterblue.bridge.ClimateOptionsDto
import dev.payton.betterblue.bridge.EvTripSummaryDto
import dev.payton.betterblue.bridge.HttpLogDto
import dev.payton.betterblue.bridge.MfaChallenge
import dev.payton.betterblue.bridge.MfaMethod
import dev.payton.betterblue.bridge.Region
import dev.payton.betterblue.bridge.RuntimeStatus
import dev.payton.betterblue.bridge.SurroundViewCaptureDto
import dev.payton.betterblue.bridge.SwiftLogDto
import dev.payton.betterblue.bridge.VehicleCommandDto
import dev.payton.betterblue.bridge.VehicleDto
import dev.payton.betterblue.bridge.VehicleStatusDto
import dev.payton.betterblue.data.AccountCredentials
import dev.payton.betterblue.data.AppPreferences
import dev.payton.betterblue.data.CachedAccountSnapshot
import dev.payton.betterblue.data.CachedAddress
import dev.payton.betterblue.data.CarPhotoBitmapCache
import dev.payton.betterblue.data.CarPhotoProcessor
import dev.payton.betterblue.data.ClimatePreset
import dev.payton.betterblue.data.CredentialVault
import dev.payton.betterblue.data.CustomCarPhoto
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.data.LaunchCacheSnapshot
import dev.payton.betterblue.data.LaunchCacheStore
import dev.payton.betterblue.data.LocationAddressResolver
import dev.payton.betterblue.data.MaskBrushStroke
import dev.payton.betterblue.data.NetworkStatusMonitor
import dev.payton.betterblue.data.NormalizedCropRect
import dev.payton.betterblue.data.OptimisticStatusReconciler
import dev.payton.betterblue.data.SessionRepository
import dev.payton.betterblue.data.StoredAccount
import dev.payton.betterblue.data.StoredAccountsState
import dev.payton.betterblue.data.TemperatureDisplayUnit
import dev.payton.betterblue.data.ThemePreference
import dev.payton.betterblue.widget.WidgetRefresher
import dev.payton.betterblue.widget.WidgetSnapshotStore
import dev.payton.betterblue.widget.WidgetStateSnapshot
import dev.payton.betterblue.widget.WidgetVehicleSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
    val hasCachedSession: Boolean = false,
    val isRestoringSession: Boolean = false,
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
    val isBackgroundSyncing: Boolean = false,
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

    val isLiveConnected: Boolean get() = authToken != null && activeClientHandle != 0L
    val isSignedIn: Boolean get() = isLiveConnected || hasCachedSession
    val showOnboarding: Boolean get() = (!isBootstrapping && !isSignedIn && !isRestoringSession) || isAddingAccount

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
    private val widgetSnapshotStore: WidgetSnapshotStore? = null,
    private val widgetRefresher: WidgetRefresher? = null,
    private val shortcutPublisher: AssistantShortcutPublisher? = null,
    private val launchCacheStore: LaunchCacheStore? = null,
    private val nowProvider: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private companion object {
        const val MAX_LOGS = 200
        val ExportJson = Json { prettyPrint = true; encodeDefaults = true }
    }

    private val cachedAddressesByVin = mutableMapOf<String, CachedAddress>()
    private var vehiclesUpdatedAtMs: Long = 0L
    private val tripsRefreshedThisSession = mutableSetOf<String>()
    private var sessionRestoreJob: Job? = null
    private var sessionReadyDeferred: CompletableDeferred<Boolean>? = null
    private var runtimeInitDeferred: Deferred<Result<RuntimeStatus>>? = null
    private var lastReusedTokenFromCache: Boolean = false

    private val _uiState = MutableStateFlow(buildInitialUiState())
    val uiState: StateFlow<BetterBlueUiState> = _uiState.asStateFlow()

    private val activeOptimisticPatches =
        mutableMapOf<String, MutableMap<OptimisticStatusReconciler.CommandDomain, OptimisticStatusReconciler.OptimisticPatch>>()
    private var lastRetryAction: (() -> Unit)? = null

    init {
        observeNetwork()
        observeBridgeEvents()
        bootstrapAndAutoResume()
    }

    /**
     * Synchronously hydrates Frame-0 UI state from [LaunchCacheStore] so
     * returning users land directly on the populated Vehicle Page without
     * flashing bootstrapping, sign-in, or vehicle loading screens.
     */
    private fun buildInitialUiState(): BetterBlueUiState {
        val online = networkMonitor.isOnline.value
        val cached = runCatching { launchCacheStore?.peekSync() }.getOrNull()
            ?: return BetterBlueUiState(isOnline = online)

        val active = cached.activeAccount
        val nowMs = nowProvider()

        if (active == null) {
            return BetterBlueUiState(
                isOnline = online,
                isBootstrapping = !cached.knownEmptyAccounts,
                preferences = cached.preferences,
            )
        }

        if (!active.canAutoResume(nowMs)) {
            return BetterBlueUiState(
                isOnline = online,
                isBootstrapping = false,
                onboardingStep = OnboardingStep.ENTER_CREDENTIALS,
                preferences = cached.preferences,
                brand = active.brand,
                region = active.region,
                username = active.username,
                staySignedIn = active.staySignedIn,
            )
        }

        active.addressesByVin.forEach { (vin, addr) ->
            cachedAddressesByVin[vin] = addr
        }
        vehiclesUpdatedAtMs = active.vehiclesUpdatedAtMs

        val chosenVin = active.selectedVin?.takeIf { vin -> active.vehicles.any { it.vin == vin } }
            ?: active.vehicles.firstOrNull()?.vin

        return BetterBlueUiState(
            isOnline = online,
            isBootstrapping = false,
            hasCachedSession = true,
            isRestoringSession = true,
            preferences = cached.preferences,
            brand = active.brand,
            region = active.region,
            username = active.username,
            staySignedIn = active.staySignedIn,
            optionalFeatures = active.optionalFeatures,
            vehicles = active.vehicles,
            selectedVin = chosenVin,
            statusesByVin = active.statusesByVin,
            addressesByVin = active.addressesByVin.mapValues { it.value.address },
            tripsByVin = active.tripsByVin,
        )
    }

    private fun isAccountResumable(account: StoredAccount, nowMs: Long = nowProvider()): Boolean {
        val hasValidToken = account.authToken?.isValid(nowMs) == true
        val hasRefresh = !account.refreshToken.isNullOrBlank() || !account.authToken?.refreshToken.isNullOrBlank()
        val hasEncrypted = !account.encryptedCredentials.isNullOrBlank()
        return hasValidToken || hasRefresh || hasEncrypted
    }

    private fun completeSessionDeferred(ready: Boolean) {
        sessionReadyDeferred?.let { deferred ->
            if (!deferred.isCompleted) {
                deferred.complete(ready)
            }
        }
    }

    private fun observeNetwork() {
        viewModelScope.launch {
            var previouslyOnline = networkMonitor.isOnline.value
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
                if (online && !previouslyOnline) {
                    val state = _uiState.value
                    val active = state.activeAccount
                    if (
                        active != null &&
                        state.hasCachedSession &&
                        !state.isLiveConnected &&
                        !state.isRestoringSession &&
                        !state.isAuthenticating &&
                        state.mfaChallenge == null &&
                        isAccountResumable(active, nowProvider())
                    ) {
                        triggerBackgroundReconnect(active)
                    }
                }
                previouslyOnline = online
            }
        }
    }

    private fun triggerBackgroundReconnect(account: StoredAccount) {
        sessionRestoreJob?.cancel()
        sessionReadyDeferred = CompletableDeferred()
        _uiState.update { it.copy(isRestoringSession = true, errorCard = null) }
        sessionRestoreJob = viewModelScope.launch {
            val initResult = ensureRuntimeInitialized()
            if (initResult.isFailure) {
                _uiState.update { it.copy(isRestoringSession = false) }
                completeSessionDeferred(false)
                return@launch
            }
            attemptAutoResume(account = account, preDecrypted = null, silent = true)
        }
    }

    private suspend fun ensureRuntimeInitialized(): Result<RuntimeStatus> {
        val existing = runtimeInitDeferred
        val deferred = if (existing != null && !existing.isCancelled) {
            existing
        } else {
            viewModelScope.async(ioDispatcher) { runCatching { gateway.initialize() } }
                .also { runtimeInitDeferred = it }
        }
        val result = deferred.await()
        result.onSuccess { status ->
            if (_uiState.value.runtimeStatus == null) {
                _uiState.update { it.copy(runtimeStatus = status, runtimeError = null) }
            }
        }
        return result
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
        if (_uiState.value.isRestoringSession) {
            sessionReadyDeferred = CompletableDeferred()
        }

        // Launch native Swift initialization in parallel — never blocks local auth or Frame-0 UI!
        val initDeferred = viewModelScope.async(ioDispatcher) {
            runCatching { gateway.initialize() }
        }
        runtimeInitDeferred = initDeferred

        sessionRestoreJob = viewModelScope.launch {
            val prefsDeferred = async(ioDispatcher) {
                runCatching { sessionRepository.loadPreferences() }.getOrDefault(AppPreferences())
            }
            val accountsDeferred = async(ioDispatcher) {
                runCatching { sessionRepository.loadAccountsState() }.getOrDefault(StoredAccountsState())
            }
            val widgetDeferred = async(ioDispatcher) {
                widgetSnapshotStore?.let { runCatching { it.load() }.getOrNull() }
            }

            val prefs = prefsDeferred.await()
            val accountsState = accountsDeferred.await()
            val widgetSnap = widgetDeferred.await()

            val active = accountsState.accounts.firstOrNull { it.accountKey == accountsState.activeAccountKey }
                ?: accountsState.accounts.firstOrNull()
            val nowMs = nowProvider()
            val canAutoResume = active != null && isAccountResumable(active, nowMs)

            val existingCache = runCatching { launchCacheStore?.peekSync() }.getOrNull()
            val acctCache = active?.let { existingCache?.accounts?.get(it.accountKey) }
            val widgetMatchesActive = widgetSnap != null &&
                widgetSnap.vehicles.isNotEmpty() &&
                (active == null || widgetSnap.activeAccountKey == null || widgetSnap.activeAccountKey == active.accountKey)

            // Absorb any active optimistic patches written by widgets/Assistant while closed
            if (canAutoResume && widgetMatchesActive) {
                for ((vin, patches) in widgetSnap.activePatchesByVin) {
                    if (patches.isNotEmpty()) {
                        val dest = activeOptimisticPatches.getOrPut(vin) { mutableMapOf() }
                        patches.forEach { (domain, patch) ->
                            val existing = dest[domain]
                            if (existing == null || patch.sentAtMs > existing.sentAtMs) {
                                dest[domain] = patch
                            }
                        }
                    }
                }
            }

            val currentBeforeReconcile = _uiState.value
            val mergedVehicles: List<VehicleDto> = when {
                !canAutoResume -> emptyList()
                currentBeforeReconcile.vehicles.isNotEmpty() &&
                    existingCache?.activeAccountKey == active.accountKey -> currentBeforeReconcile.vehicles
                acctCache != null && acctCache.vehicles.isNotEmpty() -> acctCache.vehicles
                widgetMatchesActive -> widgetSnap.vehicles.map { it.toVehicleDto() }
                else -> emptyList()
            }

            val mergedStatuses = mutableMapOf<String, VehicleStatusDto>()
            if (canAutoResume) {
                acctCache?.statusesByVin?.let { mergedStatuses.putAll(it) }
                currentBeforeReconcile.statusesByVin.forEach { (vin, st) ->
                    val prev = mergedStatuses[vin]
                    if (prev == null || st.lastUpdatedMs >= prev.lastUpdatedMs) {
                        mergedStatuses[vin] = st
                    }
                }
                if (widgetMatchesActive) {
                    for (wv in widgetSnap.vehicles) {
                        val incoming = wv.status ?: continue
                        val prev = mergedStatuses[wv.vin]
                        if (prev == null || incoming.lastUpdatedMs >= prev.lastUpdatedMs) {
                            mergedStatuses[wv.vin] = incoming
                        }
                    }
                }
            }

            val mergedAddresses = if (canAutoResume) {
                acctCache?.addressesByVin?.forEach { (vin, addr) ->
                    cachedAddressesByVin.putIfAbsent(vin, addr)
                }
                cachedAddressesByVin.mapValues { it.value.address }
            } else {
                cachedAddressesByVin.clear()
                emptyMap()
            }

            val mergedTrips = if (canAutoResume) {
                acctCache?.tripsByVin?.ifEmpty { currentBeforeReconcile.tripsByVin }
                    ?: currentBeforeReconcile.tripsByVin
            } else {
                emptyMap()
            }

            val mergedFeatures = if (canAutoResume) {
                acctCache?.optionalFeatures?.ifEmpty { currentBeforeReconcile.optionalFeatures }
                    ?: currentBeforeReconcile.optionalFeatures
            } else {
                emptySet()
            }

            val chosenVin = if (canAutoResume) {
                currentBeforeReconcile.selectedVin?.takeIf { vin -> mergedVehicles.any { it.vin == vin } }
                    ?: acctCache?.selectedVin?.takeIf { vin -> mergedVehicles.any { it.vin == vin } }
                    ?: widgetSnap?.takeIf { widgetMatchesActive }?.activeVin?.takeIf { vin ->
                        mergedVehicles.any { it.vin == vin }
                    }
                    ?: mergedVehicles.firstOrNull()?.vin
            } else {
                null
            }

            if (acctCache != null && acctCache.vehiclesUpdatedAtMs > vehiclesUpdatedAtMs) {
                vehiclesUpdatedAtMs = acctCache.vehiclesUpdatedAtMs
            }

            val initialBrand = active?.brand ?: Brand.HYUNDAI
            val initialRegion = active?.region ?: Region.USA
            if (canAutoResume && (sessionReadyDeferred == null || sessionReadyDeferred?.isCompleted == true)) {
                sessionReadyDeferred = CompletableDeferred()
            }

            // Single atomic update: isBootstrapping=false and hasCachedSession/isRestoringSession
            // flip together so showOnboarding NEVER flashes true for returning users.
            _uiState.update { current ->
                current.copy(
                    isBootstrapping = false,
                    hasCachedSession = canAutoResume,
                    isRestoringSession = canAutoResume,
                    onboardingStep = if (!canAutoResume && active != null) {
                        OnboardingStep.ENTER_CREDENTIALS
                    } else {
                        current.onboardingStep
                    },
                    preferences = prefs,
                    accountsState = accountsState,
                    brand = initialBrand,
                    region = initialRegion,
                    username = active?.username.orEmpty(),
                    staySignedIn = active?.staySignedIn ?: true,
                    optionalFeatures = mergedFeatures,
                    vehicles = mergedVehicles,
                    selectedVin = chosenVin,
                    statusesByVin = mergedStatuses,
                    addressesByVin = mergedAddresses,
                    tripsByVin = mergedTrips,
                )
            }

            persistLaunchCacheAsync()

            // Decrypt Keystore credentials concurrently while Swift runtime initializes
            val decryptedDeferred = if (canAutoResume && !active.encryptedCredentials.isNullOrBlank()) {
                async(ioDispatcher) {
                    runCatching { credentialVault.decrypt(active.encryptedCredentials) }.getOrNull()
                }
            } else {
                null
            }

            val runtimeResult = initDeferred.await()
            runtimeResult.fold(
                onSuccess = { status ->
                    _uiState.update {
                        it.copy(
                            runtimeStatus = status,
                            runtimeError = null,
                        )
                    }

                    // Populate troubleshooting guide & onboarding region metadata without blocking auth
                    viewModelScope.launch {
                        loadRuntimeMetadataAsync(initialBrand, active?.region)
                    }

                    if (canAutoResume) {
                        val preDecrypted = decryptedDeferred?.await()
                        attemptAutoResume(
                            account = active,
                            preDecrypted = preDecrypted,
                            silent = true,
                        )
                    } else {
                        completeSessionDeferred(false)
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isBootstrapping = false,
                            isRestoringSession = false,
                            runtimeError = err.message ?: "Unable to start BetterBlueKit engine",
                        )
                    }
                    completeSessionDeferred(false)
                },
            )
        }
    }

    private suspend fun loadRuntimeMetadataAsync(targetBrand: Brand, preferredRegion: Region?) {
        val troubleshootingDeferred = viewModelScope.async(ioDispatcher) {
            runCatching { gateway.troubleshootingMarkdown() }.getOrDefault("")
        }
        val supportedDeferred = viewModelScope.async(ioDispatcher) {
            runCatching { gateway.supportedRegions(targetBrand) }.getOrDefault(listOf(Region.USA))
        }
        val betaDeferred = viewModelScope.async(ioDispatcher) {
            runCatching { gateway.betaRegions(targetBrand) }.getOrDefault(emptySet())
        }

        val troubleshooting = troubleshootingDeferred.await()
        val supported = supportedDeferred.await()
        val beta = betaDeferred.await()
        val resolvedRegion = preferredRegion?.takeIf { it in supported }
            ?: supported.firstOrNull()
            ?: Region.USA
        val pinReq = withContext(ioDispatcher) {
            runCatching { gateway.requiresPin(targetBrand, resolvedRegion) }.getOrDefault(true)
        }

        _uiState.update { current ->
            if (current.brand != targetBrand) {
                current.copy(troubleshootingMarkdown = troubleshooting)
            } else {
                current.copy(
                    troubleshootingMarkdown = troubleshooting,
                    supportedRegions = supported,
                    betaRegions = beta,
                    region = current.region.takeIf { it in supported } ?: resolvedRegion,
                    requiresPin = pinReq,
                )
            }
        }
    }

    private suspend fun attemptAutoResume(
        account: StoredAccount,
        preDecrypted: AccountCredentials? = null,
        silent: Boolean = true,
    ) {
        val decrypted = preDecrypted ?: account.encryptedCredentials?.let { ciphertext ->
            withContext(ioDispatcher) { runCatching { credentialVault.decrypt(ciphertext) }.getOrNull() }
        }
        val nowMs = nowProvider()
        val hasReusableToken = account.authToken?.isValid(nowMs) == true
        val hasRefreshToken = !account.refreshToken.isNullOrBlank() || !account.authToken?.refreshToken.isNullOrBlank()
        if (!hasReusableToken && !hasRefreshToken && decrypted == null) {
            // Needs user password; keep cached dashboard with re-auth prompt if populated, else Step 2.
            val hasCachedVehicles = _uiState.value.vehicles.isNotEmpty()
            _uiState.update {
                it.copy(
                    isRestoringSession = false,
                    hasCachedSession = hasCachedVehicles,
                    onboardingStep = OnboardingStep.ENTER_CREDENTIALS,
                    username = account.username,
                    brand = account.brand,
                    region = account.region,
                    errorCard = if (hasCachedVehicles) {
                        UserFeedbackError(
                            title = "Session expired",
                            message = "Sign in again to refresh live vehicle data and send commands.",
                            action = RecoveryAction.REAUTHENTICATE,
                        )
                    } else {
                        null
                    },
                )
            }
            completeSessionDeferred(false)
            return
        }

        // If offline on launch and we already have a cached vehicle dashboard, stay calmly offline
        // and auto-reconnect as soon as connectivity returns.
        if (silent && !_uiState.value.isOnline && _uiState.value.vehicles.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    isRestoringSession = false,
                    isBackgroundSyncing = false,
                    brand = account.brand,
                    region = account.region,
                    username = account.username,
                    password = decrypted?.password.orEmpty(),
                    pin = decrypted?.pin.orEmpty(),
                    staySignedIn = account.staySignedIn,
                )
            }
            completeSessionDeferred(false)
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
            isSilentResume = silent,
            reuseExistingEncryptedCreds = true,
        )
    }

    // MARK: - Navigation & Onboarding

    fun selectSection(section: AppSection) {
        _uiState.update { it.copy(selectedSection = section, isAddingAccount = false) }
        if (section == AppSection.TRIPS) {
            val state = _uiState.value
            val vehicle = state.selectedVehicle
            if (
                vehicle != null &&
                vehicle.hasElectricCapability &&
                state.supportsEvTrips &&
                state.selectedTrips.isNotEmpty() &&
                vehicle.vin !in tripsRefreshedThisSession &&
                !state.isLoadingTrips
            ) {
                fetchEvTrips(silent = true)
            }
        }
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
        sessionRestoreJob?.cancel()
        sessionReadyDeferred = CompletableDeferred()
        sessionRestoreJob = viewModelScope.launch {
            val updatedAccounts = withContext(ioDispatcher) {
                sessionRepository.setActiveAccount(accountKey)
            }
            releaseActiveClient()

            val targetCache = runCatching { launchCacheStore?.peekSync()?.accounts?.get(accountKey) }.getOrNull()
            val canResume = isAccountResumable(target, nowProvider())
            cachedAddressesByVin.clear()
            targetCache?.addressesByVin?.forEach { (vin, addr) -> cachedAddressesByVin[vin] = addr }
            vehiclesUpdatedAtMs = targetCache?.vehiclesUpdatedAtMs ?: 0L
            tripsRefreshedThisSession.clear()

            val cachedVehicles = if (canResume) targetCache?.vehicles.orEmpty() else emptyList()
            val chosenVin = targetCache?.selectedVin?.takeIf { vin -> cachedVehicles.any { it.vin == vin } }
                ?: cachedVehicles.firstOrNull()?.vin

            _uiState.update {
                it.copy(
                    accountsState = updatedAccounts,
                    authToken = null,
                    hasCachedSession = canResume,
                    isRestoringSession = canResume,
                    optionalFeatures = if (canResume) targetCache?.optionalFeatures.orEmpty() else emptySet(),
                    vehicles = cachedVehicles,
                    selectedVin = chosenVin,
                    statusesByVin = if (canResume) targetCache?.statusesByVin.orEmpty() else emptyMap(),
                    addressesByVin = if (canResume) cachedAddressesByVin.mapValues { e -> e.value.address } else emptyMap(),
                    tripsByVin = if (canResume) targetCache?.tripsByVin.orEmpty() else emptyMap(),
                    surroundViewByVin = emptyMap(),
                    selectedSection = AppSection.VEHICLE,
                    isAddingAccount = false,
                    errorCard = null,
                )
            }
            persistLaunchCacheAsync()
            if (ensureRuntimeInitialized().isSuccess) {
                attemptAutoResume(account = target, preDecrypted = null, silent = true)
            } else {
                _uiState.update { it.copy(isRestoringSession = false) }
                completeSessionDeferred(false)
            }
        }
    }

    fun removeAccount(accountKey: String) {
        viewModelScope.launch {
            val wasActive = _uiState.value.accountsState.activeAccountKey == accountKey
            if (wasActive) {
                sessionRestoreJob?.cancel()
            }
            val updated = withContext(ioDispatcher) { sessionRepository.removeAccount(accountKey) }
            if (wasActive) {
                releaseActiveClient()
                cachedAddressesByVin.clear()
                vehiclesUpdatedAtMs = 0L
                tripsRefreshedThisSession.clear()
            }
            val next = if (wasActive) updated.accounts.firstOrNull() else null
            val nextResumable = next != null && isAccountResumable(next, nowProvider())
            val nextCache = next?.let {
                runCatching { launchCacheStore?.peekSync()?.accounts?.get(it.accountKey) }.getOrNull()
            }
            if (wasActive && nextResumable && nextCache != null) {
                nextCache.addressesByVin.forEach { (vin, addr) -> cachedAddressesByVin[vin] = addr }
                vehiclesUpdatedAtMs = nextCache.vehiclesUpdatedAtMs
            }

            _uiState.update { state ->
                if (!wasActive) {
                    state.copy(
                        accountsState = updated,
                        statusBanner = "Removed saved account.",
                    )
                } else {
                    val nextVehicles = if (nextResumable) nextCache?.vehicles.orEmpty() else emptyList()
                    val nextVin = nextCache?.selectedVin?.takeIf { vin -> nextVehicles.any { it.vin == vin } }
                        ?: nextVehicles.firstOrNull()?.vin
                    state.copy(
                        accountsState = updated,
                        authToken = null,
                        hasCachedSession = nextResumable,
                        isRestoringSession = nextResumable,
                        optionalFeatures = if (nextResumable) nextCache?.optionalFeatures.orEmpty() else emptySet(),
                        vehicles = nextVehicles,
                        selectedVin = nextVin,
                        statusesByVin = if (nextResumable) nextCache?.statusesByVin.orEmpty() else emptyMap(),
                        addressesByVin = if (nextResumable) cachedAddressesByVin.mapValues { e -> e.value.address } else emptyMap(),
                        tripsByVin = if (nextResumable) nextCache?.tripsByVin.orEmpty() else emptyMap(),
                        surroundViewByVin = emptyMap(),
                        statusBanner = "Removed saved account.",
                    )
                }
            }
            persistLaunchCacheNow(removedAccountKeys = setOf(accountKey))
            if (wasActive) {
                pushWidgetSnapshotAsync()
                if (next != null) {
                    sessionReadyDeferred = CompletableDeferred()
                    if (ensureRuntimeInitialized().isSuccess) {
                        attemptAutoResume(account = next, preDecrypted = null, silent = true)
                    } else {
                        _uiState.update { it.copy(isRestoringSession = false) }
                        completeSessionDeferred(false)
                    }
                } else {
                    completeSessionDeferred(false)
                }
            }
        }
    }

    fun signOut() {
        val activeKey = _uiState.value.activeAccount?.accountKey
        sessionRestoreJob?.cancel()
        completeSessionDeferred(false)
        sessionReadyDeferred = null
        viewModelScope.launch {
            releaseActiveClient()
            if (activeKey != null) {
                val current = _uiState.value.activeAccount
                if (current != null) {
                    val cleared = current.copy(
                        authToken = null,
                        refreshToken = null,
                        encryptedCredentials = null,
                        staySignedIn = false,
                    )
                    val updated = withContext(ioDispatcher) {
                        sessionRepository.upsertAccount(cleared, makeActive = true)
                    }
                    _uiState.update { it.copy(accountsState = updated) }
                }
            }
            cachedAddressesByVin.clear()
            vehiclesUpdatedAtMs = 0L
            tripsRefreshedThisSession.clear()
            activeOptimisticPatches.clear()
            _uiState.update {
                it.copy(
                    authToken = null,
                    activeClientHandle = 0L,
                    hasCachedSession = false,
                    isRestoringSession = false,
                    isBackgroundSyncing = false,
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
            persistLaunchCacheNow(
                clearedAccountKeys = setOfNotNull(activeKey),
            )
            pushWidgetSnapshot()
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
        isSilentResume: Boolean = false,
        reuseExistingEncryptedCreds: Boolean = false,
    ) {
        lastRetryAction = { signIn(forceFreshLogin) }
        val key = StoredAccount.keyFor(brand, region, username)
        val existing = _uiState.value.accountsState.accounts.firstOrNull { it.accountKey == key }

        val encryptedCreds = when {
            !staySignedIn -> null
            reuseExistingEncryptedCreds && !existing?.encryptedCredentials.isNullOrBlank() -> existing.encryptedCredentials
            password.isNotBlank() || pin.isNotBlank() -> withContext(ioDispatcher) {
                credentialVault.encrypt(AccountCredentials(password = password, pin = pin))
            }
            else -> existing?.encryptedCredentials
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
        val nowMs = nowProvider()
        if (password.isBlank() && effectiveRefresh.isNullOrBlank() && account.authToken?.isValid(nowMs) != true) {
            _uiState.update {
                it.copy(
                    isAuthenticating = false,
                    isRestoringSession = false,
                    errorCard = UserFeedbackError(
                        title = "Password required",
                        message = "Enter your password or a refresh token to sign in.",
                    ),
                )
            }
            completeSessionDeferred(false)
            return
        }

        _uiState.update {
            it.copy(
                isAuthenticating = !isSilentResume,
                isRestoringSession = isSilentResume,
                errorCard = if (isSilentResume) it.errorCard else null,
                statusBanner = if (isSilentResume) {
                    it.statusBanner
                } else {
                    "Connecting to ${brand.displayName} ${region.displayName}..."
                },
                mfaChallenge = null,
                mfaCodeSent = false,
                mfaCode = "",
            )
        }

        try {
            if (ensureRuntimeInitialized().isFailure) {
                throw IllegalStateException("Unable to initialize BetterBlueKit runtime")
            }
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
                if (!isSilentResume) {
                    _uiState.update { it.copy(statusBanner = "Registering this device...") }
                }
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
            val needsAccountWrite = existing == null ||
                account != existing ||
                _uiState.value.accountsState.activeAccountKey != account.accountKey
            val updatedAccounts = if (needsAccountWrite) {
                withContext(ioDispatcher) { sessionRepository.upsertAccount(account, makeActive = true) }
            } else {
                _uiState.value.accountsState
            }
            _uiState.update {
                it.copy(
                    activeClientHandle = handle,
                    optionalFeatures = features,
                    accountsState = updatedAccounts,
                )
            }

            val reusable = account.authToken?.takeIf { !forceFreshLogin && it.isValid(nowProvider()) }
            lastReusedTokenFromCache = reusable != null
            val token = reusable ?: run {
                if (!isSilentResume) {
                    _uiState.update { it.copy(statusBanner = "Signing in...") }
                }
                withContext(ioDispatcher) { gateway.login(handle) }
            }

            completeAuthenticatedSession(account, token, isSilentResume = isSilentResume)
        } catch (e: BetterBlueApiException) {
            val challenge = e.error.toMfaChallenge()
            if (challenge != null) {
                val defaultMethod = if (challenge.hasEmail) MfaMethod.EMAIL else MfaMethod.SMS
                _uiState.update {
                    it.copy(
                        isAuthenticating = false,
                        isRestoringSession = false,
                        mfaChallenge = challenge,
                        selectedMfaMethod = defaultMethod,
                        mfaCodeSent = false,
                        mfaCode = "",
                        statusBanner = null,
                        errorCard = null,
                    )
                }
                completeSessionDeferred(false)
            } else {
                val isHardAuthError = e.error.errorType in setOf("invalidCredentials", "invalidPin")
                val hasCachedVehicles = _uiState.value.vehicles.isNotEmpty()
                _uiState.update { current ->
                    current.copy(
                        isAuthenticating = false,
                        isRestoringSession = false,
                        hasCachedSession = when {
                            !isSilentResume -> current.hasCachedSession
                            isHardAuthError && !hasCachedVehicles -> false
                            else -> current.hasCachedSession
                        },
                        onboardingStep = if (isSilentResume && isHardAuthError && !hasCachedVehicles) {
                            OnboardingStep.ENTER_CREDENTIALS
                        } else {
                            current.onboardingStep
                        },
                        statusBanner = null,
                        errorCard = if (isSilentResume && hasCachedVehicles && !isHardAuthError) {
                            null
                        } else {
                            mapFriendlyError(e.error)
                        },
                    )
                }
                completeSessionDeferred(false)
            }
        } catch (t: Throwable) {
            val hasCachedVehicles = _uiState.value.vehicles.isNotEmpty()
            _uiState.update { current ->
                current.copy(
                    isAuthenticating = false,
                    isRestoringSession = false,
                    statusBanner = null,
                    // Stay calmly on the cached Vehicle Page on transient network errors during silent launch
                    errorCard = if (isSilentResume && hasCachedVehicles) {
                        null
                    } else {
                        UserFeedbackError(
                            title = "Connection failed",
                            message = t.message ?: "Check your internet connection and try again.",
                            action = RecoveryAction.RETRY,
                        )
                    },
                )
            }
            completeSessionDeferred(false)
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

    private suspend fun completeAuthenticatedSession(
        account: StoredAccount,
        token: AuthTokenDto,
        isSilentResume: Boolean = false,
    ) {
        val persisted = account.copy(
            authToken = token,
            refreshToken = token.refreshToken.ifBlank { account.refreshToken },
        )
        val existingInState = _uiState.value.accountsState.accounts.firstOrNull { it.accountKey == account.accountKey }
        val updatedAccounts = if (
            existingInState != persisted ||
            _uiState.value.accountsState.activeAccountKey != account.accountKey
        ) {
            withContext(ioDispatcher) {
                sessionRepository.upsertAccount(persisted, makeActive = true)
            }
        } else {
            _uiState.value.accountsState
        }
        _uiState.update {
            it.copy(
                isAuthenticating = false,
                isRestoringSession = false,
                hasCachedSession = true,
                isAddingAccount = false,
                authToken = token,
                accountsState = updatedAccounts,
                selectedSection = if (isSilentResume) it.selectedSection else AppSection.VEHICLE,
                statusBanner = null,
                errorCard = null,
            )
        }
        // Unblock any queued user commands immediately as soon as client + token are live
        completeSessionDeferred(true)
        persistLaunchCacheAsync()

        val currentVehicles = _uiState.value.vehicles
        val nowMs = nowProvider()
        val vehiclesFresh = currentVehicles.isNotEmpty() &&
            vehiclesUpdatedAtMs > 0L &&
            (nowMs - vehiclesUpdatedAtMs) < CachedAccountSnapshot.VEHICLES_REFRESH_TTL_MS

        when {
            isSilentResume && currentVehicles.isNotEmpty() && vehiclesFresh -> {
                // Skip fetchVehicles within TTL and go straight to fresh status in 1 RTT!
                refreshSelectedVehicleStatusInternal(
                    cached = true,
                    silent = true,
                    allowFallbackVehicleRefresh = true,
                )
            }

            isSilentResume && currentVehicles.isNotEmpty() -> {
                // Cached vehicles exist but TTL elapsed: fetch status & garage list concurrently!
                val statusJob = viewModelScope.launch {
                    refreshSelectedVehicleStatusInternal(
                        cached = true,
                        silent = true,
                        allowFallbackVehicleRefresh = true,
                    )
                }
                loadVehiclesInternal(autoFetchStatus = false, silent = true)
                statusJob.join()
            }

            else -> {
                loadVehiclesInternal(autoFetchStatus = true, silent = false)
            }
        }
    }

    // MARK: - Vehicles, Status, Geocoding, Trips & Surround View

    fun refreshVehicles() {
        viewModelScope.launch {
            if (!ensureSessionReady()) return@launch
            loadVehiclesInternal(autoFetchStatus = true, silent = false)
        }
    }

    private suspend fun ensureSessionReady(): Boolean {
        val current = _uiState.value
        if (current.activeClientHandle != 0L && current.authToken != null) return true

        val inFlight = sessionReadyDeferred
        if (inFlight != null && !inFlight.isCompleted) {
            val ok = inFlight.await()
            if (ok && _uiState.value.activeClientHandle != 0L && _uiState.value.authToken != null) {
                return true
            }
        }

        val active = _uiState.value.activeAccount ?: return false
        if (!isAccountResumable(active, nowProvider())) return false

        sessionReadyDeferred = CompletableDeferred()
        val initResult = ensureRuntimeInitialized()
        if (initResult.isFailure) {
            completeSessionDeferred(false)
            return false
        }
        attemptAutoResume(account = active, preDecrypted = null, silent = true)
        return _uiState.value.activeClientHandle != 0L && _uiState.value.authToken != null
    }

    private suspend fun tryTransparentTokenReLogin(handle: Long): AuthTokenDto? {
        if (!lastReusedTokenFromCache) return null
        lastReusedTokenFromCache = false
        val freshToken = runCatching {
            withContext(ioDispatcher) { gateway.login(handle) }
        }.getOrNull() ?: return null

        val active = _uiState.value.activeAccount
        val updatedAccounts = if (active != null) {
            val updatedAcct = active.copy(
                authToken = freshToken,
                refreshToken = freshToken.refreshToken.ifBlank { active.refreshToken },
            )
            withContext(ioDispatcher) {
                sessionRepository.upsertAccount(updatedAcct, makeActive = true)
            }
        } else {
            _uiState.value.accountsState
        }
        _uiState.update {
            it.copy(
                authToken = freshToken,
                accountsState = updatedAccounts,
            )
        }
        persistLaunchCacheAsync()
        return freshToken
    }

    private suspend fun loadVehiclesInternal(
        autoFetchStatus: Boolean,
        silent: Boolean = false,
    ): Boolean {
        val state = _uiState.value
        val handle = state.activeClientHandle
        var token = state.authToken
        if (handle == 0L || token == null) return false

        lastRetryAction = { refreshVehicles() }
        val showLoading = !silent || state.vehicles.isEmpty()
        if (showLoading) {
            _uiState.update { it.copy(isLoadingVehicles = true, errorCard = null) }
        }
        return try {
            val vehicles = try {
                withContext(ioDispatcher) { gateway.fetchVehicles(handle, token) }
            } catch (e: BetterBlueApiException) {
                if (e.error.errorType in setOf("invalidVehicleSession", "failedRetryLogin")) {
                    val refreshedToken = tryTransparentTokenReLogin(handle) ?: throw e
                    token = refreshedToken
                    withContext(ioDispatcher) { gateway.fetchVehicles(handle, refreshedToken) }
                } else {
                    throw e
                }
            }
            val chosenVin = vehicles.firstOrNull { it.vin == _uiState.value.selectedVin }?.vin
                ?: vehicles.firstOrNull()?.vin
            vehiclesUpdatedAtMs = nowProvider()
            _uiState.update {
                it.copy(
                    vehicles = vehicles,
                    selectedVin = chosenVin,
                    isLoadingVehicles = false,
                )
            }
            persistLaunchCacheAsync()
            pushWidgetSnapshotAsync()
            if (autoFetchStatus && chosenVin != null) {
                refreshSelectedVehicleStatusInternal(
                    cached = true,
                    silent = silent && _uiState.value.statusesByVin[chosenVin] != null,
                    allowFallbackVehicleRefresh = false,
                )
            }
            true
        } catch (t: Throwable) {
            _uiState.update { current ->
                current.copy(
                    isLoadingVehicles = false,
                    errorCard = if (silent && current.vehicles.isNotEmpty()) current.errorCard else mapThrowable(t),
                )
            }
            false
        }
    }

    fun selectVehicle(vin: String) {
        _uiState.update { it.copy(selectedVin = vin) }
        persistLaunchCacheAsync()
        pushWidgetSnapshotAsync()
        if (_uiState.value.statusesByVin[vin] == null) {
            refreshSelectedVehicleStatus(cached = true)
        }
    }

    /**
     * Absorbs fresher telemetry or optimistic patches written by home screen
     * widgets while the app was in the background.
     */
    fun syncFromWidgetSnapshot() {
        val store = widgetSnapshotStore ?: return
        viewModelScope.launch {
            val snap = withContext(ioDispatcher) { runCatching { store.load() }.getOrNull() } ?: return@launch
            if (!snap.isSignedIn || snap.vehicles.isEmpty()) return@launch
            var updatedAny = false
            _uiState.update { current ->
                if (!current.isSignedIn) return@update current
                val activeKey = current.activeAccount?.accountKey
                if (activeKey != null && snap.activeAccountKey != null && snap.activeAccountKey != activeKey) {
                    return@update current
                }
                for ((vin, patches) in snap.activePatchesByVin) {
                    if (patches.isNotEmpty()) {
                        val dest = activeOptimisticPatches.getOrPut(vin) { mutableMapOf() }
                        patches.forEach { (domain, patch) ->
                            val existing = dest[domain]
                            if (existing == null || patch.sentAtMs > existing.sentAtMs) {
                                dest[domain] = patch
                            }
                        }
                    }
                }
                val mergedStatuses = current.statusesByVin.toMutableMap()
                for (v in snap.vehicles) {
                    val incoming = v.status ?: continue
                    val existing = mergedStatuses[v.vin]
                    if (existing == null || incoming.lastUpdatedMs >= existing.lastUpdatedMs) {
                        mergedStatuses[v.vin] = incoming
                        updatedAny = true
                    }
                }
                current.copy(statusesByVin = mergedStatuses)
            }
            if (updatedAny) {
                persistLaunchCacheAsync()
            }
        }
    }

    fun refreshSelectedVehicleStatus(cached: Boolean) {
        val state = _uiState.value
        if (state.selectedVehicle == null) return
        if (state.isRefreshingStatus) return
        if (!state.isLiveConnected && !state.hasCachedSession && !state.isRestoringSession) return

        viewModelScope.launch {
            refreshSelectedVehicleStatusInternal(
                cached = cached,
                silent = false,
                allowFallbackVehicleRefresh = true,
            )
        }
    }

    private suspend fun refreshSelectedVehicleStatusInternal(
        cached: Boolean,
        silent: Boolean,
        allowFallbackVehicleRefresh: Boolean,
    ) {
        val initialState = _uiState.value
        val initialVehicle = initialState.selectedVehicle ?: return
        if (!silent && initialState.isRefreshingStatus) return
        if (silent && (initialState.isRefreshingStatus || initialState.isBackgroundSyncing)) return

        lastRetryAction = { refreshSelectedVehicleStatus(cached) }
        _uiState.update {
            it.copy(
                isRefreshingStatus = if (silent) it.isRefreshingStatus else true,
                isBackgroundSyncing = if (silent) true else it.isBackgroundSyncing,
                isLiveWaking = !cached,
                errorCard = if (silent) it.errorCard else null,
                commandStageLabel = if (cached) null else "Waking ${initialVehicle.model} modem… (this can take up to 30s)",
            )
        }

        if (!ensureSessionReady()) {
            _uiState.update { current ->
                current.copy(
                    isRefreshingStatus = false,
                    isBackgroundSyncing = false,
                    isLiveWaking = false,
                    commandStageLabel = null,
                    errorCard = if (silent && current.statusesByVin[initialVehicle.vin] != null) {
                        current.errorCard
                    } else if (!silent) {
                        UserFeedbackError(
                            title = "Connection failed",
                            message = "Unable to connect right now. Check your connection and try again.",
                            action = RecoveryAction.RETRY,
                        )
                    } else {
                        current.errorCard
                    },
                )
            }
            return
        }

        val liveState = _uiState.value
        var vehicle = liveState.selectedVehicle ?: initialVehicle
        val handle = liveState.activeClientHandle
        var token = liveState.authToken ?: return

        try {
            val rawStatus = try {
                withContext(ioDispatcher) {
                    gateway.fetchVehicleStatus(handle, vehicle, token, cached)
                }
            } catch (e: BetterBlueApiException) {
                when {
                    e.error.errorType in setOf("invalidVehicleSession", "failedRetryLogin") && lastReusedTokenFromCache -> {
                        val refreshedToken = tryTransparentTokenReLogin(handle) ?: throw e
                        token = refreshedToken
                        withContext(ioDispatcher) {
                            gateway.fetchVehicleStatus(handle, vehicle, refreshedToken, cached)
                        }
                    }

                    allowFallbackVehicleRefresh -> {
                        // Cached VehicleDto metadata (regId/vehicleKey) may have changed — refresh list once and retry
                        val reloaded = loadVehiclesInternal(autoFetchStatus = false, silent = true)
                        val latestState = _uiState.value
                        val updatedVehicle = latestState.vehicles.firstOrNull { it.vin == vehicle.vin }
                            ?: latestState.selectedVehicle
                        val latestToken = latestState.authToken ?: token
                        if (reloaded && updatedVehicle != null) {
                            vehicle = updatedVehicle
                            withContext(ioDispatcher) {
                                gateway.fetchVehicleStatus(handle, updatedVehicle, latestToken, cached)
                            }
                        } else {
                            throw e
                        }
                    }

                    else -> throw e
                }
            }
            val reconciled = reconcileWithOptimisticPatches(vehicle.vin, rawStatus, nowProvider())
            _uiState.update { current ->
                current.copy(
                    statusesByVin = current.statusesByVin + (vehicle.vin to reconciled),
                    isRefreshingStatus = false,
                    isBackgroundSyncing = false,
                    isLiveWaking = false,
                    commandStageLabel = null,
                    statusBanner = if (cached || silent) null else "Live status updated",
                )
            }
            persistLaunchCacheAsync()
            pushWidgetSnapshotAsync()
            if (reconciled.hasCoordinates) {
                resolveVehicleAddress(vehicle.vin, reconciled.location.latitude, reconciled.location.longitude)
            }
        } catch (t: Throwable) {
            _uiState.update { current ->
                current.copy(
                    isRefreshingStatus = false,
                    isBackgroundSyncing = false,
                    isLiveWaking = false,
                    commandStageLabel = null,
                    errorCard = if (silent && current.statusesByVin[vehicle.vin] != null) {
                        current.errorCard
                    } else {
                        mapThrowable(t)
                    },
                )
            }
        }
    }

    private fun resolveVehicleAddress(vin: String, lat: Double, lng: Double) {
        val existing = cachedAddressesByVin[vin]
        if (existing != null && existing.isNear(lat, lng, maxMeters = 50.0) && _uiState.value.addressesByVin[vin] != null) {
            return
        }
        viewModelScope.launch {
            val resolved = withContext(ioDispatcher) {
                runCatching { locationResolver.resolveAddress(lat, lng) }.getOrNull()
            }
            if (!resolved.isNullOrBlank()) {
                cachedAddressesByVin[vin] = CachedAddress(address = resolved, latitude = lat, longitude = lng)
                _uiState.update { it.copy(addressesByVin = it.addressesByVin + (vin to resolved)) }
                persistLaunchCacheAsync()
            }
        }
    }

    fun sendCommand(command: VehicleCommandDto, label: String, autoRefreshAfter: Boolean = false) {
        val state = _uiState.value
        val vehicle = state.selectedVehicle ?: return
        if (state.activeCommandType != null) return
        if (!state.isLiveConnected && !state.hasCachedSession && !state.isRestoringSession) return

        val previousStatus = state.statusesByVin[vehicle.vin]
        val domain = OptimisticStatusReconciler.commandDomain(command.type)
        val patch = domain?.let {
            OptimisticStatusReconciler.OptimisticPatch(
                domain = it,
                command = command,
                sentAtMs = nowProvider(),
                baselineSyncDateMs = previousStatus?.syncDateMs,
            )
        }
        val previousPatch = domain?.let { activeOptimisticPatches[vehicle.vin]?.get(it) }
        if (patch != null) {
            activeOptimisticPatches.getOrPut(vehicle.vin) { mutableMapOf() }[patch.domain] = patch
        }
        val optimisticStatus = previousStatus?.let { OptimisticStatusReconciler.applyOptimisticCommand(it, command) }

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
            pushWidgetSnapshotAsync()
            try {
                if (!ensureSessionReady()) {
                    throw IllegalStateException("Session is still connecting. Please try again.")
                }
                val liveState = _uiState.value
                val handle = liveState.activeClientHandle
                val token = liveState.authToken
                    ?: throw IllegalStateException("Not signed in. Please sign in again.")
                val targetVehicle = liveState.vehicles.firstOrNull { it.vin == vehicle.vin } ?: vehicle

                withContext(ioDispatcher) {
                    gateway.sendCommand(handle, targetVehicle, token, command)
                }
                _uiState.update {
                    it.copy(
                        activeCommandType = null,
                        commandStageLabel = null,
                    )
                }
                persistLaunchCacheAsync()
                pushWidgetSnapshotAsync()
                if (autoRefreshAfter) {
                    val freshStatus = runCatching {
                        withContext(ioDispatcher) {
                            gateway.fetchVehicleStatus(handle, targetVehicle, token, true)
                        }
                    }.getOrNull()
                    if (freshStatus != null) {
                        val reconciled = reconcileWithOptimisticPatches(vehicle.vin, freshStatus, nowProvider())
                        _uiState.update { current ->
                            current.copy(
                                statusesByVin = current.statusesByVin + (vehicle.vin to reconciled),
                            )
                        }
                        persistLaunchCacheAsync()
                        pushWidgetSnapshotAsync()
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
                persistLaunchCacheAsync()
                pushWidgetSnapshotAsync()
            }
        }
    }

    private fun reconcileWithOptimisticPatches(
        vin: String,
        serverStatus: VehicleStatusDto,
        nowMs: Long = System.currentTimeMillis(),
    ): VehicleStatusDto {
        val patches = activeOptimisticPatches[vin] ?: return serverStatus
        return OptimisticStatusReconciler.reconcile(serverStatus, patches, nowMs)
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

    fun fetchEvTrips(silent: Boolean = false) {
        val state = _uiState.value
        val vehicle = state.selectedVehicle ?: return
        if (state.isLoadingTrips) return
        if (!state.isLiveConnected && !state.hasCachedSession && !state.isRestoringSession) return

        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isLoadingTrips = true, errorCard = null) }
            }
            if (!ensureSessionReady()) {
                if (!silent) {
                    _uiState.update { it.copy(isLoadingTrips = false) }
                }
                return@launch
            }
            val liveState = _uiState.value
            val handle = liveState.activeClientHandle
            val token = liveState.authToken ?: return@launch
            val targetVehicle = liveState.vehicles.firstOrNull { it.vin == vehicle.vin } ?: vehicle
            try {
                val trips = withContext(ioDispatcher) {
                    gateway.fetchEvTripSummary(handle, targetVehicle, token)
                }
                tripsRefreshedThisSession.add(vehicle.vin)
                _uiState.update {
                    it.copy(
                        tripsByVin = it.tripsByVin + (vehicle.vin to trips),
                        isLoadingTrips = false,
                    )
                }
                persistLaunchCacheAsync()
            } catch (t: Throwable) {
                _uiState.update { current ->
                    current.copy(
                        isLoadingTrips = false,
                        errorCard = if (silent && current.tripsByVin[vehicle.vin]?.isNotEmpty() == true) {
                            current.errorCard
                        } else {
                            mapThrowable(t)
                        },
                    )
                }
            }
        }
    }

    fun loadSurroundViewCaptures() {
        val state = _uiState.value
        val vehicle = state.selectedVehicle ?: return
        if (state.isLoadingSurroundView) return
        if (!state.isLiveConnected && !state.hasCachedSession && !state.isRestoringSession) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSurroundView = true, errorCard = null) }
            if (!ensureSessionReady()) {
                _uiState.update { it.copy(isLoadingSurroundView = false) }
                return@launch
            }
            val liveState = _uiState.value
            val handle = liveState.activeClientHandle
            val token = liveState.authToken ?: return@launch
            val targetVehicle = liveState.vehicles.firstOrNull { it.vin == vehicle.vin } ?: vehicle
            try {
                val captures = withContext(ioDispatcher) {
                    gateway.fetchSurroundViewCaptures(handle, targetVehicle, token)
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
        if (capture.isLoaded) return
        if (!state.isLiveConnected && !state.hasCachedSession && !state.isRestoringSession) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSurroundView = true, errorCard = null) }
            if (!ensureSessionReady()) {
                _uiState.update { it.copy(isLoadingSurroundView = false) }
                return@launch
            }
            val liveState = _uiState.value
            val handle = liveState.activeClientHandle
            val token = liveState.authToken ?: return@launch
            val targetVehicle = liveState.vehicles.firstOrNull { it.vin == vehicle.vin } ?: vehicle
            try {
                val loaded = withContext(ioDispatcher) {
                    gateway.fetchSurroundViewImagery(handle, capture, targetVehicle, token)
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
        if (state.isRequestingSurroundCapture) return
        if (!state.isLiveConnected && !state.hasCachedSession && !state.isRestoringSession) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRequestingSurroundCapture = true,
                    commandStageLabel = "Requesting 360° camera capture from ${vehicle.model}…",
                    errorCard = null,
                )
            }
            if (!ensureSessionReady()) {
                _uiState.update {
                    it.copy(
                        isRequestingSurroundCapture = false,
                        commandStageLabel = null,
                    )
                }
                return@launch
            }
            val liveState = _uiState.value
            val handle = liveState.activeClientHandle
            val token = liveState.authToken ?: return@launch
            val targetVehicle = liveState.vehicles.firstOrNull { it.vin == vehicle.vin } ?: vehicle
            try {
                withContext(ioDispatcher) {
                    gateway.requestSurroundViewCapture(handle, targetVehicle, token)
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
                    CarPhotoBitmapCache.evictPath(savedPhoto.originalPath)
                    savedPhoto.cutoutPath?.let(CarPhotoBitmapCache::evictPath)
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
        val existingPhoto = _uiState.value.preferences.customCarPhotos[vin]
        existingPhoto?.originalPath?.let(CarPhotoBitmapCache::evictPath)
        existingPhoto?.cutoutPath?.let(CarPhotoBitmapCache::evictPath)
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
            persistLaunchCacheNow()
            pushWidgetSnapshot()
        }
    }

    private fun persistLaunchCacheAsync() {
        if (launchCacheStore == null) return
        viewModelScope.launch {
            persistLaunchCacheNow()
        }
    }

    private suspend fun persistLaunchCacheNow(
        removedAccountKeys: Set<String> = emptySet(),
        clearedAccountKeys: Set<String> = emptySet(),
    ) {
        val store = launchCacheStore ?: return
        val state = _uiState.value
        val previous = runCatching { store.peekSync() }.getOrNull()
        val prevAccounts = previous?.accounts.orEmpty()
        val activeKey = state.activeAccount?.accountKey

        val updatedAccounts = linkedMapOf<String, CachedAccountSnapshot>()
        for (acct in state.accountsState.accounts) {
            if (acct.accountKey in removedAccountKeys) continue
            val isCleared = acct.accountKey in clearedAccountKeys
            val isActive = acct.accountKey == activeKey
            val prevAcct = prevAccounts[acct.accountKey]
            val hasPersistentAuth = !isCleared && (
                !acct.encryptedCredentials.isNullOrBlank() ||
                    !acct.refreshToken.isNullOrBlank() ||
                    !acct.authToken?.refreshToken.isNullOrBlank()
                )
            val expiresAtMs = if (isCleared) null else acct.authToken?.expiresAtMs

            updatedAccounts[acct.accountKey] = when {
                isCleared -> CachedAccountSnapshot(
                    accountKey = acct.accountKey,
                    brand = acct.brand,
                    region = acct.region,
                    username = acct.username,
                    staySignedIn = false,
                    hasPersistentAuth = false,
                    authTokenExpiresAtMs = null,
                )

                isActive -> CachedAccountSnapshot(
                    accountKey = acct.accountKey,
                    brand = acct.brand,
                    region = acct.region,
                    username = acct.username,
                    staySignedIn = acct.staySignedIn,
                    hasPersistentAuth = hasPersistentAuth,
                    authTokenExpiresAtMs = expiresAtMs,
                    vehicles = state.vehicles,
                    selectedVin = state.selectedVehicle?.vin,
                    vehiclesUpdatedAtMs = vehiclesUpdatedAtMs,
                    statusesByVin = state.statusesByVin,
                    addressesByVin = cachedAddressesByVin.toMap(),
                    tripsByVin = state.tripsByVin,
                    optionalFeatures = state.optionalFeatures,
                )

                prevAcct != null -> prevAcct.copy(
                    brand = acct.brand,
                    region = acct.region,
                    username = acct.username,
                    staySignedIn = acct.staySignedIn,
                    hasPersistentAuth = hasPersistentAuth,
                    authTokenExpiresAtMs = expiresAtMs,
                )

                else -> CachedAccountSnapshot(
                    accountKey = acct.accountKey,
                    brand = acct.brand,
                    region = acct.region,
                    username = acct.username,
                    staySignedIn = acct.staySignedIn,
                    hasPersistentAuth = hasPersistentAuth,
                    authTokenExpiresAtMs = expiresAtMs,
                )
            }
        }

        val snapshot = LaunchCacheSnapshot(
            activeAccountKey = activeKey,
            knownEmptyAccounts = state.accountsState.accounts.isEmpty(),
            preferences = state.preferences,
            accounts = updatedAccounts,
        )
        withContext(ioDispatcher) {
            runCatching { store.save(snapshot) }
        }
    }

    private fun pushWidgetSnapshotAsync() {
        viewModelScope.launch { pushWidgetSnapshot() }
    }

    private suspend fun pushWidgetSnapshot() {
        val store = widgetSnapshotStore ?: return
        val state = _uiState.value
        val accountKey = state.activeAccount?.accountKey.orEmpty()
        val snapshots = state.vehicles.map { v ->
            WidgetVehicleSnapshot.from(
                accountKey = accountKey,
                vehicle = v,
                status = state.statusesByVin[v.vin],
            )
        }
        val patchesCopy = activeOptimisticPatches.mapValues { (_, map) -> map.toMap() }
        val payload = WidgetStateSnapshot(
            isSignedIn = state.isSignedIn,
            activeAccountKey = state.activeAccount?.accountKey,
            activeVin = state.selectedVehicle?.vin,
            vehicles = snapshots,
            distanceUnit = state.preferences.distanceUnit,
            temperatureUnit = state.preferences.temperatureUnit,
            preferRangeOverPercent = state.preferences.preferRangeOverPercent,
            activePatchesByVin = patchesCopy,
            pendingCommandType = state.activeCommandType,
            pendingCommandVin = state.selectedVehicle?.vin,
            pendingCommandStartedAtMs = if (state.activeCommandType != null) System.currentTimeMillis() else 0L,
            isRefreshing = state.isRefreshingStatus,
        )
        withContext(ioDispatcher) {
            runCatching { store.save(payload) }
            runCatching { widgetRefresher?.refreshAll() }
            runCatching {
                if (state.isSignedIn) {
                    shortcutPublisher?.publishForVehicles(state.vehicles, state.selectedVehicle?.vin)
                } else {
                    shortcutPublisher?.clearDynamicShortcuts()
                }
            }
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
        persistLaunchCacheAsync()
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
        private val widgetSnapshotStore: WidgetSnapshotStore? = null,
        private val widgetRefresher: WidgetRefresher? = null,
        private val shortcutPublisher: AssistantShortcutPublisher? = null,
        private val launchCacheStore: LaunchCacheStore? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = BetterBlueViewModel(
            gateway = gateway,
            sessionRepository = sessionRepository,
            credentialVault = credentialVault,
            locationResolver = locationResolver,
            networkMonitor = networkMonitor,
            carPhotoProcessor = carPhotoProcessor,
            widgetSnapshotStore = widgetSnapshotStore,
            widgetRefresher = widgetRefresher,
            shortcutPublisher = shortcutPublisher,
            launchCacheStore = launchCacheStore,
        ) as T
    }
}
