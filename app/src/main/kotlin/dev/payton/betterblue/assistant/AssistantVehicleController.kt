package dev.payton.betterblue.assistant

import dev.payton.betterblue.bridge.BetterBlueGateway
import dev.payton.betterblue.bridge.ClimateOptionsDto
import dev.payton.betterblue.bridge.TemperatureDto
import dev.payton.betterblue.bridge.VehicleCommandDto
import dev.payton.betterblue.data.CredentialVault
import dev.payton.betterblue.data.LocationAddressResolver
import dev.payton.betterblue.data.SessionRepository
import dev.payton.betterblue.data.StoredAccount
import dev.payton.betterblue.data.TemperatureDisplayUnit
import dev.payton.betterblue.widget.WidgetCommandResult
import dev.payton.betterblue.widget.WidgetRefresher
import dev.payton.betterblue.widget.WidgetSnapshotStore
import dev.payton.betterblue.widget.WidgetStateSnapshot
import dev.payton.betterblue.widget.WidgetVehicleController
import dev.payton.betterblue.widget.WidgetVehicleSnapshot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

sealed class AssistantException(message: String) : Exception(message) {
    class NotSignedIn(
        message: String = "No signed-in Greenlink account found. Open Greenlink to sign in first.",
    ) : AssistantException(message)

    class VehicleNotFound(
        val query: String,
        val availableVehicles: List<String>,
    ) : AssistantException(
        if (availableVehicles.isEmpty()) {
            "No vehicles are linked to the signed-in Greenlink account."
        } else {
            "No vehicle matched \"$query\". Available vehicles: ${availableVehicles.joinToString(", ")}."
        },
    )

    class AmbiguousVehicle(
        val query: String,
        val matches: List<String>,
    ) : AssistantException(
        "Multiple vehicles matched \"$query\": ${matches.joinToString(", ")}. Please specify which vehicle.",
    )

    class InvalidParameter(message: String) : AssistantException(message)

    class UnsupportedOperation(message: String) : AssistantException(message)

    class CommandFailed(message: String) : AssistantException(message)
}

data class AssistantVehicleSummary(
    val vin: String,
    val displayName: String,
    val model: String,
    val modelYear: Int?,
    val fuelType: String,
    val isActive: Boolean,
    val lockStatus: String?,
    val batteryPercent: Int?,
    val formattedRange: String?,
)

data class AssistantListVehiclesResult(
    val vehicles: List<AssistantVehicleSummary>,
    val activeVehicleName: String?,
)

data class AssistantVehicleStatus(
    val vin: String,
    val vehicleName: String,
    val lockStatus: String,
    val batteryPercent: Int?,
    val evRange: String?,
    val gasRange: String?,
    val isPluggedIn: Boolean?,
    val isCharging: Boolean?,
    val isClimateOn: Boolean,
    val climateTargetTemperature: String,
    val isDefrostOn: Boolean,
    val openDoorsSummary: String,
    val isTrunkOpen: Boolean?,
    val isHoodOpen: Boolean?,
    val tirePressureWarning: String?,
    val locationSummary: String?,
    val lastSyncedEpochMs: Long,
)

data class AssistantCommandResult(
    val success: Boolean,
    val action: String,
    val vehicleName: String,
    val message: String,
)

data class PreparedUnlockTarget(
    val vin: String,
    val displayName: String,
)

/**
 * Pure-Kotlin headless orchestrator for Google Assistant / Gemini AppFunctions.
 *
 * Reuses [WidgetVehicleController] so all assistant-triggered commands share
 * Keystore credential decryption, token rotation, optimistic status settling,
 * and automatic Glance widget updates.
 */
