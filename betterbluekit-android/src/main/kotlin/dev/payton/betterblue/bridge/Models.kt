package dev.payton.betterblue.bridge

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
enum class Brand(val wireValue: String, val displayName: String) {
    HYUNDAI("hyundai", "Hyundai"),
    KIA("kia", "Kia"),
    GENESIS("genesis", "Genesis");

    companion object {
        fun fromWire(value: String): Brand? = entries.firstOrNull {
            it.wireValue.equals(value, ignoreCase = true)
        }
    }
}

@Serializable
enum class Region(val wireValue: String, val displayName: String) {
    USA("US", "USA"),
    CANADA("CA", "Canada"),
    EUROPE("EU", "Europe"),
    AUSTRALIA("AU", "Australia"),
    CHINA("CN", "China"),
    INDIA("IN", "India"),
    NEW_ZEALAND("NZ", "New Zealand"),
    JAPAN("JP", "Japan"),
    BRAZIL("BR", "Brazil");

    companion object {
        fun fromWire(value: String): Region? = entries.firstOrNull {
            it.wireValue.equals(value, ignoreCase = true)
        }
    }
}

@Serializable
data class PlatformInfoDto(
    val library: String,
    val operatingSystem: String,
    val architecture: String,
    val caBundlePath: String? = null,
)

@Serializable
data class APIErrorDto(
    val message: String,
    val code: Int? = null,
    val apiName: String? = null,
    val errorType: String = "general",
    val displayLabel: String = "Error",
    val userInfo: Map<String, String>? = null,
) {
    val isMfaRequired: Boolean get() = errorType == "requiresMFA"

    fun toMfaChallenge(): MfaChallenge? {
        if (!isMfaRequired) return null
        val info = userInfo ?: return null
        val xid = info["xid"].orEmpty()
        val otpKey = info["otpKey"].orEmpty()
        return MfaChallenge(
            xid = xid,
            otpKey = otpKey,
            hasEmail = info["hasEmail"] == "true" || !info["email"].isNullOrBlank(),
            hasPhone = info["hasPhone"] == "true" || !info["phone"].isNullOrBlank(),
            email = info["email"],
            phone = info["phone"],
            rmTokenExpired = info["rmTokenExpired"] == "true",
            message = message,
        )
    }
}

data class MfaChallenge(
    val xid: String,
    val otpKey: String,
    val hasEmail: Boolean,
    val hasPhone: Boolean,
    val email: String?,
    val phone: String?,
    val rmTokenExpired: Boolean,
    val message: String,
)

enum class MfaMethod(val wireValue: String, val displayName: String) {
    EMAIL("email", "Email"),
    SMS("sms", "SMS"),
}

class BetterBlueApiException(val error: APIErrorDto) : Exception(error.message)

@Serializable
data class ClientConfigDto(
    val brand: String,
    val region: String,
    val username: String,
    val password: String,
    val pin: String = "",
    val accountId: String,
    val refreshToken: String? = null,
    val rememberMeToken: String? = null,
    val deviceId: String? = null,
    val redactPII: Boolean = true,
)

