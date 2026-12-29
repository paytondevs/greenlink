package dev.payton.betterblue.bridge

import android.content.Context
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

data class CaBundleExport(
    val path: String,
    val certificateCount: Int,
)

/**
 * Exports the Android device's live trusted root CA certificates (including
 * Conscrypt APEX updates and user-configured CAs via Android's default
 * [TrustManagerFactory]) into a PEM bundle inside [Context.getCacheDir].
 *
 * Swift's FoundationNetworking (libcurl) on Android reads `CURL_CA_BUNDLE`
 * pointing to this file so live HTTPS connections validate against the exact
 * OS trust store without bundling stale certificates.
 */
object AndroidCertStore {
    private const val PEM_FILE_NAME = "bbk_android_cacerts.pem"

    fun exportTrustedRootsPem(context: Context): CaBundleExport {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)

        val certs = linkedSetOf<X509Certificate>()
        for (manager in factory.trustManagers) {
            if (manager is X509TrustManager) {
                certs.addAll(manager.acceptedIssuers)
            }
        }

        val encoder = Base64.getMimeEncoder(64, byteArrayOf('\n'.code.toByte()))
        val pem = buildString(certs.size * 1500) {
            for (cert in certs) {
                append("-----BEGIN CERTIFICATE-----\n")
                append(encoder.encodeToString(cert.encoded))
                append("\n-----END CERTIFICATE-----\n")
            }
        }

        val target = File(context.cacheDir, PEM_FILE_NAME)
        val tmp = File(context.cacheDir, "$PEM_FILE_NAME.tmp")
        tmp.writeText(pem, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(pem, Charsets.UTF_8)
            tmp.delete()
        }

        return CaBundleExport(path = target.absolutePath, certificateCount = certs.size)
    }
}
