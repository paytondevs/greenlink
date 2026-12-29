package dev.payton.betterblue.widget

import dev.payton.betterblue.bridge.AuthTokenDto
import dev.payton.betterblue.bridge.BetterBlueApiException
import dev.payton.betterblue.bridge.BetterBlueGateway
import dev.payton.betterblue.bridge.BridgeEvent
import dev.payton.betterblue.bridge.ClientConfigDto
import dev.payton.betterblue.bridge.VehicleCommandDto
import dev.payton.betterblue.data.CredentialVault
import dev.payton.betterblue.data.OptimisticStatusReconciler
import dev.payton.betterblue.data.SessionRepository
import dev.payton.betterblue.data.StoredAccount
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface WidgetCommandResult {
    data object Success : WidgetCommandResult
    data object NotSignedIn : WidgetCommandResult
    data class Failed(val message: String) : WidgetCommandResult
}

/**
 * Headless vehicle controller invoked by WorkManager workers to dispatch remote
 * commands and refresh cached telemetry for home screen widgets.
 */
class WidgetVehicleController(
    private val gateway: BetterBlueGateway,
    private val sessionRepository: SessionRepository,
    private val credentialVault: CredentialVault,
    private val snapshotStore: WidgetSnapshotStore,
    private val widgetRefresher: WidgetRefresher,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowProvider: () -> Long = System::currentTimeMillis,
) {

    suspend fun executeCommand(
        vin: String?,
        command: VehicleCommandDto,
    ): WidgetCommandResult = withContext(ioDispatcher) {
        val snapshot = snapshotStore.load()
        val accountsState = sessionRepository.loadAccountsState()
        val account = accountsState.accounts.firstOrNull { it.accountKey == accountsState.activeAccountKey }
            ?: accountsState.accounts.firstOrNull()
        val target = snapshot.vehicles.firstOrNull { it.vin == vin } ?: snapshot.activeVehicle

        if (account == null || target == null) {
            snapshotStore.update {
                it.copy(
                    isSignedIn = account != null,
                    pendingCommandType = null,
                    pendingCommandVin = null,
                    lastErrorMessage = "Sign in to Greenlink",
                    lastErrorAtMs = nowProvider(),
                )
            }
            widgetRefresher.refreshAll()
            return@withContext WidgetCommandResult.NotSignedIn
        }

        val now = nowProvider()
        val previousStatus = target.status
        val domain = OptimisticStatusReconciler.commandDomain(command.type)
        val previousPatch = domain?.let { snapshot.activePatchesByVin[target.vin]?.get(it) }
        val newPatch = domain?.let {
            OptimisticStatusReconciler.OptimisticPatch(
                domain = it,
                command = command,
                sentAtMs = now,
                baselineSyncDateMs = previousStatus?.syncDateMs,
            )
        }
        val optimisticStatus = previousStatus?.let {
            OptimisticStatusReconciler.applyOptimisticCommand(it, command)
        }

        // 1. Apply optimistic update immediately so the home screen responds right away
        snapshotStore.update { current ->
            val updatedVehicles = current.vehicles.map { v ->
                if (v.vin == target.vin && optimisticStatus != null) {
                    v.copy(status = optimisticStatus)
                } else {
                    v
                }
            }
            val updatedPatches = current.activePatchesByVin.toMutableMap()
            if (newPatch != null) {
                val vinPatches = updatedPatches[target.vin].orEmpty().toMutableMap()
                vinPatches[newPatch.domain] = newPatch
                updatedPatches[target.vin] = vinPatches
            }
            current.copy(
                vehicles = updatedVehicles,
                activePatchesByVin = updatedPatches,
                pendingCommandType = command.type,
                pendingCommandVin = target.vin,
                pendingCommandStartedAtMs = now,
                lastErrorMessage = null,
            )
        }
        widgetRefresher.refreshAll()

        var handle = 0L
        var tokenCollector: Job? = null
        try {
            val session = openAuthenticatedClient(account)
                ?: run {
                    rollbackCommand(
                        vin = target.vin,
                        previousStatus = previousStatus,
                        domain = domain,
                        previousPatch = previousPatch,
                        errorMessage = "Sign in again",
                    )
                    return@withContext WidgetCommandResult.NotSignedIn
                }
            handle = session.handle
            tokenCollector = session.tokenRotationJob
            val token = session.authToken

            gateway.sendCommand(handle, target.toVehicleDto(), token, command)

            // Immediately clear the loading spinner as soon as the command succeeds
            snapshotStore.update { current ->
                current.copy(
                    pendingCommandType = null,
                    pendingCommandVin = null,
                    lastErrorMessage = null,
                )
            }
            widgetRefresher.refreshAll()

            // Best-effort cached status refresh reconciled against our settling window
            val freshStatus = runCatching {
                gateway.fetchVehicleStatus(handle, target.toVehicleDto(), token, cached = true)
            }.getOrNull()

            if (freshStatus != null) {
                snapshotStore.update { current ->
                    val vinPatches = current.activePatchesByVin[target.vin].orEmpty().toMutableMap()
                    val reconciled = OptimisticStatusReconciler.reconcile(freshStatus, vinPatches, nowProvider())
                    val updatedVehicles = current.vehicles.map { v ->
                        if (v.vin == target.vin) {
                            v.copy(status = reconciled, updatedAtMs = reconciled.lastUpdatedMs)
                        } else {
                            v
                        }
                    }
                    val updatedPatchMap = current.activePatchesByVin.toMutableMap()
                    if (vinPatches.isEmpty()) {
                        updatedPatchMap.remove(target.vin)
                    } else {
                        updatedPatchMap[target.vin] = vinPatches
                    }
                    current.copy(
                        vehicles = updatedVehicles,
                        activePatchesByVin = updatedPatchMap,
                        pendingCommandType = null,
                        pendingCommandVin = null,
                        lastErrorMessage = null,
                    )
                }
                widgetRefresher.refreshAll()
            }
            WidgetCommandResult.Success
        } catch (t: Throwable) {
            val message = when (t) {
                is BetterBlueApiException -> t.error.displayLabel.ifBlank { t.error.message }.ifBlank { "Command failed" }
                else -> t.message?.take(48) ?: "Command failed"
            }
            withContext(NonCancellable) {
                rollbackCommand(
                    vin = target.vin,
                    previousStatus = previousStatus,
                    domain = domain,
                    previousPatch = previousPatch,
                    errorMessage = message,
                )
            }
            WidgetCommandResult.Failed(message)
        } finally {
            tokenCollector?.cancel()
            if (handle != 0L) {
                runCatching { gateway.destroyClient(handle) }
            }
        }
    }

    suspend fun refreshStatus(
        vin: String? = null,
        cached: Boolean = true,
    ): Boolean = withContext(ioDispatcher) {
        val accountsState = sessionRepository.loadAccountsState()
        val prefs = sessionRepository.loadPreferences()
        val account = accountsState.accounts.firstOrNull { it.accountKey == accountsState.activeAccountKey }
            ?: accountsState.accounts.firstOrNull()

        if (account == null) {
            snapshotStore.update {
                it.copy(
                    isSignedIn = false,
                    isRefreshing = false,
                    distanceUnit = prefs.distanceUnit,
                    temperatureUnit = prefs.temperatureUnit,
                    preferRangeOverPercent = prefs.preferRangeOverPercent,
                )
            }
            widgetRefresher.refreshAll()
            return@withContext false
        }

        snapshotStore.update {
            it.copy(
                isRefreshing = true,
                distanceUnit = prefs.distanceUnit,
                temperatureUnit = prefs.temperatureUnit,
                preferRangeOverPercent = prefs.preferRangeOverPercent,
            )
        }
        widgetRefresher.refreshAll()

        var handle = 0L
        var tokenCollector: Job? = null
        try {
            val session = openAuthenticatedClient(account)
                ?: run {
                    snapshotStore.update { it.copy(isRefreshing = false) }
                    widgetRefresher.refreshAll()
                    return@withContext false
                }
            handle = session.handle
            tokenCollector = session.tokenRotationJob
            val token = session.authToken

            val currentSnap = snapshotStore.load()
            val vehicles = if (currentSnap.vehicles.isEmpty() || currentSnap.activeAccountKey != account.accountKey) {
                gateway.fetchVehicles(handle, token).map { dto ->
                    val existingStatus = currentSnap.vehicles.firstOrNull { it.vin == dto.vin }?.status
                    WidgetVehicleSnapshot.from(account.accountKey, dto, existingStatus)
                }
            } else {
                currentSnap.vehicles
            }

            val chosen = vehicles.firstOrNull { it.vin == (vin ?: currentSnap.activeVin) }
                ?: vehicles.firstOrNull()
            if (chosen == null) {
                snapshotStore.update {
                    it.copy(
                        isSignedIn = true,
                        activeAccountKey = account.accountKey,
                        vehicles = emptyList(),
                        activeVin = null,
                        isRefreshing = false,
                    )
                }
                widgetRefresher.refreshAll()
                return@withContext true
            }

            val rawStatus = gateway.fetchVehicleStatus(handle, chosen.toVehicleDto(), token, cached = cached)
            snapshotStore.update { snap ->
                val vinPatches = snap.activePatchesByVin[chosen.vin].orEmpty().toMutableMap()
                val reconciled = OptimisticStatusReconciler.reconcile(rawStatus, vinPatches, nowProvider())
                val mergedVehicles = vehicles.map { v ->
                    if (v.vin == chosen.vin) {
                        v.copy(status = reconciled, updatedAtMs = reconciled.lastUpdatedMs)
                    } else {
                        v
                    }
                }
                val updatedPatchMap = snap.activePatchesByVin.toMutableMap()
                if (vinPatches.isEmpty()) {
                    updatedPatchMap.remove(chosen.vin)
                } else {
                    updatedPatchMap[chosen.vin] = vinPatches
                }
                snap.copy(
                    isSignedIn = true,
                    activeAccountKey = account.accountKey,
                    activeVin = chosen.vin,
                    vehicles = mergedVehicles,
                    distanceUnit = prefs.distanceUnit,
                    temperatureUnit = prefs.temperatureUnit,
                    preferRangeOverPercent = prefs.preferRangeOverPercent,
                    activePatchesByVin = updatedPatchMap,
                    isRefreshing = false,
                    lastErrorMessage = null,
                )
            }
            widgetRefresher.refreshAll()
            true
        } catch (_: Throwable) {
            withContext(NonCancellable) {
                snapshotStore.update { it.copy(isRefreshing = false) }
                widgetRefresher.refreshAll()
            }
            false
        } finally {
            tokenCollector?.cancel()
            if (handle != 0L) {
                runCatching { gateway.destroyClient(handle) }
            }
        }
    }

    private suspend fun rollbackCommand(
        vin: String,
        previousStatus: dev.payton.betterblue.bridge.VehicleStatusDto?,
        domain: OptimisticStatusReconciler.CommandDomain?,
        previousPatch: OptimisticStatusReconciler.OptimisticPatch?,
        errorMessage: String,
    ) {
        snapshotStore.update { current ->
            val rolledVehicles = current.vehicles.map { v ->
                if (v.vin == vin) v.copy(status = previousStatus) else v
            }
            val updatedPatchMap = current.activePatchesByVin.toMutableMap()
            if (domain != null) {
                val vinPatches = updatedPatchMap[vin].orEmpty().toMutableMap()
                if (previousPatch != null) {
                    vinPatches[domain] = previousPatch
                } else {
                    vinPatches.remove(domain)
                }
                if (vinPatches.isEmpty()) {
                    updatedPatchMap.remove(vin)
                } else {
                    updatedPatchMap[vin] = vinPatches
                }
            }
            current.copy(
                vehicles = rolledVehicles,
                activePatchesByVin = updatedPatchMap,
                pendingCommandType = null,
                pendingCommandVin = null,
                lastErrorMessage = errorMessage,
                lastErrorAtMs = nowProvider(),
            )
        }
        widgetRefresher.refreshAll()
    }

    private data class AuthenticatedClientSession(
        val handle: Long,
        val authToken: AuthTokenDto,
        val tokenRotationJob: Job,
    )

    private suspend fun openAuthenticatedClient(account: StoredAccount): AuthenticatedClientSession? {
        val prefs = sessionRepository.loadPreferences()
        val decrypted = account.encryptedCredentials?.let { credentialVault.decrypt(it) }
        val reusableToken = account.authToken?.takeIf { it.isValid(nowProvider()) }
        val effectiveRefresh = account.refreshToken ?: account.authToken?.refreshToken

        if (reusableToken == null && effectiveRefresh.isNullOrBlank() && decrypted == null) {
            return null
        }

        gateway.initialize()
        val config = ClientConfigDto(
            brand = account.brand.wireValue,
            region = account.region.wireValue,
            username = account.username,
            password = decrypted?.password.orEmpty(),
            pin = decrypted?.pin.orEmpty(),
            accountId = account.accountId,
            refreshToken = effectiveRefresh,
            rememberMeToken = account.rememberMeToken,
            deviceId = account.deviceId,
            redactPII = prefs.redactPII,
        )
        val handle = gateway.createClient(config)
        val rotationJob = CoroutineScope(ioDispatcher).launch {
            gateway.events.collect { event ->
                when (event) {
                    is BridgeEvent.RememberMeTokenRotated -> {
                        val latest = sessionRepository.loadAccountsState().accounts
                            .firstOrNull { it.accountKey == account.accountKey } ?: account
                        sessionRepository.upsertAccount(latest.copy(rememberMeToken = event.token), makeActive = false)
                    }
                    is BridgeEvent.RefreshTokenRotated -> {
                        val latest = sessionRepository.loadAccountsState().accounts
                            .firstOrNull { it.accountKey == account.accountKey } ?: account
                        sessionRepository.upsertAccount(latest.copy(refreshToken = event.token), makeActive = false)
                    }
                    else -> Unit
                }
            }
        }

        return try {
            val token = reusableToken ?: gateway.login(handle).also { freshToken ->
                val latest = sessionRepository.loadAccountsState().accounts
                    .firstOrNull { it.accountKey == account.accountKey } ?: account
                sessionRepository.upsertAccount(
                    latest.copy(
                        authToken = freshToken,
                        refreshToken = freshToken.refreshToken.ifBlank { latest.refreshToken },
                    ),
                    makeActive = false,
                )
            }
            AuthenticatedClientSession(handle = handle, authToken = token, tokenRotationJob = rotationJob)
        } catch (t: Throwable) {
            rotationJob.cancel()
            runCatching { gateway.destroyClient(handle) }
            throw t
        }
    }
}
