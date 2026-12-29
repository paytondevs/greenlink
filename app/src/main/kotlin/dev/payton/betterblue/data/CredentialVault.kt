package dev.payton.betterblue.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class AccountCredentials(
    val password: String,
    val pin: String,
)

interface CredentialVault {
    fun encrypt(credentials: AccountCredentials): String?
    fun decrypt(ciphertext: String): AccountCredentials?
}

/**
 * Encrypts opt-in "Stay signed in" credentials using an app-private 256-bit
 * AES/GCM key stored in Android Keystore. Each encryption generates a fresh
 * 12-byte IV prefixed to the ciphertext.
 */
class AndroidKeystoreCredentialVault(
    private val keyAlias: String = "dev.payton.betterblue.credentials.v1",
) : CredentialVault {

    private companion object {
        const val KEYSTORE_TYPE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val IV_BYTES = 12
        val VaultJson = Json { ignoreUnknownKeys = true }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_TYPE).apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_TYPE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    override fun encrypt(credentials: AccountCredentials): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val plaintext = VaultJson.encodeToString(credentials).toByteArray(Charsets.UTF_8)
        val encrypted = cipher.doFinal(plaintext)
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        Base64.getEncoder().encodeToString(combined)
    }.getOrNull()

    override fun decrypt(ciphertext: String): AccountCredentials? = runCatching {
        val combined = Base64.getDecoder().decode(ciphertext)
        if (combined.size <= IV_BYTES) return null
        val iv = combined.copyOfRange(0, IV_BYTES)
        val body = combined.copyOfRange(IV_BYTES, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val decoded = String(cipher.doFinal(body), Charsets.UTF_8)
        VaultJson.decodeFromString<AccountCredentials>(decoded)
    }.getOrNull()
}
