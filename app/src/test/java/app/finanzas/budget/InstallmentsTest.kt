package app.finanzas.budget

import app.finanzas.data.InstallmentEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Un móvil de 599 € en 12 cuotas de 52,40 €, la primera el 5 de octubre. */
class InstallmentsTest {
    private val phone = InstallmentEntity(id = 1, name = "Móvil", totalCents = 59900, installmentCents = 5240, count = 12, firstDate = LocalDate.of(2026, 10, 5))

    @Test
    fun progressNextChargeRemainingAndInterest() {
        val p = installmentProgress(phone, LocalDate.of(2026, 12, 8))
        assertEquals(3, p.paid)
        assertEquals(LocalDate.of(2027, 1, 5), p.nextDue)
        assertEquals(9 * 5240L, p.remainingCents)
        assertEquals(2980L, p.interestCents)
        assertEquals(0.25f, p.fraction, 0.001f)
        assertFalse(p.finished)
    }

    @Test
    fun chargeDayCountsAsPaid() = assertEquals(3, installmentProgress(phone, LocalDate.of(2026, 12, 5)).paid)

    @Test
    fun beforeTheFirstChargeNothingIsPaid() {
        val p = installmentProgress(phone, LocalDate.of(2026, 9, 30))
        assertEquals(0, p.paid)
        assertEquals(LocalDate.of(2026, 10, 5), p.nextDue)
    }

    @Test
    fun afterTheLastChargeItIsFinished() {
        val p = installmentProgress(phone, LocalDate.of(2027, 9, 5))
        assertEquals(12, p.paid)
        assertNull(p.nextDue)
        assertEquals(0L, p.remainingCents)
        assertTrue(p.finished)
    }

    @Test
    fun endOfMonthChargesKeepTheirDay() {
        val i = phone.copy(firstDate = LocalDate.of(2027, 1, 31))
        assertEquals(LocalDate.of(2027, 2, 28), installmentDue(i, 2))
        assertEquals(LocalDate.of(2027, 3, 31), installmentDue(i, 3))
    }

    @Test
    fun noInterestWhenCuotasAddUpToThePrice() =
        assertEquals(0L, installmentProgress(phone.copy(totalCents = 62880), LocalDate.of(2026, 12, 8)).interestCents)

    @Test
    fun typedDates() {
        assertEquals(LocalDate.of(2027, 1, 5), parseDayMonthYear("5/1/2027"))
        assertEquals(LocalDate.of(2027, 1, 5), parseDayMonthYear("05-01-27"))
        assertNull(parseDayMonthYear("31/2/2027"))
        assertNull(parseDayMonthYear("enero"))
        assertEquals("5/1/2027", formatDayMonthYear(LocalDate.of(2027, 1, 5)))
    }

    @Test
    fun onlyChargesInsideTheCycleCountForTheBudget() {
        val cycle = CycleRange(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 27))
        assertEquals(5240L, installmentsDueIn(listOf(phone), cycle))
        assertEquals(0L, installmentsDueIn(listOf(phone.copy(firstDate = LocalDate.of(2027, 1, 5))), cycle))
        assertEquals(0L, installmentsDueIn(listOf(phone.copy(count = 1, firstDate = LocalDate.of(2026, 10, 5))), cycle))
    }
}
