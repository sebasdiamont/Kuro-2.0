package com.example.data.vault

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Base64
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class VaultKeyHeader(
    val version: Int = 1,
    val saltB64: String,
    val iterations: Int = 120_000,
    val wrappedIvB64: String,
    val wrappedDekB64: String
)

/**
 * Cryptographic core for Kuro Private Vault:
 * - Key derivation: PBKDF2WithHmacSHA256 (120,000 iterations, random 16-byte salt) -> 256-bit wrapping key.
 * - Envelope encryption: random 256-bit DEK wrapped via AES-256-GCM; password changes re-wrap DEK atomically without re-encrypting media.
 * - File streaming encryption: 64 KB chunks, each encrypted with AES-256-GCM using a unique 12-byte IV and chunk-index AAD to prevent reordering/truncation.
 * - Zero plaintext password storage and zero recovery backdoors.
 */
object PrivateVaultCrypto {

    private const val MAGIC = 0x4B564C31 // "KVL1"
    private const val CHUNK_SIZE = 64 * 1024
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val DEFAULT_ITERATIONS = 120_000
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val secureRandom = SecureRandom()

    fun createVaultHeader(password: CharArray): Pair<VaultKeyHeader, SecretKey> {
        val salt = ByteArray(16).apply { secureRandom.nextBytes(this) }
        val dekBytes = ByteArray(32).apply { secureRandom.nextBytes(this) }
        val wrappingKey = deriveKey(password, salt, DEFAULT_ITERATIONS)
        val (iv, wrappedCipher) = encryptSingleBlock(dekBytes, wrappingKey)
        val dekKey = SecretKeySpec(dekBytes, "AES")
        dekBytes.fill(0)
        val encoder = Base64.getEncoder()
        val header = VaultKeyHeader(
            version = 1,
            saltB64 = encoder.encodeToString(salt),
            iterations = DEFAULT_ITERATIONS,
            wrappedIvB64 = encoder.encodeToString(iv),
            wrappedDekB64 = encoder.encodeToString(wrappedCipher)
        )
        return header to dekKey
    }

    @Throws(GeneralSecurityException::class)
    fun unlockDek(password: CharArray, header: VaultKeyHeader): SecretKey {
        val decoder = Base64.getDecoder()
        val salt = decoder.decode(header.saltB64)
        val iv = decoder.decode(header.wrappedIvB64)
        val wrapped = decoder.decode(header.wrappedDekB64)
        val wrappingKey = deriveKey(password, salt, header.iterations)
        val dekBytes = decryptSingleBlock(iv, wrapped, wrappingKey)
        val key = SecretKeySpec(dekBytes, "AES")
        dekBytes.fill(0)
        return key
    }

    @Throws(GeneralSecurityException::class)
    fun rewrapWithNewPassword(
        currentPassword: CharArray,
        newPassword: CharArray,
        currentHeader: VaultKeyHeader
    ): VaultKeyHeader {
        val dek = unlockDek(currentPassword, currentHeader)
        val dekRaw = dek.encoded
        val nextSalt = ByteArray(16).apply { secureRandom.nextBytes(this) }
        val nextWrapping = deriveKey(newPassword, nextSalt, DEFAULT_ITERATIONS)
        val (iv, wrappedCipher) = encryptSingleBlock(dekRaw, nextWrapping)
        dekRaw.fill(0)
        val encoder = Base64.getEncoder()
        return VaultKeyHeader(
            version = 1,
            saltB64 = encoder.encodeToString(nextSalt),
            iterations = DEFAULT_ITERATIONS,
            wrappedIvB64 = encoder.encodeToString(iv),
            wrappedDekB64 = encoder.encodeToString(wrappedCipher)
        )
    }

    fun encodeHeaderJson(header: VaultKeyHeader): String = json.encodeToString(header)

    fun decodeHeaderJson(raw: String): VaultKeyHeader = json.decodeFromString(raw)

    fun encryptBytes(plain: ByteArray, key: SecretKey): ByteArray {
        val (iv, cipherText) = encryptSingleBlock(plain, key)
        return ByteBuffer.allocate(4 + iv.size + cipherText.size)
            .putInt(iv.size)
            .put(iv)
            .put(cipherText)
            .array()
    }

