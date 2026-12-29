package app.finanzas.budget

import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.movement
import app.finanzas.domain.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FixedTest {
    private val gym = FixedExpenseEntity(id = 1, name = "Gimnasio", amountCents = 3990, dayOfMonth = 5, matchKeyword = "gimnasio", categoryId = null)
    private val claude = FixedExpenseEntity(id = 2, name = "Claude Pro", amountCents = 2178, dayOfMonth = 12, matchKeyword = "claude", categoryId = null)
    private val cycle = CycleRange(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 26))

    @Test
    fun matchesByKeywordAndAmountWithinTenPercent() {
        assertTrue(matchesFixed(gym, "GIMNASIO XYZ", 3990))
        assertTrue(matchesFixed(gym, "Gimnàsio Centro", 4300))
        assertFalse(matchesFixed(gym, "GIMNASIO XYZ", 6000))
        assertFalse(matchesFixed(gym, "Mercadona", 3990))
        assertFalse(matchesFixed(gym, null, 3990))
    }

    @Test
    fun dueDateFallsInsideTheCycle() {
        assertEquals(LocalDate.of(2026, 12, 12), dueDate(claude, cycle))
        assertEquals(LocalDate.of(2026, 11, 30), dueDate(gym.copy(dayOfMonth = 30), cycle))
    }

    @Test
    fun detectedChargeIsPaid() {
        val charge = movement(amountCents = 2178, kind = Kind.EXPENSE).copy(fixedId = 2)
        assertEquals(FixedStatus.PAID, fixedStatus(claude, cycle, listOf(charge), LocalDate.of(2026, 12, 4)))
    }

    @Test
    fun aFixedExpenseCountsOnceInEachPeriodWheneverTheSalaryArrives() {
        val utc = java.time.ZoneOffset.UTC
        fun paid(d: LocalDate) = movement(amountCents = 3990, at = d.atTime(9, 0).toInstant(utc)).copy(fixedId = 1)
        fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
        // La nómina llega un mes el 27, otro el 29, otro el 2 y otro se adelanta al 24.
        val starts = listOf(d(2026, 11, 27), d(2026, 12, 29), d(2027, 2, 2), d(2027, 2, 24), d(2027, 3, 27))
        val cycles = starts.zipWithNext { a, b -> CycleRange(a, b.minusDays(1)) }
        for (day in listOf(1, 5, 24, 26, 27, 28)) {
            val charges = (0L..5L).map { paid(d(2026, 11, day).plusMonths(it)) }
            assertEquals("día $day", listOf(1, 1, 1, 1), cycles.map { c -> charges.count { it.budgetDate(utc) in c } })
        }
        // Lo que no es fijo cuenta el día que se pagó.
        assertEquals(d(2026, 12, 27), paid(d(2026, 12, 27)).copy(fixedId = null).budgetDate(utc))
    }

    @Test
    fun undetectedChargeIsPendingBeforeItsDayAndPaidAfter() {
        assertEquals(FixedStatus.PENDING, fixedStatus(claude, cycle, emptyList(), LocalDate.of(2026, 12, 4)))
        assertEquals(FixedStatus.PAID, fixedStatus(claude, cycle, emptyList(), LocalDate.of(2026, 12, 12)))
    }

    @Test
    fun fixedChargesDoNotCountAsVariableSpending() {
        val ms = listOf(
            movement(amountCents = 3990, kind = Kind.EXPENSE).copy(fixedId = 1),
            movement(amountCents = 1000, kind = Kind.EXPENSE),
        )
        val input = aggregate(ms, 0, 0, 0, LocalDate.of(2026, 12, 4), cycle)
        assertEquals(1000, input.expensesCents)
        assertEquals(emptyMap<Long?, Long>(), spentByCategory(ms.take(1)))
    }
}
