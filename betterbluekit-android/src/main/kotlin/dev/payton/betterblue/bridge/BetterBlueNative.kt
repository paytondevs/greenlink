package dev.payton.betterblue.bridge

import androidx.annotation.Keep

@Keep
fun interface NativeAsyncCallback {
    @Keep
    fun onComplete(ok: Boolean, jsonPayload: String)
}

@Keep
fun interface NativeEventCallback {
    @Keep
    fun onEvent(eventType: String, jsonPayload: String)
}

@Keep
internal object BetterBlueNative {
    init {
        System.loadLibrary("betterbluekit_jni")
    }

    external fun nativeInit(caBundlePath: String?): Boolean
    external fun nativeSetLogCallback(callback: NativeEventCallback?)
    external fun nativeVersion(): String
    external fun nativeTroubleshootingMarkdown(): String
    external fun nativeSupportedRegions(brand: String): String
    external fun nativeBetaRegions(brand: String): String
    external fun nativeRequiresPin(brand: String, region: String): Boolean

    external fun nativeCreateClient(
        configJson: String,
        eventCallback: NativeEventCallback?,
        errorOut: Array<String?>,
    ): Long

    external fun nativeDestroyClient(handle: Long)
    external fun nativeOptionalFeatures(handle: Long): String

    external fun nativeRegisterDevice(handle: Long, callback: NativeAsyncCallback)
    external fun nativeLogin(handle: Long, callback: NativeAsyncCallback)
    external fun nativeSendMfaCode(handle: Long, requestJson: String, callback: NativeAsyncCallback)
    external fun nativeVerifyMfaCode(handle: Long, requestJson: String, callback: NativeAsyncCallback)
    external fun nativeCompleteMfaLogin(handle: Long, requestJson: String, callback: NativeAsyncCallback)
    external fun nativeFetchVehicles(handle: Long, requestJson: String, callback: NativeAsyncCallback)
    external fun nativeFetchVehicleStatus(handle: Long, requestJson: String, callback: NativeAsyncCallback)
    external fun nativeSendCommand(handle: Long, requestJson: String, callback: NativeAsyncCallback)
    external fun nativeFetchEvTripSummary(handle: Long, requestJson: String, callback: NativeAsyncCallback)
    external fun nativeRequestSurroundViewCapture(handle: Long, requestJson: String, callback: NativeAsyncCallback)
    external fun nativeFetchSurroundViewCaptures(handle: Long, requestJson: String, callback: NativeAsyncCallback)
    external fun nativeFetchSurroundViewImagery(handle: Long, requestJson: String, callback: NativeAsyncCallback)
}
