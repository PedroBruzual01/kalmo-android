package app.finanzas.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class PinTest {
    @Test
    fun onlySixDigitsAreValid() {
        assertTrue(Pin.isValid("123456"))
        assertFalse(Pin.isValid("12345"))
        assertFalse(Pin.isValid("1234567"))
        assertFalse(Pin.isValid("12a456"))
        assertFalse(Pin.isValid("12 456"))
    }

    @Test
    fun verifiesCorrectAndRejectsWrong() {
        val stored = Pin.hash("482913")
        assertTrue(Pin.verify("482913", stored))
        assertFalse(Pin.verify("482914", stored))
        assertFalse(Pin.verify("482913", "basura"))
    }

    @Test
    fun sameHashTwiceDiffersBecauseOfSalt() = assertNotEquals(Pin.hash("482913"), Pin.hash("482913"))

    @Test
    fun lockoutAfterFiveFailures() {
        val t = Instant.parse("2026-12-04T10:00:00Z")
        assertEquals(Duration.ZERO, lockoutRemaining(4, t, t))
        assertEquals(Duration.ofSeconds(30), lockoutRemaining(5, t, t))
        assertEquals(Duration.ofSeconds(10), lockoutRemaining(5, t, t.plusSeconds(20)))
        assertEquals(Duration.ZERO, lockoutRemaining(5, t, t.plusSeconds(31)))
    }

    @Test
    fun relockAfterSixtySecondsInBackground() {
        val t = Instant.parse("2026-12-04T10:00:00Z")
        assertFalse(shouldRelock(t, t.plusSeconds(59)))
        assertTrue(shouldRelock(t, t.plusSeconds(60)))
        assertTrue(shouldRelock(null, t))
    }
}

class RestoreLockTest {
    private val t = Instant.parse("2026-12-04T10:00:00Z")
    @Test fun rotationKeepsUnlocked() = assertFalse(restoreLocked(false, t, t.plusSeconds(1)))
    @Test fun processKilledInBackgroundLocks() = assertTrue(restoreLocked(false, t, t.plusSeconds(600)))
    @Test fun lockedStaysLocked() = assertTrue(restoreLocked(true, t, t.plusSeconds(1)))
    @Test fun noTimestampLocks() = assertTrue(restoreLocked(false, null, t))
}
