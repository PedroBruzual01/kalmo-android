package app.finanzas.budget

import app.finanzas.data.PeriodicEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Cochera de 150 € cada 3 meses, cobrada el 15 de octubre. */
class PeriodicTest {
    private val garage = PeriodicEntity(id = 1, name = "Cochera", amountCents = 15000, everyMonths = 3, chargeDate = LocalDate.of(2026, 10, 15))

    @Test
    fun nextChargeMonthlyShareAndSetAside() {
        val p = periodicProgress(garage, LocalDate.of(2026, 12, 8))
        assertEquals(LocalDate.of(2027, 1, 15), p.nextDue)
        assertEquals(5000L, p.monthlyCents)
        assertEquals(10000L, p.setAsideCents) // noviembre y diciembre
    }

    @Test
    fun aFutureChargeDateWorksBackwards() {
        val p = periodicProgress(garage.copy(chargeDate = LocalDate.of(2027, 1, 15)), LocalDate.of(2026, 12, 8))
        assertEquals(LocalDate.of(2027, 1, 15), p.nextDue)
        assertEquals(10000L, p.setAsideCents)
    }

    @Test
    fun onTheChargeDayANewPeriodStarts() {
        val p = periodicProgress(garage, LocalDate.of(2027, 1, 15))
        assertEquals(LocalDate.of(2027, 4, 15), p.nextDue)
        assertEquals(5000L, p.setAsideCents)
    }

    @Test
    fun oddAmountsRoundTheMonthlyShareUp() {
        // Seguro de 401 € en dos cobros al año: 66,84 € al mes para que llegue.
        val insurance = PeriodicEntity(name = "Seguro coche", amountCents = 40100, everyMonths = 6, chargeDate = LocalDate.of(2026, 7, 1))
        val p = periodicProgress(insurance, LocalDate.of(2026, 12, 8))
        assertEquals(6684L, p.monthlyCents)
        assertEquals(LocalDate.of(2027, 1, 1), p.nextDue)
        assertEquals(40100L, p.setAsideCents) // 6 meses apartados, sin pasarse del importe
    }

    @Test
    fun endOfMonthChargeKeepsItsDay() {
        val p = periodicProgress(garage.copy(chargeDate = LocalDate.of(2026, 8, 31)), LocalDate.of(2026, 12, 8))
        assertEquals(LocalDate.of(2027, 2, 28), p.nextDue)
    }
}
