package dev.payton.betterblue.bridge

import android.content.Context
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal val BridgeJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

@Serializable
private data class SendMfaRequest(val xid: String, val otpKey: String, val method: String)

@Serializable
private data class VerifyMfaRequest(val xid: String, val otpKey: String, val code: String)

@Serializable
private data class CompleteMfaRequest(val sid: String, val rmToken: String)

@Serializable
private data class FetchVehiclesRequest(val authToken: AuthTokenDto)

@Serializable
private data class FetchVehicleStatusRequest(
    val vehicle: VehicleDto,
    val authToken: AuthTokenDto,
    val cached: Boolean,
)

@Serializable
private data class SendCommandRequest(
    val vehicle: VehicleDto,
    val authToken: AuthTokenDto,
    val command: VehicleCommandDto,
)

@Serializable
private data class FetchEvTripRequest(val vehicle: VehicleDto, val authToken: AuthTokenDto)

@Serializable
private data class FetchSurroundViewImageryRequest(
    val capture: SurroundViewCaptureDto,
    val vehicle: VehicleDto,
    val authToken: AuthTokenDto,
)

/**
 * Production implementation backed by the cross-compiled Swift BetterBlueKit
 * shared library (`libBetterBlueKitC.so`) via `libbetterbluekit_jni.so`.
 */
