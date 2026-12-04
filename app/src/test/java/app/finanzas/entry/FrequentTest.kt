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
        assertEquals(listOf("Café 1,80", "Repsol 40"), frequentEntries(ms, now))
    }
}
