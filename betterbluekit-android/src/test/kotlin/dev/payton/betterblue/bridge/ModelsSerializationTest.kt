package dev.payton.betterblue.bridge

import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsSerializationTest {

    @Test
    fun authToken_decodesSwiftDoubleMillisecondsSince1970() {
        val swiftJson = """
            {"accessToken":"tok-abc","refreshToken":"ref-xyz","expiresAt":1800000000123.5}
        """.trimIndent()
        val decoded = BridgeJson.decodeFromString<AuthTokenDto>(swiftJson)
        assertEquals("tok-abc", decoded.accessToken)
        assertEquals("ref-xyz", decoded.refreshToken)
        assertEquals(1800000000123L, decoded.expiresAtMs)
        assertTrue(decoded.isValid(nowMs = 1799999000000L))
        assertFalse(decoded.isValid(nowMs = 1800000000000L))
    }

    @Test
    fun apiError_parsesMfaChallengeFields() {
        val swiftErrorJson = """
            {
              "message": "Multi-Factor Authentication Required",
              "apiName": "KiaUSA",
              "errorType": "requiresMFA",
              "displayLabel": "Verification Required",
              "userInfo": {
                "xid": "xid-123",
                "otpKey": "otp-456",
                "hasEmail": "true",
                "hasPhone": "true",
                "email": "d***@example.com",
                "phone": "***-***-1234"
              }
            }
        """.trimIndent()
        val error = BridgeJson.decodeFromString<APIErrorDto>(swiftErrorJson)
        assertTrue(error.isMfaRequired)
        val challenge = error.toMfaChallenge()
        assertNotNull(challenge)
        assertEquals("xid-123", challenge!!.xid)
        assertEquals("otp-456", challenge.otpKey)
        assertTrue(challenge.hasEmail)
        assertTrue(challenge.hasPhone)
        assertEquals("d***@example.com", challenge.email)
        assertEquals("***-***-1234", challenge.phone)
    }

    @Test
    fun vehicle_preservesOpaqueMarketOptionsRoundTrip() {
        val swiftVehicleJson = """
            {
              "regId": "REG-1",
              "vin": "KM8K3CA36PU000001",
              "model": "IONIQ 5",
              "accountId": "11111111-1111-1111-1111-111111111111",
              "fuelType": "electric",
              "generation": 3,
              "odometer": {"length": 14250.0, "units": "miles"},
              "vehicleKey": "vk-99",
              "marketOptions": {"hyundaiEurope": {"ccs2Supported": true}},
              "modelYear": 2024
            }
        """.trimIndent()
        val vehicle = BridgeJson.decodeFromString<VehicleDto>(swiftVehicleJson)
        assertEquals("IONIQ 5", vehicle.model)
        assertTrue(vehicle.hasElectricCapability)
        assertNotNull(vehicle.marketOptions)
        val reencoded = BridgeJson.encodeToString(vehicle)
        assertTrue(reencoded.contains("hyundaiEurope"))
        assertTrue(reencoded.contains("ccs2Supported"))
    }

    @Test
    fun vehicleStatus_decodesSwiftSnapshot() {
        val swiftStatusJson = """
            {
              "vin": "KM8K3CA36PU000001",
              "lastUpdatedMs": 1798404000000,
              "syncDateMs": 1798403900000,
              "evStatus": {
                "charging": true,
                "chargeSpeed": 7.4,
                "pluggedIn": true,
                "plugType": 2,
                "evRange": {"range": {"length": 212.0, "units": "miles"}, "percentage": 78.0},
                "chargeTimeSeconds": 5400,
                "targetSocAC": 80.0,
                "targetSocDC": 90.0,
                "waitingForScheduledCharge": false
              },
              "location": {"latitude": 37.3861, "longitude": -122.0839},
              "hasCoordinates": true,
              "lockStatus": "locked",
              "climateStatus": {
                "defrostOn": false,
                "airControlOn": true,
                "steeringWheelHeatingOn": true,
                "temperature": {"units": "fahrenheit", "value": 71.0}
              },
              "odometer": {"length": 14250.0, "units": "miles"},
              "battery12V": 89,
              "doorOpen": {"frontLeft": false, "frontRight": false, "backLeft": false, "backRight": false},
              "trunkOpen": false,
              "hoodOpen": false,
              "tirePressureWarning": {"frontLeft": false, "frontRight": false, "rearLeft": false, "rearRight": false, "all": false},
              "isDriving": false
            }
        """.trimIndent()
        val status = BridgeJson.decodeFromString<VehicleStatusDto>(swiftStatusJson)
        assertEquals("locked", status.lockStatus)
        assertEquals(78.0, status.evStatus?.evRange?.percentage ?: 0.0, 0.01)
        assertEquals("AC Charger", status.evStatus?.plugLabel)
        assertEquals(89, status.battery12V)
        assertEquals("Closed", status.doorOpen?.summary)
        assertEquals("OK", status.tirePressureWarning?.summary)
    }

    @Test
    fun climateCommand_serializesWithSwiftFieldNames() {
        val cmd = VehicleCommandDto.startClimate(
            ClimateOptionsDto(
                temperature = TemperatureDto(units = "fahrenheit", value = 70.0),
                defrost = true,
                duration = 15,
                steeringWheel = 1,
                rearDefrost = true,
            )
        )
        val encoded = BridgeJson.encodeToString(cmd)
        assertTrue(encoded.contains("\"type\":\"startClimate\""))
        assertTrue(encoded.contains("\"defrost\":true"))
        assertTrue(encoded.contains("\"duration\":15"))
        assertTrue(encoded.contains("\"steeringWheel\":1"))
    }

    @Test
    fun surroundViewCapture_andChargingSchedule_serializeCleanly() {
        val captureJson = """
            {
              "id": "VIN1-1798404000",
              "vin": "VIN1",
              "capturedAtMs": 1798404000000,
              "heading": 180,
              "framesBase64": ["AAEC"],
              "tiles": [{"position": "topDown", "frameIndex": 0, "crop": {"originX": 3840, "originY": 0, "width": 632, "height": 720}}],
              "isLoaded": true,
              "byteCount": 3
            }
        """.trimIndent()
        val capture = BridgeJson.decodeFromString<SurroundViewCaptureDto>(captureJson)
        assertTrue(capture.isLoaded)
        assertEquals("Top", capture.tiles.first().displayName)
        assertEquals(632, capture.tiles.first().crop?.width)

        val sched = VehicleCommandDto.setChargingSchedule(23, 0, 7, 0)
        val schedJson = BridgeJson.encodeToString(sched)
        assertTrue(schedJson.contains("\"type\":\"setChargingSchedule\""))
        assertTrue(schedJson.contains("\"startHour\":23"))
    }
}
