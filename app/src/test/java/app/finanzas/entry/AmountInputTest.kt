package app.finanzas.entry

import org.junit.Test

class AmountInputTest {
    @Test
    fun acceptsWhatAPersonTypesForAnAmount() {
        for (ok in listOf("", "1", "12", "12,", "12,5", "12,50", "0,99", "1250.5", "1234567")) org.junit.Assert.assertTrue(ok, isAmountInput(ok))
    }

    @Test
    fun rejectsWhatWouldBeMisread() {
        for (bad in listOf("12,567", "1,2,3", "1.234,56", "-5", "5€", "abc", "12345678")) org.junit.Assert.assertFalse(bad, isAmountInput(bad))
    }

    @Test
    fun convertsToCents() {
        org.junit.Assert.assertEquals(125050L, amountInputCents("1250.5"))
        org.junit.Assert.assertEquals(1250L, amountInputCents("12,5"))
        org.junit.Assert.assertEquals(99L, amountInputCents("0,99"))
        org.junit.Assert.assertEquals(1200L, amountInputCents("12,"))
        org.junit.Assert.assertEquals(null, amountInputCents(""))
        org.junit.Assert.assertEquals(null, amountInputCents("0"))
        org.junit.Assert.assertEquals(null, amountInputCents(","))
    }
}

class EntryDateTest {
    private val zone = java.time.ZoneId.of("Europe/Madrid")
    private val now = java.time.Instant.parse("2026-12-06T15:30:00Z") // 16:30 en Madrid

    @Test
    fun todayIsNow() = org.junit.Assert.assertEquals(now, entryInstant(java.time.LocalDate.of(2026, 12, 6), now, zone))

    @Test
    fun anotherDayKeepsTheTimeOfDay() =
        org.junit.Assert.assertEquals(java.time.Instant.parse("2026-12-04T15:30:00Z"), entryInstant(java.time.LocalDate.of(2026, 12, 4), now, zone))

    @Test
    fun theFutureIsNotAllowed() = org.junit.Assert.assertEquals(now, entryInstant(java.time.LocalDate.of(2026, 12, 9), now, zone))
}
