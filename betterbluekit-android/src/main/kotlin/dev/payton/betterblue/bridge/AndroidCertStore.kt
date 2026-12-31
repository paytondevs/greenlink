package dev.payton.betterblue.bridge

import android.content.Context
import android.os.Build
import androidx.annotation.VisibleForTesting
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
 * Caches the exported bundle on disk alongside OS fingerprint & timestamp
 * metadata (24h TTL) so cold launches skip enumerating and Base64-encoding
 * ~140 X.509 certificates on every start.
 */
object AndroidCertStore {
    private const val PEM_FILE_NAME = "bbk_android_cacerts.pem"
    private const val META_FILE_NAME = "bbk_android_cacerts.meta"
    private const val MIN_VALID_PEM_BYTES = 1_024L
    @VisibleForTesting
    const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L

    fun exportTrustedRootsPem(context: Context): CaBundleExport = exportTrustedRootsPem(
        context = context,
        nowProvider = System::currentTimeMillis,
        fingerprintProvider = { defaultOsFingerprint() },
    )

    @VisibleForTesting
    fun exportTrustedRootsPem(
        context: Context,
        nowProvider: () -> Long,
        fingerprintProvider: () -> String,
    ): CaBundleExport {
        val target = File(context.cacheDir, PEM_FILE_NAME)
        val meta = File(context.cacheDir, META_FILE_NAME)
        val fingerprint = fingerprintProvider()
        val nowMs = nowProvider()

        readValidCache(target, meta, fingerprint, nowMs)?.let { return it }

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

        val tmp = File(context.cacheDir, "$PEM_FILE_NAME.tmp")
        tmp.writeText(pem, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(pem, Charsets.UTF_8)
            tmp.delete()
        }

        runCatching {
            val metaTmp = File(context.cacheDir, "$META_FILE_NAME.tmp")
            metaTmp.writeText("$fingerprint\n${certs.size}\n$nowMs", Charsets.UTF_8)
            if (!metaTmp.renameTo(meta)) {
                meta.writeText("$fingerprint\n${certs.size}\n$nowMs", Charsets.UTF_8)
                metaTmp.delete()
            }
        }

        return CaBundleExport(path = target.absolutePath, certificateCount = certs.size)
    }

    private fun readValidCache(
        target: File,
        meta: File,
        expectedFingerprint: String,
        nowMs: Long,
    ): CaBundleExport? {
        if (!target.exists() || target.length() < MIN_VALID_PEM_BYTES || !meta.exists()) return null
        return runCatching {
            val lines = meta.readLines(Charsets.UTF_8)
            if (lines.size < 3) return null
            val savedFingerprint = lines[0]
            val certCount = lines[1].toIntOrNull() ?: return null
            val exportedAtMs = lines[2].toLongOrNull() ?: return null
            if (savedFingerprint != expectedFingerprint) return null
            if (certCount <= 0) return null
            if (nowMs - exportedAtMs < 0L || nowMs - exportedAtMs >= CACHE_TTL_MS) return null
            CaBundleExport(path = target.absolutePath, certificateCount = certCount)
        }.getOrNull()
    }

    private fun defaultOsFingerprint(): String {
        val patch = runCatching { Build.VERSION.SECURITY_PATCH }.getOrDefault("")
        return "${Build.FINGERPRINT.orEmpty()}|$patch"
    }
}
