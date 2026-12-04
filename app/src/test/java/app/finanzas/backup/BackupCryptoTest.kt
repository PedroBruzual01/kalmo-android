package app.finanzas.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BackupCryptoTest {
    private val data = "{\"movements\":[1,2,3]}".toByteArray()

    @Test
    fun roundTrip() = assertArrayEquals(data, BackupCrypto.decrypt(BackupCrypto.encrypt(data, "correcta".toCharArray()), "correcta".toCharArray()))

    @Test(expected = WrongPasswordException::class)
    fun wrongPasswordFails() {
        BackupCrypto.decrypt(BackupCrypto.encrypt(data, "correcta".toCharArray()), "otra".toCharArray())
    }

    @Test(expected = WrongPasswordException::class)
    fun tamperedByteFails() {
        val blob = BackupCrypto.encrypt(data, "correcta".toCharArray())
        blob[blob.size - 5] = (blob[blob.size - 5].toInt() xor 1).toByte()
        BackupCrypto.decrypt(blob, "correcta".toCharArray())
    }

    @Test(expected = WrongPasswordException::class)
    fun notABackupFails() {
        BackupCrypto.decrypt("hola".toByteArray(), "x".toCharArray())
    }

    @Test
    fun ciphertextDoesNotContainPlaintext() {
        val blob = String(BackupCrypto.encrypt(data, "correcta".toCharArray()), Charsets.ISO_8859_1)
        assertFalse(blob.contains("movements"))
    }
}
