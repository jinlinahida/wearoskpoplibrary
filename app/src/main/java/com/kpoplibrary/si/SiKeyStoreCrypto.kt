package com.kpoplibrary.si

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SiKeyStoreCrypto {
    private const val KEYSTORE = "AndroidKeyStore"
    private val apiKeys = SiTextCipher { getOrCreateKey("wearfinder_si_secure_v1") }
    internal val history = SiTextCipher { getOrCreateKey("wearfinder_si_history_v1") }

    fun encrypt(plainText: String): String {
        val value = plainText.trim()
        if (value.isEmpty()) throw SiSecureStorageException("API Key 不能为空")
        return try {
            apiKeys.encrypt(value)
        } catch (error: Throwable) {
            throw SiSecureStorageException("无法加密 API Key", error)
        }
    }

    fun decrypt(storedValue: String): String {
        return try {
            apiKeys.decrypt(storedValue)
        } catch (error: SiSecureStorageException) {
            throw error
        } catch (error: Throwable) {
            throw SiSecureStorageException("无法解密 API Key", error)
        }
    }

    @Synchronized
    private fun getOrCreateKey(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val generator = KeyGenerator.getInstance("AES", KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}

/** API Key 和历史沿用同一密文格式，但使用不同的 Android Keystore 密钥。 */
internal class SiTextCipher(private val key: () -> SecretKey) {
    fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = Base64.getEncoder().encodeToString(cipher.iv)
        val encrypted = Base64.getEncoder().encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)))
        return "$PREFIX$iv:$encrypted"
    }

    fun decrypt(storedValue: String): String {
        if (!storedValue.startsWith(PREFIX)) throw SiSecureStorageException("密钥格式无效")
        val parts = storedValue.removePrefix(PREFIX).split(':')
        if (parts.size != 2) throw SiSecureStorageException("密钥格式无效")
        val iv = Base64.getDecoder().decode(parts[0])
        val encrypted = Base64.getDecoder().decode(parts[1])
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PREFIX = "enc:v1:"
        const val TAG_LENGTH_BITS = 128
    }
}