class AssistantVehicleController(
    private val gateway: BetterBlueGateway,
    private val sessionRepository: SessionRepository,
    private val credentialVault: CredentialVault,
    private val snapshotStore: WidgetSnapshotStore,
    private val widgetRefresher: WidgetRefresher,
    private val locationResolver: LocationAddressResolver,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowProvider: () -> Long = System::currentTimeMillis,
    private val widgetController: WidgetVehicleController = WidgetVehicleController(
        gateway = gateway,
        sessionRepository = sessionRepository,
        credentialVault = credentialVault,
        snapshotStore = snapshotStore,
        widgetRefresher = widgetRefresher,
        ioDispatcher = ioDispatcher,
        nowProvider = nowProvider,
    ),
) {

    suspend fun listVehicles(): AssistantListVehiclesResult = withContext(ioDispatcher) {
        val snapshot = ensureAuthenticatedSnapshot()
        val prefs = sessionRepository.loadPreferences()
        val summaries = snapshot.vehicles.map { v ->
            val ev = v.status?.evStatus
            val rangeStr = when {
                ev != null -> prefs.distanceUnit.format(ev.evRange.range.length, ev.evRange.range.units)
                v.status?.gasRange != null -> prefs.distanceUnit.format(
                    v.status.gasRange!!.range.length,
                    v.status.gasRange!!.range.units,
                )
                else -> null
            }
            AssistantVehicleSummary(
                vin = v.vin,
                displayName = v.displayName,
                model = v.model,
                modelYear = v.modelYear,
                fuelType = v.fuelType,
                isActive = v.vin == snapshot.activeVehicle?.vin,
                lockStatus = v.status?.lockStatus,
                batteryPercent = ev?.evRange?.percentage?.roundToInt(),
                formattedRange = rangeStr,
            )
        }
        AssistantListVehiclesResult(
            vehicles = summaries,
            activeVehicleName = snapshot.activeVehicle?.displayName,
        )
    }

    suspend fun getVehicleStatus(
        vehicleQuery: String? = null,
        forceRefresh: Boolean = false,
    ): AssistantVehicleStatus = withContext(ioDispatcher) {
        val initial = resolveVehicle(vehicleQuery)
        val prefs = sessionRepository.loadPreferences()

        val target = if (forceRefresh || initial.status == null) {
            val refreshed = widgetController.refreshStatus(vin = initial.vin, cached = !forceRefresh)
            val latest = snapshotStore.load().vehicles.firstOrNull { it.vin == initial.vin } ?: initial
            if (!refreshed && latest.status == null) {
                throw AssistantException.CommandFailed(
                    "Unable to fetch status for ${initial.displayName}. Please check your connection and try again.",
                )
            }
            latest
        } else {
            initial
        }

        val status = target.status
            ?: throw AssistantException.CommandFailed("No status telemetry available for ${target.displayName}.")

        val ev = status.evStatus
        val evRangeText = ev?.let { prefs.distanceUnit.format(it.evRange.range.length, it.evRange.range.units) }
        val gasRangeText = status.gasRange?.let { prefs.distanceUnit.format(it.range.length, it.range.units) }
        val climateTemp = prefs.temperatureUnit.format(
            status.climateStatus.temperature.value,
            status.climateStatus.temperature.units,
        )
        val locationSummary = if (status.hasCoordinates && !prefs.redactPII) {
            runCatching {
                locationResolver.resolveAddress(status.location.latitude, status.location.longitude)
            }.getOrNull()
        } else {
            null
        }

        AssistantVehicleStatus(
            vin = target.vin,
            vehicleName = target.displayName,
            lockStatus = status.lockStatus,
            batteryPercent = ev?.evRange?.percentage?.roundToInt(),
            evRange = evRangeText,
            gasRange = gasRangeText,
            isPluggedIn = ev?.pluggedIn,
            isCharging = ev?.charging,
            isClimateOn = status.climateStatus.airControlOn,
            climateTargetTemperature = climateTemp,
            isDefrostOn = status.climateStatus.defrostOn,
            openDoorsSummary = status.doorOpen?.summary ?: "Closed",
            isTrunkOpen = status.trunkOpen,
            isHoodOpen = status.hoodOpen,
            tirePressureWarning = status.tirePressureWarning?.summary,
            locationSummary = locationSummary,
            lastSyncedEpochMs = status.syncDateMs ?: status.lastUpdatedMs,
        )
    }

    suspend fun lockVehicle(vehicleQuery: String? = null): AssistantCommandResult = withContext(ioDispatcher) {
        val target = resolveVehicle(vehicleQuery)
        dispatchOrThrow(
            target = target,
            command = VehicleCommandDto.lock(),
            action = "lock",
            successMessage = "Locked ${target.displayName}.",
        )
    }

    /**
     * Validates authentication and resolves the target vehicle for an unlock request
     * WITHOUT sending any OEM unlock command. Callers must hand off to a foreground
     * biometric/device-credential verification overlay before unlocking.
     */
    suspend fun prepareUnlockVehicle(vehicleQuery: String? = null): PreparedUnlockTarget = withContext(ioDispatcher) {
        val target = resolveVehicle(vehicleQuery)
        PreparedUnlockTarget(
            vin = target.vin,
            displayName = target.displayName,
        )
    }

    suspend fun startClimate(
        vehicleQuery: String? = null,
        presetName: String? = null,
        temperature: Double? = null,
        defrost: Boolean? = null,
        steeringWheelHeat: Boolean? = null,
        durationMinutes: Int? = null,
    ): AssistantCommandResult = withContext(ioDispatcher) {
        val target = resolveVehicle(vehicleQuery)
        val prefs = sessionRepository.loadPreferences()

        val matchedPreset = if (!presetName.isNullOrBlank()) {
            val query = presetName.trim()
            val exact = prefs.climatePresets.firstOrNull { it.name.equals(query, ignoreCase = true) }
            if (exact != null) {
                exact
            } else {
                val partial = prefs.climatePresets.filter { it.name.contains(query, ignoreCase = true) }
                when (partial.size) {
                    1 -> partial.first()
                    else -> {
                        val names = prefs.climatePresets.joinToString(", ") { it.name }
                        throw AssistantException.InvalidParameter(
                            "Unknown climate preset \"$query\". Available presets: $names.",
                        )
                    }
                }
            }
        } else {
            null
        }

        val unitWire = if (prefs.temperatureUnit == TemperatureDisplayUnit.CELSIUS) "celsius" else "fahrenheit"
        val defaultTemp = if (prefs.temperatureUnit == TemperatureDisplayUnit.CELSIUS) 22.0 else 72.0
        val baseOptions = matchedPreset?.options ?: ClimateOptionsDto(
            climate = true,
            temperature = TemperatureDto(units = unitWire, value = defaultTemp),
            defrost = false,
            duration = 10,
        )

        val resolvedTemp = if (temperature != null) {
            when (prefs.temperatureUnit) {
                TemperatureDisplayUnit.CELSIUS -> {
                    if (temperature !in 15.0..30.0) {
                        throw AssistantException.InvalidParameter(
                            "Temperature $temperature°C is out of range (15°C to 30°C).",
                        )
                    }
                    TemperatureDto(units = "celsius", value = temperature)
                }
                TemperatureDisplayUnit.FAHRENHEIT -> {
                    if (temperature !in 60.0..85.0) {
                        throw AssistantException.InvalidParameter(
                            "Temperature $temperature°F is out of range (60°F to 85°F).",
                        )
                    }
                    TemperatureDto(units = "fahrenheit", value = temperature)
                }
            }
        } else {
            baseOptions.temperature
        }

        val resolvedDuration = if (durationMinutes != null) {
            if (durationMinutes !in 1..15) {
                throw AssistantException.InvalidParameter(
                    "Climate duration $durationMinutes minutes is out of range (1 to 15 minutes).",
                )
            }
            durationMinutes
        } else {
            baseOptions.duration
        }

        val finalOptions = baseOptions.copy(
            climate = true,
            temperature = resolvedTemp,
            defrost = defrost ?: baseOptions.defrost,
            rearDefrost = if (defrost == true) true else baseOptions.rearDefrost,
            steeringWheel = steeringWheelHeat?.let { if (it) 1 else 0 } ?: baseOptions.steeringWheel,
            duration = resolvedDuration,
        )

        val formattedTemp = prefs.temperatureUnit.format(finalOptions.temperature.value, finalOptions.temperature.units)
        val label = matchedPreset?.let { " (${it.name})" }.orEmpty()
        dispatchOrThrow(
            target = target,
            command = VehicleCommandDto.startClimate(finalOptions),
            action = "startClimate",
            successMessage = "Started climate$label for ${target.displayName} at $formattedTemp.",
        )
    }

    suspend fun stopClimate(vehicleQuery: String? = null): AssistantCommandResult = withContext(ioDispatcher) {
        val target = resolveVehicle(vehicleQuery)
        dispatchOrThrow(
            target = target,
            command = VehicleCommandDto.stopClimate(),
            action = "stopClimate",
            successMessage = "Stopped climate for ${target.displayName}.",
        )
    }

    suspend fun startCharging(vehicleQuery: String? = null): AssistantCommandResult = withContext(ioDispatcher) {
        val target = resolveVehicle(vehicleQuery)
        if (!target.hasElectricCapability) {
            throw AssistantException.UnsupportedOperation(
                "${target.displayName} does not support EV charging commands.",
            )
        }
        dispatchOrThrow(
            target = target,
            command = VehicleCommandDto.startCharge(),
            action = "startCharge",
            successMessage = "Started charging ${target.displayName}.",
        )
    }

    suspend fun stopCharging(vehicleQuery: String? = null): AssistantCommandResult = withContext(ioDispatcher) {
        val target = resolveVehicle(vehicleQuery)
        if (!target.hasElectricCapability) {
            throw AssistantException.UnsupportedOperation(
                "${target.displayName} does not support EV charging commands.",
            )
        }
        dispatchOrThrow(
            target = target,
            command = VehicleCommandDto.stopCharge(),
            action = "stopCharge",
            successMessage = "Stopped charging ${target.displayName}.",
        )
    }

    private suspend fun dispatchOrThrow(
        target: WidgetVehicleSnapshot,
        command: VehicleCommandDto,
        action: String,
        successMessage: String,
    ): AssistantCommandResult {
        return when (val result = widgetController.executeCommand(vin = target.vin, command = command)) {
            is WidgetCommandResult.Success -> AssistantCommandResult(
                success = true,
                action = action,
                vehicleName = target.displayName,
                message = successMessage,
            )
            is WidgetCommandResult.NotSignedIn -> throw AssistantException.NotSignedIn(
                "Session expired. Open Greenlink to sign in again.",
            )
            is WidgetCommandResult.Failed -> throw AssistantException.CommandFailed(result.message)
        }
    }

    private suspend fun ensureAuthenticatedSnapshot(): WidgetStateSnapshot {
        val accountsState = sessionRepository.loadAccountsState()
        val account = accountsState.accounts.firstOrNull { it.accountKey == accountsState.activeAccountKey }
            ?: accountsState.accounts.firstOrNull()
            ?: throw AssistantException.NotSignedIn()

        if (!hasReusableCredentials(account)) {
            throw AssistantException.NotSignedIn(
                "Saved credentials are missing or expired. Open Greenlink to sign in again.",
            )
        }

        val current = snapshotStore.load()
        if (current.vehicles.isNotEmpty() && current.activeAccountKey == account.accountKey) {
            return current
        }

        widgetController.refreshStatus(vin = null, cached = true)
        return snapshotStore.load()
    }

    private fun hasReusableCredentials(account: StoredAccount): Boolean {
        val validToken = account.authToken?.takeIf { it.isValid(nowProvider()) }
        val refresh = account.refreshToken ?: account.authToken?.refreshToken
        val decrypted = account.encryptedCredentials?.let { credentialVault.decrypt(it) }
        return validToken != null || !refresh.isNullOrBlank() || decrypted != null
    }

    private suspend fun resolveVehicle(vehicleQuery: String?): WidgetVehicleSnapshot {
        val snapshot = ensureAuthenticatedSnapshot()
        if (snapshot.vehicles.isEmpty()) {
            throw AssistantException.VehicleNotFound(vehicleQuery.orEmpty(), emptyList())
        }
        val query = vehicleQuery?.trim().orEmpty()
        if (query.isEmpty()) {
            return snapshot.activeVehicle ?: snapshot.vehicles.first()
        }

        snapshot.vehicles.firstOrNull { it.vin.equals(query, ignoreCase = true) }?.let { return it }
        snapshot.vehicles.firstOrNull { it.displayName.equals(query, ignoreCase = true) }?.let { return it }
        snapshot.vehicles.firstOrNull { it.model.equals(query, ignoreCase = true) }?.let { return it }

        val partialMatches = snapshot.vehicles.filter { v ->
            v.displayName.contains(query, ignoreCase = true) ||
                v.model.contains(query, ignoreCase = true) ||
                v.vin.endsWith(query, ignoreCase = true)
        }
        return when (partialMatches.size) {
            1 -> partialMatches.first()
            0 -> throw AssistantException.VehicleNotFound(
                query = query,
                availableVehicles = snapshot.vehicles.map { it.displayName },
            )
            else -> throw AssistantException.AmbiguousVehicle(
                query = query,
                matches = partialMatches.map { it.displayName },
            )
        }
    }
}
