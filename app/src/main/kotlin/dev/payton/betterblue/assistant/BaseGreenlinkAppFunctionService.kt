package dev.payton.betterblue.assistant

import android.app.PendingIntent
import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionAppUnknownException
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionNotSupportedException
import androidx.appfunctions.AppFunctionPermissionRequiredException
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import dev.payton.betterblue.BetterBlueApplication
import dev.payton.betterblue.widget.WidgetCommandActivity

/**
 * Android 16+ Jetpack AppFunctions entry point exposing Greenlink vehicle controls
 * and telemetry to Gemini and system AI agents.
 *
 * Safe/reversible commands (lock, status, climate, charging) execute headlessly.
 * Unlocking never executes silently in the background; [unlockVehicle] returns an
 * immutable [PendingIntent] targeting the non-exported biometric verification overlay.
 */
@RequiresApi(36)
@AppFunctionServiceEntryPoint(
    serviceName = "GreenlinkAppFunctionService",
    appFunctionXmlFileName = "greenlink_app_function_service",
)
abstract class BaseGreenlinkAppFunctionService : AppFunctionService() {

    private fun controller(): AssistantVehicleController {
        val app = application as BetterBlueApplication
        return app.createAssistantVehicleController()
    }

    /**
     * Lists all connected vehicles linked to the signed-in Greenlink account.
     *
     * @return The list of vehicles with their names, powertrain types, active selection, and latest cached range or battery level.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun listVehicles(): ListVehiclesResult = mapErrors {
        val result = controller().listVehicles()
        ListVehiclesResult(
            vehicles = result.vehicles.map { v ->
                VehicleSummaryResult(
                    vin = v.vin,
                    displayName = v.displayName,
                    model = v.model,
                    modelYear = v.modelYear,
                    fuelType = v.fuelType,
                    isActive = v.isActive,
                    lockStatus = v.lockStatus,
                    batteryPercent = v.batteryPercent,
                    formattedRange = v.formattedRange,
                )
            },
            activeVehicleName = result.activeVehicleName,
        )
    }

    /**
     * Checks a connected vehicle's current status including door locks, battery percentage, driving range, charging state, climate state, and door/tire warnings.
     *
     * @param vehicleName Optional vehicle name, model, or VIN. Omit to check the primary active vehicle.
     * @param forceRefresh Set to true to request a live poll from the vehicle instead of returning cached telemetry.
     * @return Structured telemetry summary for the vehicle.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getVehicleStatus(
        vehicleName: String? = null,
        forceRefresh: Boolean = false,
    ): VehicleStatusResult = mapErrors {
        val status = controller().getVehicleStatus(
            vehicleQuery = vehicleName,
            forceRefresh = forceRefresh,
        )
        VehicleStatusResult(
            vin = status.vin,
            vehicleName = status.vehicleName,
            lockStatus = status.lockStatus,
            batteryPercent = status.batteryPercent,
            evRange = status.evRange,
            gasRange = status.gasRange,
            isPluggedIn = status.isPluggedIn,
            isCharging = status.isCharging,
            isClimateOn = status.isClimateOn,
            climateTargetTemperature = status.climateTargetTemperature,
            isDefrostOn = status.isDefrostOn,
            openDoorsSummary = status.openDoorsSummary,
            isTrunkOpen = status.isTrunkOpen,
            isHoodOpen = status.isHoodOpen,
            tirePressureWarning = status.tirePressureWarning,
            locationSummary = status.locationSummary,
            lastSyncedEpochMs = status.lastSyncedEpochMs,
        )
    }

    /**
     * Locks the doors of a connected vehicle remotely.
     *
     * @param vehicleName Optional vehicle name, model, or VIN. Omit to lock the primary active vehicle.
     * @return Confirmation that the lock command was sent to the vehicle.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun lockVehicle(
        vehicleName: String? = null,
    ): VehicleCommandResult = mapErrors {
        controller().lockVehicle(vehicleQuery = vehicleName).toAppFunctionResult()
    }

    /**
     * Requests unlocking the doors of a connected vehicle. Does not unlock silently in the background; returns a PendingIntent that prompts the user for biometric or device credential verification before unlocking.
     *
     * @param vehicleName Optional vehicle name, model, or VIN. Omit to target the primary active vehicle.
     * @return A verification handoff containing an immutable PendingIntent to confirm and complete unlocking.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun unlockVehicle(
        vehicleName: String? = null,
    ): UnlockVerificationResult = mapErrors {
        val target = controller().prepareUnlockVehicle(vehicleQuery = vehicleName)
        val intent = WidgetCommandActivity.createAssistantUnlockIntent(
            context = this,
            vin = target.vin,
            vehicleName = target.displayName,
        )
        val pendingIntent = PendingIntent.getActivity(
            this,
            target.vin.hashCode() and 0x7FFFFFFF,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        UnlockVerificationResult(
            requiresVerification = true,
            vehicleName = target.displayName,
            message = "Verification is required to unlock ${target.displayName}. Open the prompt to verify with biometrics or device PIN.",
            verificationIntent = pendingIntent,
        )
    }

    /**
     * Starts remote cabin climate control on a connected vehicle using a saved preset or custom temperature and defrost settings.
     *
     * @param vehicleName Optional vehicle name, model, or VIN. Omit to target the primary active vehicle.
     * @param presetName Optional saved climate preset name (for example "Warm Up", "Cool Down", or "Winter Defrost").
     * @param temperature Optional target cabin temperature in the user's preferred unit (60 to 85 Fahrenheit or 15 to 30 Celsius).
     * @param defrost Optional flag to enable windshield and rear defrost.
     * @param steeringWheelHeat Optional flag to enable steering wheel heating.
     * @param durationMinutes Optional climate run duration in minutes (1 to 15).
     * @return Confirmation that remote climate control was started.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun startClimate(
        vehicleName: String? = null,
        presetName: String? = null,
        temperature: Double? = null,
        defrost: Boolean? = null,
        steeringWheelHeat: Boolean? = null,
        durationMinutes: Int? = null,
    ): VehicleCommandResult = mapErrors {
        controller().startClimate(
            vehicleQuery = vehicleName,
            presetName = presetName,
            temperature = temperature,
            defrost = defrost,
            steeringWheelHeat = steeringWheelHeat,
            durationMinutes = durationMinutes,
        ).toAppFunctionResult()
    }

    /**
     * Stops active remote cabin climate control on a connected vehicle.
     *
     * @param vehicleName Optional vehicle name, model, or VIN. Omit to target the primary active vehicle.
     * @return Confirmation that remote climate control was stopped.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun stopClimate(
        vehicleName: String? = null,
    ): VehicleCommandResult = mapErrors {
        controller().stopClimate(vehicleQuery = vehicleName).toAppFunctionResult()
    }

    /**
     * Starts high-voltage EV battery charging on a plugged-in electric or plug-in hybrid vehicle.
     *
     * @param vehicleName Optional vehicle name, model, or VIN. Omit to target the primary active vehicle.
     * @return Confirmation that charging was started.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun startCharging(
        vehicleName: String? = null,
    ): VehicleCommandResult = mapErrors {
        controller().startCharging(vehicleQuery = vehicleName).toAppFunctionResult()
    }

    /**
     * Stops active high-voltage EV battery charging on an electric or plug-in hybrid vehicle.
     *
     * @param vehicleName Optional vehicle name, model, or VIN. Omit to target the primary active vehicle.
     * @return Confirmation that charging was stopped.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun stopCharging(
        vehicleName: String? = null,
    ): VehicleCommandResult = mapErrors {
        controller().stopCharging(vehicleQuery = vehicleName).toAppFunctionResult()
    }

    private fun AssistantCommandResult.toAppFunctionResult() = VehicleCommandResult(
        success = success,
        action = action,
        vehicleName = vehicleName,
        message = message,
    )

    private inline fun <T> mapErrors(block: () -> T): T {
        return try {
            block()
        } catch (e: AssistantException.NotSignedIn) {
            throw AppFunctionPermissionRequiredException(e.message)
        } catch (e: AssistantException.VehicleNotFound) {
            throw AppFunctionInvalidArgumentException(e.message)
        } catch (e: AssistantException.AmbiguousVehicle) {
            throw AppFunctionInvalidArgumentException(e.message)
        } catch (e: AssistantException.InvalidParameter) {
            throw AppFunctionInvalidArgumentException(e.message)
        } catch (e: AssistantException.UnsupportedOperation) {
            throw AppFunctionNotSupportedException(e.message)
        } catch (e: AssistantException.CommandFailed) {
            throw AppFunctionAppUnknownException(e.message)
        }
    }
}