class SwiftBetterBlueGateway(
    private val appContext: Context,
) : BetterBlueGateway {

    private val _events = MutableSharedFlow<BridgeEvent>(
        replay = 0,
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<BridgeEvent> = _events.asSharedFlow()

    private companion object {
        val initLock = Any()

        @Volatile
        var processInitializedStatus: RuntimeStatus? = null
    }

    @Volatile
    private var callbackRegistered = false

    private val eventCallback = NativeEventCallback { eventType, jsonPayload ->
        when (eventType) {
            "httpLog" -> runCatching {
                BridgeJson.decodeFromString<HttpLogDto>(jsonPayload)
            }.onSuccess { _events.tryEmit(BridgeEvent.HttpLog(it)) }

            "bbLog" -> runCatching {
                BridgeJson.decodeFromString<SwiftLogDto>(jsonPayload)
            }.onSuccess { _events.tryEmit(BridgeEvent.SwiftLog(it)) }

            "rememberMeTokenRotated" -> runCatching {
                BridgeJson.decodeFromString<TokenRotationDto>(jsonPayload)
            }.onSuccess { _events.tryEmit(BridgeEvent.RememberMeTokenRotated(it.token)) }

            "refreshTokenRotated" -> runCatching {
                BridgeJson.decodeFromString<TokenRotationDto>(jsonPayload)
            }.onSuccess { _events.tryEmit(BridgeEvent.RefreshTokenRotated(it.token)) }
        }
    }

    override fun initialize(): RuntimeStatus {
        processInitializedStatus?.let { existing ->
            if (!callbackRegistered) {
                synchronized(initLock) {
                    if (!callbackRegistered) {
                        BetterBlueNative.nativeSetLogCallback(eventCallback)
                        callbackRegistered = true
                    }
                }
            }
            return existing
        }
        synchronized(initLock) {
            processInitializedStatus?.let { existing ->
                if (!callbackRegistered) {
                    BetterBlueNative.nativeSetLogCallback(eventCallback)
                    callbackRegistered = true
                }
                return existing
            }
            val certExport = AndroidCertStore.exportTrustedRootsPem(appContext)
            BetterBlueNative.nativeInit(certExport.path)
            BetterBlueNative.nativeSetLogCallback(eventCallback)
            callbackRegistered = true
            val versionJson = BetterBlueNative.nativeVersion()
            val info = BridgeJson.decodeFromString<PlatformInfoDto>(versionJson)
            return RuntimeStatus(
                platformInfo = info,
                caCertificateCount = certExport.certificateCount,
                nativeLoaded = true,
            ).also { processInitializedStatus = it }
        }
    }

    override fun troubleshootingMarkdown(): String {
        initialize()
        return BetterBlueNative.nativeTroubleshootingMarkdown()
    }

    override fun supportedRegions(brand: Brand): List<Region> {
        initialize()
        val raw = BetterBlueNative.nativeSupportedRegions(brand.wireValue)
        return BridgeJson.decodeFromString<List<String>>(raw).mapNotNull(Region::fromWire)
    }

    override fun betaRegions(brand: Brand): Set<Region> {
        initialize()
        val raw = BetterBlueNative.nativeBetaRegions(brand.wireValue)
        return BridgeJson.decodeFromString<List<String>>(raw).mapNotNull(Region::fromWire).toSet()
    }

    override fun requiresPin(brand: Brand, region: Region): Boolean {
        initialize()
        return BetterBlueNative.nativeRequiresPin(brand.wireValue, region.wireValue)
    }

    override fun createClient(config: ClientConfigDto): Long {
        initialize()
        val configJson = BridgeJson.encodeToString(config)
        val errOut = arrayOfNulls<String>(1)
        val handle = BetterBlueNative.nativeCreateClient(configJson, eventCallback, errOut)
        if (handle == 0L) {
            val errJson = errOut[0]
            val parsed = errJson?.let {
                runCatching { BridgeJson.decodeFromString<APIErrorDto>(it) }.getOrNull()
            } ?: APIErrorDto(message = errJson ?: "Failed to create BetterBlueKit client")
            throw BetterBlueApiException(parsed)
        }
        return handle
    }

    override fun destroyClient(handle: Long) {
        if (handle != 0L) {
            BetterBlueNative.nativeDestroyClient(handle)
        }
    }

    override fun optionalFeatures(handle: Long): Set<String> {
        if (handle == 0L) return emptySet()
        val raw = BetterBlueNative.nativeOptionalFeatures(handle)
        return runCatching { BridgeJson.decodeFromString<List<String>>(raw).toSet() }
            .getOrDefault(emptySet())
    }

    override suspend fun registerDevice(handle: Long): String? =
        invokeAsync<RegisterDeviceResponseDto> { cb ->
            BetterBlueNative.nativeRegisterDevice(handle, cb)
        }.deviceId

    override suspend fun login(handle: Long): AuthTokenDto =
        invokeAsync { cb -> BetterBlueNative.nativeLogin(handle, cb) }

    override suspend fun sendMfaCode(
        handle: Long,
        xid: String,
        otpKey: String,
        method: MfaMethod,
    ) {
        val req = BridgeJson.encodeToString(SendMfaRequest(xid, otpKey, method.wireValue))
        invokeAsyncUnit { cb -> BetterBlueNative.nativeSendMfaCode(handle, req, cb) }
    }

    override suspend fun verifyMfaCode(
        handle: Long,
        xid: String,
        otpKey: String,
        code: String,
    ): VerifyMfaResponseDto {
        val req = BridgeJson.encodeToString(VerifyMfaRequest(xid, otpKey, code))
        return invokeAsync { cb -> BetterBlueNative.nativeVerifyMfaCode(handle, req, cb) }
    }

    override suspend fun completeMfaLogin(
        handle: Long,
        sid: String,
        rmToken: String,
    ): AuthTokenDto {
        val req = BridgeJson.encodeToString(CompleteMfaRequest(sid, rmToken))
        return invokeAsync { cb -> BetterBlueNative.nativeCompleteMfaLogin(handle, req, cb) }
    }

    override suspend fun fetchVehicles(handle: Long, authToken: AuthTokenDto): List<VehicleDto> {
        val req = BridgeJson.encodeToString(FetchVehiclesRequest(authToken))
        return invokeAsync { cb -> BetterBlueNative.nativeFetchVehicles(handle, req, cb) }
    }

    override suspend fun fetchVehicleStatus(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
        cached: Boolean,
    ): VehicleStatusDto {
        val req = BridgeJson.encodeToString(FetchVehicleStatusRequest(vehicle, authToken, cached))
        return invokeAsync { cb -> BetterBlueNative.nativeFetchVehicleStatus(handle, req, cb) }
    }

    override suspend fun sendCommand(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
        command: VehicleCommandDto,
    ) {
        val req = BridgeJson.encodeToString(SendCommandRequest(vehicle, authToken, command))
        invokeAsyncUnit { cb -> BetterBlueNative.nativeSendCommand(handle, req, cb) }
    }

    override suspend fun fetchEvTripSummary(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    ): List<EvTripSummaryDto> {
        val req = BridgeJson.encodeToString(FetchEvTripRequest(vehicle, authToken))
        return invokeAsync { cb -> BetterBlueNative.nativeFetchEvTripSummary(handle, req, cb) }
    }

    override suspend fun requestSurroundViewCapture(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    ) {
        val req = BridgeJson.encodeToString(FetchEvTripRequest(vehicle, authToken))
        invokeAsyncUnit { cb -> BetterBlueNative.nativeRequestSurroundViewCapture(handle, req, cb) }
    }

    override suspend fun fetchSurroundViewCaptures(
        handle: Long,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    ): List<SurroundViewCaptureDto> {
        val req = BridgeJson.encodeToString(FetchEvTripRequest(vehicle, authToken))
        return invokeAsync { cb -> BetterBlueNative.nativeFetchSurroundViewCaptures(handle, req, cb) }
    }

    override suspend fun fetchSurroundViewImagery(
        handle: Long,
        capture: SurroundViewCaptureDto,
        vehicle: VehicleDto,
        authToken: AuthTokenDto,
    ): SurroundViewCaptureDto {
        val req = BridgeJson.encodeToString(FetchSurroundViewImageryRequest(capture, vehicle, authToken))
        return invokeAsync { cb -> BetterBlueNative.nativeFetchSurroundViewImagery(handle, req, cb) }
    }

    private suspend inline fun <reified T> invokeAsync(
        crossinline block: (NativeAsyncCallback) -> Unit,
    ): T = suspendCancellableCoroutine { cont ->
        block(NativeAsyncCallback { ok, jsonPayload ->
            if (!cont.isActive) return@NativeAsyncCallback
            if (ok) {
                runCatching { BridgeJson.decodeFromString<T>(jsonPayload) }
                    .onSuccess { cont.resume(it) }
                    .onFailure { cont.resumeWithException(it) }
            } else {
                cont.resumeWithException(parseApiException(jsonPayload))
            }
        })
    }

    private suspend inline fun invokeAsyncUnit(
        crossinline block: (NativeAsyncCallback) -> Unit,
    ) = suspendCancellableCoroutine<Unit> { cont ->
        block(NativeAsyncCallback { ok, jsonPayload ->
            if (!cont.isActive) return@NativeAsyncCallback
            if (ok) {
                cont.resume(Unit)
            } else {
                cont.resumeWithException(parseApiException(jsonPayload))
            }
        })
    }

    private fun parseApiException(jsonPayload: String): BetterBlueApiException {
        val dto = runCatching { BridgeJson.decodeFromString<APIErrorDto>(jsonPayload) }
            .getOrElse { APIErrorDto(message = jsonPayload.ifBlank { "Unknown Swift API error" }) }
        return BetterBlueApiException(dto)
    }
}
