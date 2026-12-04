package app.finanzas.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PIN de 6 dígitos guardado como hash con sal (nunca en claro). */
object Pin {
    private const val ITERATIONS = 120_000

    fun isValid(pin: String): Boolean = pin.length == 6 && pin.all { it in '0'..'9' }

    fun hash(pin: String): String {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val enc = Base64.getEncoder()
        return enc.encodeToString(salt) + ":" + enc.encodeToString(derive(pin, salt))
    }

    fun verify(pin: String, stored: String): Boolean {
        val parts = stored.split(":")
        if (parts.size != 2) return false
        return try {
            val dec = Base64.getDecoder()
            MessageDigest.isEqual(derive(pin, dec.decode(parts[0])), dec.decode(parts[1]))
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

private const val MAX_FAILURES = 5
private val LOCKOUT: Duration = Duration.ofSeconds(30)
private val RELOCK_AFTER: Duration = Duration.ofSeconds(60)

/** Tras 5 fallos seguidos, hay que esperar 30 s antes de volver a intentarlo. */
fun lockoutRemaining(failures: Int, lastFailureAt: Instant, now: Instant): Duration {
    if (failures < MAX_FAILURES) return Duration.ZERO
    val left = LOCKOUT.minus(Duration.between(lastFailureAt, now))
    return if (left.isNegative) Duration.ZERO else left
}

/** Al volver a la app tras 60 s o más en segundo plano, se pide el PIN otra vez. */
fun shouldRelock(backgroundedAt: Instant?, now: Instant): Boolean =
    backgroundedAt == null || Duration.between(backgroundedAt, now) >= RELOCK_AFTER

/**
 * Al recrear la pantalla: girar el móvil no pide el PIN, pero si HyperOS cerró la app en segundo plano
 * y han pasado 60 s o más, sí.
 */
fun restoreLocked(savedLocked: Boolean, savedAt: Instant?, now: Instant): Boolean =
    savedLocked || shouldRelock(savedAt, now)
