package dev.payton.betterblue.bridge

import kotlinx.coroutines.flow.SharedFlow

/**
 * Pure Kotlin gateway interface over the compiled Swift BetterBlueKit library,
 * enabling clean dependency injection and fast JVM/Robolectric unit testing.
 */
interface BetterBlueGateway {
    val events: SharedFlow<BridgeEvent>

    fun initialize(): RuntimeStatus
    fun troubleshootingMarkdown(): String
    fun supportedRegions(brand: Brand): List<Region>
    fun betaRegions(brand: Brand): Set<Region>
    fun requiresPin(brand: Brand, region: Region): Boolean

    fun createClient(config: ClientConfigDto): Long
    fun destroyClient(handle: Long)
    fun optionalFeatures(handle: Long): Set<String>

    suspend fun registerDevice(handle: Long): String?
    suspend fun login(handle: Long): AuthTokenDto
    suspend fun sendMfaCode(handle: Long, xid: String, otpKey: String, method: MfaMethod)
    suspend fun verifyMfaCode(handle: Long, xid: String, otpKey: String, code: String): VerifyMfaResponseDto
    suspend fun completeMfaLogin(handle: Long, sid: String, rmToken: String): AuthTokenDto
    suspend fun fetchVehicles(handle: Long, authToken: AuthTokenDto): List<VehicleDto>
    suspend fun fetchVehicleStatus(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
        cached: Boolean,
    ): VehicleStatusDto

    suspend fun sendCommand(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
        command: VehicleCommandDto,
    )

    suspend fun fetchEvTripSummary(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    ): List<EvTripSummaryDto>

    suspend fun requestSurroundViewCapture(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    )

    suspend fun fetchSurroundViewCaptures(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    ): List<SurroundViewCaptureDto>

    suspend fun fetchSurroundViewImagery(
        handle: Long,
        capture: SurroundViewCaptureDto,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    ): SurroundViewCaptureDto
}
