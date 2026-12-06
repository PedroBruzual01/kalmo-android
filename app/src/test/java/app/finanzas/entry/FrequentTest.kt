package app.finanzas.entry

import app.finanzas.data.movement
import app.finanzas.domain.Kind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class FrequentTest {
    private val now = Instant.parse("2026-12-04T20:00:00Z")

    @Test
    fun topMerchantsOfLast30DaysWithTheirUsualAmount() {
        val ms = listOf(
            movement(amountCents = 180, merchant = "Café", at = Instant.parse("2026-12-01T08:00:00Z")),
            movement(amountCents = 180, merchant = "café", at = Instant.parse("2026-12-02T08:00:00Z")),
            movement(amountCents = 200, merchant = "Café", at = Instant.parse("2026-12-03T08:00:00Z")),
            movement(amountCents = 4000, merchant = "Repsol", at = Instant.parse("2026-12-02T18:00:00Z")),
            movement(amountCents = 990, merchant = "Viejo", at = Instant.parse("2026-10-01T08:00:00Z")),
            movement(amountCents = 1500, merchant = "Nómina", kind = Kind.INCOME, at = Instant.parse("2026-12-01T08:00:00Z")),
        )
        assertEquals(listOf("Café 1,80", "Repsol 40"), frequentEntries(ms, now).map { it.label })
        assertEquals(listOf(180L, 4000L), frequentEntries(ms, now).map { it.amountCents })
    }
}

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
