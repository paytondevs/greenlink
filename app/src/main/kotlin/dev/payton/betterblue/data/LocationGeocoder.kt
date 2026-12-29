package dev.payton.betterblue.data

import android.content.Context
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

interface LocationAddressResolver {
    suspend fun resolveAddress(latitude: Double, longitude: Double): String?
}

class AndroidLocationAddressResolver(
    private val appContext: Context,
) : LocationAddressResolver {

    @Suppress("DEPRECATION")
    override suspend fun resolveAddress(latitude: Double, longitude: Double): String? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(appContext, Locale.getDefault())
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(latitude, longitude, 1) { addresses ->
                        val formatted = addresses.firstOrNull()?.let(::formatAddress)
                        if (cont.isActive) cont.resume(formatted)
                    }
                }
            } else {
                geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()?.let(::formatAddress)
            }
        }.getOrNull()
    }

    private fun formatAddress(address: android.location.Address): String? {
        val street = listOfNotNull(address.subThoroughfare, address.thoroughfare)
            .joinToString(" ")
            .ifBlank { address.featureName }
        val city = address.locality ?: address.subAdminArea ?: address.adminArea
        return listOfNotNull(street?.takeIf { it.isNotBlank() }, city?.takeIf { it.isNotBlank() })
            .distinct()
            .joinToString(", ")
            .ifBlank { address.getAddressLine(0) }
    }
}

fun buildMapsGeoUri(latitude: Double, longitude: Double, label: String): Uri {
    val encodedLabel = Uri.encode(label)
    return Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude($encodedLabel)")
}
