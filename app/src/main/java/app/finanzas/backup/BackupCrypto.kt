package app.finanzas.backup

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPasswordException : Exception("Contraseña incorrecta o copia dañada")

/**
 * Cifrado de la copia de seguridad con la contraseña del usuario (sin ella no se puede leer).
 * Formato: "FNZ1" | sal (16 B) | IV (12 B) | datos cifrados con AES-256-GCM (incluye la etiqueta de integridad).
 */
object BackupCrypto {
    private val MAGIC = "FNZ1".toByteArray()
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val ITERATIONS = 210_000

    fun encrypt(plain: ByteArray, password: CharArray): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(SALT_LEN).also(rnd::nextBytes)
        val iv = ByteArray(IV_LEN).also(rnd::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        cipher.updateAAD(MAGIC)
        val body = cipher.doFinal(plain)
        return ByteBuffer.allocate(MAGIC.size + SALT_LEN + IV_LEN + body.size).put(MAGIC).put(salt).put(iv).put(body).array()
    }

    fun decrypt(blob: ByteArray, password: CharArray): ByteArray {
        if (blob.size < MAGIC.size + SALT_LEN + IV_LEN + 16 || !blob.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw WrongPasswordException()
        val salt = blob.copyOfRange(MAGIC.size, MAGIC.size + SALT_LEN)
        val iv = blob.copyOfRange(MAGIC.size + SALT_LEN, MAGIC.size + SALT_LEN + IV_LEN)
        val body = blob.copyOfRange(MAGIC.size + SALT_LEN + IV_LEN, blob.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
            cipher.updateAAD(MAGIC)
            cipher.doFinal(body)
        } catch (_: GeneralSecurityException) {
            throw WrongPasswordException()
        }
    }

    private fun key(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
