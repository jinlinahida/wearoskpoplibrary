package com.kpoplibrary.si

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SiKeyStoreCryptoTest {
    @Test
    fun encryptDecryptRoundTrip() {
        val encrypted = SiKeyStoreCrypto.encrypt("secret-key")
        assertFalse(encrypted.contains("secret-key"))
        assertEquals("secret-key", SiKeyStoreCrypto.decrypt(encrypted))
    }

    @Test
    fun historyUsesItsOwnKeystoreKeyAndPreservesWhitespace() {
        val text = " 问题\n回答 🎵 "
        val history = SiKeyStoreCrypto.history.encrypt(text)
        assertFalse(history.contains(text))
        assertEquals(text, SiKeyStoreCrypto.history.decrypt(history))
        assertThrows(SiSecureStorageException::class.java) { SiKeyStoreCrypto.decrypt(history) }
        val apiKey = SiKeyStoreCrypto.encrypt("secret-key")
        assertThrows(Exception::class.java) { SiKeyStoreCrypto.history.decrypt(apiKey) }
    }

    @Test
    fun tamperedCiphertextIsRejected() {
        val encrypted = SiKeyStoreCrypto.encrypt("secret-key")
        val parts = encrypted.removePrefix("enc:v1:").split(':')
        val bytes = Base64.getDecoder().decode(parts[1])
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 1).toByte()
        val tampered = "enc:v1:${parts[0]}:${Base64.getEncoder().encodeToString(bytes)}"
        assertThrows(SiSecureStorageException::class.java) { SiKeyStoreCrypto.decrypt(tampered) }
    }

    @Test
    fun plaintextValueIsRejected() {
        assertThrows(SiSecureStorageException::class.java) { SiKeyStoreCrypto.decrypt("plaintext") }
    }
}
