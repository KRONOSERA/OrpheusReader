package eu.kanade.tachiyomi.data.sync

import kotlinx.serialization.protobuf.ProtoBuf
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal object SyncCipher {
    const val LIMIT = 12 * 1024 * 1024
    private val magic = "OrpheusSync1".toByteArray()
    private val random = SecureRandom()
    private const val SALT = 16
    private const val NONCE = 12

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, nonce: ByteArray, name: String): Cipher {
        require(password.size in 12..256 && password.any { !it.isWhitespace() })
        val spec = PBEKeySpec(password, salt, 600_000, 256)
        val derived = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        try {
            return Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(derived, "AES"), GCMParameterSpec(128, nonce))
                updateAAD(magic)
                updateAAD(name.toByteArray())
            }
        } finally {
            derived.fill(0)
        }
    }

    fun seal(data: SyncPayload, password: CharArray, name: String): ByteArray {
        val salt = ByteArray(SALT).also(random::nextBytes)
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        val encoded = ProtoBuf.encodeToByteArray(SyncPayload.serializer(), data.validate())
        require(encoded.size <= LIMIT - magic.size - SALT - NONCE - 16)
        val encrypted = cipher(Cipher.ENCRYPT_MODE, password, salt, nonce, name).doFinal(encoded)
        return magic + salt + nonce + encrypted
    }

    fun open(bytes: ByteArray, password: CharArray, name: String): SyncPayload {
        val at = magic.size
        require(bytes.size in (at + SALT + NONCE + 16)..LIMIT)
        require(bytes.copyOfRange(0, at).contentEquals(magic))
        val salt = bytes.copyOfRange(at, at + SALT)
        val nonce = bytes.copyOfRange(at + SALT, at + SALT + NONCE)
        val offset = at + SALT + NONCE
        val decoded = cipher(Cipher.DECRYPT_MODE, password, salt, nonce, name)
            .doFinal(bytes, offset, bytes.size - offset)
        return ProtoBuf.decodeFromByteArray(SyncPayload.serializer(), decoded).validate()
    }

    fun readLimited(input: InputStream, maxBytes: Int = LIMIT): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val size = input.read(buffer)
            if (size == -1) return output.toByteArray()
            require(size > 0 && output.size() + size <= maxBytes)
            output.write(buffer, 0, size)
        }
    }
}
