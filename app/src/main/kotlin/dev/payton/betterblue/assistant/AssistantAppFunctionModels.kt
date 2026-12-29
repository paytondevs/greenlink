package dev.payton.betterblue.assistant

import android.app.PendingIntent
import androidx.appfunctions.AppFunctionSerializable

/**
 * Summary information for a single vehicle linked to the user's Greenlink account.
 *
 * @property vin Vehicle Identification Number uniquely identifying this vehicle.
 * @property displayName Human-readable vehicle name (for example "2024 IONIQ 5").
 * @property model Vehicle model name.
 * @property modelYear Optional model year of the vehicle.
 * @property fuelType Powertrain type ("electric", "phev", "hybrid", or "gas").
 * @property isActive Whether this vehicle is currently selected as the primary vehicle in Greenlink.
 * @property lockStatus Latest known door lock state ("locked" or "unlocked"), if cached.
 * @property batteryPercent Latest known EV battery percentage (0 to 100), if applicable and cached.
 * @property formattedRange Latest known estimated driving range formatted in the user's preferred units.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class VehicleSummaryResult(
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

/**
 * List of all vehicles available on the user's signed-in Greenlink account.
 *
 * @property vehicles Vehicles linked to the active Greenlink account.
 * @property activeVehicleName Display name of the currently selected primary vehicle, if any.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class ListVehiclesResult(
    val vehicles: List<VehicleSummaryResult>,
    val activeVehicleName: String?,
)

/**
 * Detailed status telemetry for a connected vehicle.
 *
 * @property vin Vehicle Identification Number.
 * @property vehicleName Human-readable vehicle name.
 * @property lockStatus Door lock state ("locked" or "unlocked").
 * @property batteryPercent EV high-voltage battery percentage (0 to 100), or null for gas-only vehicles.
 * @property evRange Estimated electric driving range formatted in the user's preferred units, or null.
 * @property gasRange Estimated fuel driving range formatted in the user's preferred units, or null.
 * @property isPluggedIn Whether an EV charging cable is plugged in, or null for gas-only vehicles.
 * @property isCharging Whether the vehicle is actively charging, or null for gas-only vehicles.
 * @property isClimateOn Whether remote cabin climate control is currently active.
 * @property climateTargetTemperature Current climate target temperature formatted in the user's preferred units.
 * @property isDefrostOn Whether windshield defrost is currently active.
 * @property openDoorsSummary Summary of open doors ("Closed" when all doors are shut).
 * @property isTrunkOpen Whether the trunk or liftgate is open, if reported.
 * @property isHoodOpen Whether the hood is open, if reported.
 * @property tirePressureWarning Tire pressure status ("OK" or affected tires), if reported.
 * @property locationSummary Approximate street/city location when location sharing is enabled, or null when redacted.
 * @property lastSyncedEpochMs Epoch timestamp in milliseconds of the last vehicle telemetry sync.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class VehicleStatusResult(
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

/**
 * Outcome of executing a remote vehicle command.
 *
 * @property success Whether the remote command was accepted by the vehicle's connected service.
 * @property action Canonical identifier of the command executed (such as "lock", "startClimate", "stopClimate", "startCharge", "stopCharge").
 * @property vehicleName Human-readable name of the target vehicle.
 * @property message Human-readable confirmation message describing the result.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class VehicleCommandResult(
    val success: Boolean,
    val action: String,
    val vehicleName: String,
    val message: String,
)

/**
 * Handoff response returned when unlocking a vehicle, because unlocking requires
 * foreground user verification (biometric or device credential) before executing.
 *
 * @property requiresVerification Always true to indicate user verification is required before the doors unlock.
 * @property vehicleName Human-readable name of the vehicle to unlock.
 * @property message Human-readable explanation prompting the user to complete verification.
 * @property verificationIntent Explicit immutable PendingIntent that opens Greenlink's biometric verification overlay to complete unlocking.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class UnlockVerificationResult(
    val requiresVerification: Boolean,
    val vehicleName: String,
    val message: String,
    val verificationIntent: PendingIntent,
)