    @Throws(GeneralSecurityException::class, IOException::class)
    fun decryptBytes(blob: ByteArray, key: SecretKey): ByteArray {
        if (blob.size < 4 + IV_BYTES + 16) throw IOException("Datos cifrados inválidos o truncados.")
        val buf = ByteBuffer.wrap(blob)
        val ivLen = buf.int
        if (ivLen != IV_BYTES) throw IOException("Longitud de IV inesperada.")
        val iv = ByteArray(ivLen)
        buf.get(iv)
        val cipherText = ByteArray(buf.remaining())
        buf.get(cipherText)
        return decryptSingleBlock(iv, cipherText, key)
    }

    @Throws(IOException::class, GeneralSecurityException::class)
    fun encryptStreamToFile(input: InputStream, destFile: File, key: SecretKey): Long {
        var totalPlain = 0L
        DataOutputStream(FileOutputStream(destFile).buffered(128 * 1024)).use { dos ->
            dos.writeInt(MAGIC)
            val plainBuf = ByteArray(CHUNK_SIZE)
            val iv = ByteArray(IV_BYTES)
            val aadBytes = ByteArray(8)
            val aadBuffer = ByteBuffer.wrap(aadBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            var chunkIndex = 0L
            while (true) {
                val read = readFullyChunk(input, plainBuf)
                if (read <= 0) break
                totalPlain += read
                secureRandom.nextBytes(iv)
                aadBuffer.clear()
                aadBuffer.putLong(chunkIndex)
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
                cipher.updateAAD(aadBytes)
                val encrypted = cipher.doFinal(plainBuf, 0, read)
                dos.write(iv)
                dos.writeInt(encrypted.size)
                dos.write(encrypted)
                chunkIndex++
            }
            dos.writeInt(-1) // EOF sentinel verified on decrypt
            dos.flush()
        }
        return totalPlain
    }

    @Throws(IOException::class, GeneralSecurityException::class)
    fun decryptFileToStream(encFile: File, output: OutputStream, key: SecretKey) {
        DataInputStream(FileInputStream(encFile).buffered(128 * 1024)).use { dis ->
            val magic = dis.readInt()
            if (magic != MAGIC) throw IOException("Cabecera criptográfica de baúl no válida.")
            var chunkIndex = 0L
            val iv = ByteArray(IV_BYTES)
            val aadBytes = ByteArray(8)
            val aadBuffer = ByteBuffer.wrap(aadBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            while (true) {
                val firstRead = readUpTo(dis, iv, 4)
                if (firstRead < 4) throw IOException("Archivo cifrado truncado.")
                val maybeSentinel = ByteBuffer.wrap(iv, 0, 4).int
                if (maybeSentinel == -1) break
                dis.readFully(iv, 4, IV_BYTES - 4)
                val cipherLen = dis.readInt()
                if (cipherLen <= 16 || cipherLen > CHUNK_SIZE + 64) {
                    throw IOException("Tamaño de bloque cifrado inválido.")
                }
                val cipherBytes = ByteArray(cipherLen)
                dis.readFully(cipherBytes)
                aadBuffer.clear()
                aadBuffer.putLong(chunkIndex)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
                cipher.updateAAD(aadBytes)
                val plain = cipher.doFinal(cipherBytes)
                output.write(plain)
                chunkIndex++
            }
            output.flush()
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKey {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        val raw = factory.generateSecret(spec).encoded
        spec.clearPassword()
        val key = SecretKeySpec(raw, "AES")
        raw.fill(0)
        return key
    }

    private fun encryptSingleBlock(plain: ByteArray, key: SecretKey): Pair<ByteArray, ByteArray> {
        val iv = ByteArray(IV_BYTES).apply { secureRandom.nextBytes(this) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        return iv to cipher.doFinal(plain)
    }

    private fun decryptSingleBlock(iv: ByteArray, cipherText: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(cipherText)
    }

    private fun readUpTo(input: InputStream, buf: ByteArray, length: Int): Int {
        var total = 0
        while (total < length) {
            val n = input.read(buf, total, length - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun readFullyChunk(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = input.read(buf, total, buf.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun longToBytes(v: Long): ByteArray = ByteBuffer.allocate(8).putLong(v).array()
}
