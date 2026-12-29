package com.example

import com.example.data.vault.PrivateVaultCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import kotlin.random.Random

class PrivateVaultCryptoTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun createAndUnlockHeader_succeedsWithRightPassword_andRejectsWrongOrEmptyPassword() {
        val password = "Kuro!Vault#2026".toCharArray()
        val (header, dek) = PrivateVaultCrypto.createVaultHeader(password)

        val headerJson = PrivateVaultCrypto.encodeHeaderJson(header)
        val decodedHeader = PrivateVaultCrypto.decodeHeaderJson(headerJson)
        val unlockedDek = PrivateVaultCrypto.unlockDek("Kuro!Vault#2026".toCharArray(), decodedHeader)
        assertArrayEquals(dek.encoded, unlockedDek.encoded)

        val invalidPasswords = listOf("", "admin", "1234", "kuro", "Kuro!Vault#2025")
        for (wrong in invalidPasswords) {
            try {
                PrivateVaultCrypto.unlockDek(wrong.toCharArray(), decodedHeader)
                fail("Expected GeneralSecurityException for invalid password '$wrong'")
            } catch (_: GeneralSecurityException) {
                // Expected: zero default/backdoor passwords allowed
            }
        }
    }

    @Test
    fun encryptAndDecryptBytes_roundTripAndTamperRejection() {
        val (_, dek) = PrivateVaultCrypto.createVaultHeader("secret-pass-99".toCharArray())
        val plain = "Contenido privado cifrado con AES-256-GCM".toByteArray(Charsets.UTF_8)

        val cipher = PrivateVaultCrypto.encryptBytes(plain, dek)
        val recovered = PrivateVaultCrypto.decryptBytes(cipher, dek)
        assertArrayEquals(plain, recovered)

        // Flip a bit in ciphertext and ensure GCM authentication rejects it
        val tampered = cipher.copyOf()
        tampered[tampered.lastIndex] = (tampered.last().toInt() xor 0x01).toByte()
        try {
            PrivateVaultCrypto.decryptBytes(tampered, dek)
            fail("Expected AEAD authentication failure on tampered ciphertext")
        } catch (_: GeneralSecurityException) {
            // Expected
        }
    }

    @Test
    fun encryptAndDecryptStream_multiChunkPayloadAndTamperDetection() {
        val (_, dek) = PrivateVaultCrypto.createVaultHeader("chunk-test-password".toCharArray())
        // 150 KB (> 2 x 64 KB chunks)
        val originalBytes = ByteArray(150 * 1024)
        Random(42).nextBytes(originalBytes)

        val encFile: File = tempFolder.newFile("vault_media.enc")
        val writtenPlainLen = PrivateVaultCrypto.encryptStreamToFile(
            input = ByteArrayInputStream(originalBytes),
            destFile = encFile,
            key = dek
        )
        assertEquals(originalBytes.size.toLong(), writtenPlainLen)

        val out = ByteArrayOutputStream()
        PrivateVaultCrypto.decryptFileToStream(encFile, out, dek)
        assertArrayEquals(originalBytes, out.toByteArray())

        // Corrupt a byte inside the encrypted chunk payload -> must fail GCM verification
        val bytes = encFile.readBytes()
        val mid = bytes.size / 2
        bytes[mid] = (bytes[mid].toInt() xor 0x5A).toByte()
        encFile.writeBytes(bytes)
        try {
            PrivateVaultCrypto.decryptFileToStream(encFile, ByteArrayOutputStream(), dek)
            fail("Expected corruption failure on tampered encrypted file")
        } catch (_: GeneralSecurityException) {
            // Expected
        } catch (_: IOException) {
            // Also valid if framing bytes were hit
        }
    }

    @Test
    fun rewrapWithNewPassword_invalidatesOldPasswordAndPreservesExistingFiles() {
        val oldPass = "OldPassword123!".toCharArray()
        val newPass = "NewPassword456!".toCharArray()
        val (headerV1, dekV1) = PrivateVaultCrypto.createVaultHeader(oldPass)

        val payload = "Documento secreto del baúl antes del cambio de clave".toByteArray(Charsets.UTF_8)
        val encFile = tempFolder.newFile("existing_secret.enc")
        PrivateVaultCrypto.encryptStreamToFile(ByteArrayInputStream(payload), encFile, dekV1)

        val headerV2 = PrivateVaultCrypto.rewrapWithNewPassword(
            currentPassword = "OldPassword123!".toCharArray(),
            newPassword = newPass,
            currentHeader = headerV1
        )
        assertNotEquals(headerV1.saltB64, headerV2.saltB64)

        try {
            PrivateVaultCrypto.unlockDek("OldPassword123!".toCharArray(), headerV2)
            fail("Old password must not unlock re-wrapped header")
        } catch (_: GeneralSecurityException) {
            // Expected
        }

        val dekV2 = PrivateVaultCrypto.unlockDek("NewPassword456!".toCharArray(), headerV2)
        val decrypted = ByteArrayOutputStream()
        PrivateVaultCrypto.decryptFileToStream(encFile, decrypted, dekV2)
        assertArrayEquals(payload, decrypted.toByteArray())
    }
}