@Serializable
data class AuthTokenDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Double,
) {
    val expiresAtMs: Long get() = expiresAt.toLong()

    fun isValid(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs < (expiresAtMs - 300_000L)
}

@Serializable
data class RegisterDeviceResponseDto(
    val deviceId: String? = null,
)

@Serializable
data class VerifyMfaResponseDto(
    val rememberMeToken: String,
    val sid: String,
)

@Serializable
data class DistanceDto(
    val length: Double,
    val units: String,
) {
    val abbreviation: String get() = if (units == "kilometers") "km" else "mi"
}

@Serializable
data class TemperatureDto(
    val units: String,
    val value: Double,
) {
    val symbol: String get() = if (units == "celsius") "°C" else "°F"
}

@Serializable
data class VehicleDto(
    val regId: String,
    val vin: String,
    val model: String,
    val accountId: String,
    val fuelType: String,
    val generation: Int,
    val odometer: DistanceDto,
    val vehicleKey: String? = null,
    val marketOptions: JsonElement? = null,
    val modelYear: Int? = null,
) {
    val hasElectricCapability: Boolean get() = fuelType != "gas"
}

@Serializable
data class FuelRangeDto(
    val range: DistanceDto,
    val percentage: Double,
)

@Serializable
data class TimeOfDayDto(
    val hour: Int,
    val minute: Int,
)

@Serializable
data class OffPeakWindowDto(
    val start: TimeOfDayDto,
    val end: TimeOfDayDto,
)

@Serializable
data class ChargingScheduleDto(
    val offPeakWindow: OffPeakWindowDto,
    val offPeakPreference: String? = null,
)

@Serializable
data class EvStatusDto(
    val charging: Boolean,
    val chargeSpeed: Double,
    val pluggedIn: Boolean,
    val plugType: Int,
    val evRange: FuelRangeDto,
    val chargeTimeSeconds: Long,
    val targetSocAC: Double? = null,
    val targetSocDC: Double? = null,
    val waitingForScheduledCharge: Boolean = false,
    val chargingSchedule: ChargingScheduleDto? = null,
) {
    val plugLabel: String
        get() = when (plugType) {
            1 -> "DC Fast"
            2 -> "AC Charger"
            3 -> "Plugged In"
            else -> "Unplugged"
        }
}

@Serializable
data class LocationDto(
    val latitude: Double,
    val longitude: Double,
)

@Serializable
data class ClimateStatusDto(
    val defrostOn: Boolean,
    val airControlOn: Boolean,
    val steeringWheelHeatingOn: Boolean,
    val temperature: TemperatureDto,
)

@Serializable
data class DoorStatusDto(
    val frontLeft: Boolean,
    val frontRight: Boolean,
    val backLeft: Boolean,
    val backRight: Boolean,
) {
    val anyOpen: Boolean get() = frontLeft || frontRight || backLeft || backRight
    val summary: String
        get() = buildList {
            if (frontLeft) add("FL")
            if (frontRight) add("FR")
            if (backLeft) add("BL")
            if (backRight) add("BR")
        }.ifEmpty { listOf("Closed") }.joinToString(", ")
}

@Serializable
data class TirePressureWarningDto(
    val frontLeft: Boolean,
    val frontRight: Boolean,
    val rearLeft: Boolean,
    val rearRight: Boolean,
    val all: Boolean,
) {
    val hasWarning: Boolean get() = all || frontLeft || frontRight || rearLeft || rearRight
    val summary: String
        get() = when {
            all -> "All tires low"
            !hasWarning -> "OK"
            else -> buildList {
                if (frontLeft) add("FL")
                if (frontRight) add("FR")
                if (rearLeft) add("RL")
                if (rearRight) add("RR")
            }.joinToString(", ") + " low"
        }
}

@Serializable
data class VehicleStatusDto(
    val vin: String,
    val lastUpdatedMs: Long,
    val syncDateMs: Long? = null,
    val gasRange: FuelRangeDto? = null,
    val evStatus: EvStatusDto? = null,
    val location: LocationDto,
    val hasCoordinates: Boolean,
    val lockStatus: String,
    val climateStatus: ClimateStatusDto,
    val odometer: DistanceDto? = null,
    val battery12V: Int? = null,
    val doorOpen: DoorStatusDto? = null,
    val trunkOpen: Boolean? = null,
    val hoodOpen: Boolean? = null,
    val tirePressureWarning: TirePressureWarningDto? = null,
    val engineOn: Boolean? = null,
    val accessoryOn: Boolean? = null,
    val remoteIgnition: Boolean? = null,
    val isDriving: Boolean = false,
    val washerFluidLow: Boolean? = null,
)

@Serializable
data class ClimateOptionsDto(
    val climate: Boolean = true,
    val temperature: TemperatureDto = TemperatureDto(units = "fahrenheit", value = 72.0),
    val defrost: Boolean = false,
    val duration: Int = 10,
    val frontLeftSeat: Int = 0,
    val frontRightSeat: Int = 0,
    val rearLeftSeat: Int = 0,
    val rearRightSeat: Int = 0,
    val steeringWheel: Int = 0,
    val frontLeftVentilation: Boolean? = false,
    val frontRightVentilation: Boolean? = false,
    val rearLeftVentilation: Boolean? = false,
    val rearRightVentilation: Boolean? = false,
    val rearDefrost: Boolean? = false,
)

@Serializable
data class VehicleCommandDto(
    val type: String,
    val climateOptions: ClimateOptionsDto? = null,
    val acLevel: Int? = null,
    val dcLevel: Int? = null,
    val startHour: Int? = null,
    val startMinute: Int? = null,
    val endHour: Int? = null,
    val endMinute: Int? = null,
) {
    companion object {
        fun lock() = VehicleCommandDto(type = "lock")
        fun unlock() = VehicleCommandDto(type = "unlock")
        fun startClimate(options: ClimateOptionsDto) =
            VehicleCommandDto(type = "startClimate", climateOptions = options)
        fun stopClimate() = VehicleCommandDto(type = "stopClimate")
        fun startCharge() = VehicleCommandDto(type = "startCharge")
        fun stopCharge() = VehicleCommandDto(type = "stopCharge")
        fun setTargetSoc(acLevel: Int, dcLevel: Int) =
            VehicleCommandDto(type = "setTargetSOC", acLevel = acLevel, dcLevel = dcLevel)
        fun setChargingSchedule(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) =
            VehicleCommandDto(
                type = "setChargingSchedule",
                startHour = startHour,
                startMinute = startMinute,
                endHour = endHour,
                endMinute = endMinute,
            )
    }
}

@Serializable
data class SurroundViewCropDto(
    val originX: Int,
    val originY: Int,
    val width: Int,
    val height: Int,
)

@Serializable
data class SurroundViewTileDto(
    val position: String,
    val frameIndex: Int,
    val crop: SurroundViewCropDto? = null,
) {
    val displayName: String
        get() = when (position) {
            "front" -> "Front"
            "rear" -> "Rear"
            "left" -> "Left"
            "right" -> "Right"
            "topDown" -> "Top"
            else -> "Full"
        }
}

@Serializable
data class SurroundViewCaptureDto(
    val id: String,
    val vin: String,
    val capturedAtMs: Long? = null,
    val location: LocationDto? = null,
    val heading: Int? = null,
    val doorOpen: DoorStatusDto? = null,
    val trunkOpen: Boolean? = null,
    val sideMirrorOpen: Boolean? = null,
    val framesBase64: List<String> = emptyList(),
    val tiles: List<SurroundViewTileDto> = emptyList(),
    val providerID: String? = null,
    val isLoaded: Boolean = false,
    val byteCount: Int = 0,
)

@Serializable
data class EvTripSummaryDto(
    val id: String,
    val distance: DistanceDto,
    val odometer: DistanceDto,
    val accessoriesEnergy: Int,
    val totalEnergyUsed: Int,
    val regenEnergy: Int,
    val climateEnergy: Int,
    val drivetrainEnergy: Int,
    val batteryCareEnergy: Int,
    val startDateMs: Long,
    val durationSeconds: Long,
    val avgSpeed: Double,
    val maxSpeed: Double,
)

@Serializable
data class HttpLogDto(
    val id: String,
    val timestampMs: Long,
    val accountId: String,
    val requestType: String,
    val requestTypeDisplayName: String,
    val method: String,
    val url: String,
    val requestHeaders: Map<String, String> = emptyMap(),
    val requestBody: String? = null,
    val responseStatus: Int? = null,
    val responseHeaders: Map<String, String> = emptyMap(),
    val responseBody: String? = null,
    val error: String? = null,
    val apiError: String? = null,
    val duration: Double = 0.0,
    val isSuccess: Boolean = false,
    val statusText: String = "",
    val vin: String? = null,
)

@Serializable
data class SwiftLogDto(
    val timestampMs: Long,
    val level: String,
    val category: String,
    val message: String,
)

@Serializable
internal data class TokenRotationDto(val token: String)

sealed interface BridgeEvent {
    data class HttpLog(val log: HttpLogDto) : BridgeEvent
    data class SwiftLog(val log: SwiftLogDto) : BridgeEvent
    data class RememberMeTokenRotated(val token: String) : BridgeEvent
    data class RefreshTokenRotated(val token: String) : BridgeEvent
}

data class RuntimeStatus(
    val platformInfo: PlatformInfoDto,
    val caCertificateCount: Int,
    val nativeLoaded: Boolean,
)
