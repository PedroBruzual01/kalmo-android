package app.finanzas.budget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class BudgetTest {
    private val cycle = CycleRange(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 26))
    private val today = LocalDate.of(2026, 12, 4)

    private fun input(
        salary: Long = 136000, extras: Long = 0, fixed: Long = 0, piggy: Long = 0, savings: Long = 0,
        expenses: Long = 0, refunds: Long = 0,
    ) = BudgetInput(salary, extras, fixed, piggy, savings, expenses, refunds, today, cycle)

    @Test
    fun mockupNumbers() {
        val s = summarize(input(expenses = 71800))
        assertEquals(64200, s.remainingCents)
        assertEquals(23, s.daysLeft)
        assertEquals(2791, s.perDayCents)
        assertEquals(71800, s.spentCents)
        assertEquals(136000, s.availableCents)
    }

    @Test
    fun availableSubtractsFixedPiggyAndSavings() {
        val s = summarize(input(salary = 200000, extras = 5000, fixed = 13168, piggy = 5000, savings = 30000))
        assertEquals(156832, s.availableCents)
    }

    @Test
    fun overspentShowsNegativeAndZeroPerDay() {
        val s = summarize(input(expenses = 140000))
        assertEquals(-4000, s.remainingCents)
        assertEquals(0, s.perDayCents)
        assertEquals(1f, s.progress)
    }

    @Test
    fun refundsBiggerThanSpendClampToZero() {
        val s = summarize(input(expenses = 1000, refunds = 3000))
        assertEquals(0, s.spentCents)
        assertEquals(0f, s.progress)
    }

    @Test
    fun lastDayOfCycleCountsOneDay() {
        val s = summarize(input(expenses = 0).copy(today = cycle.endInclusive))
        assertEquals(1, s.daysLeft)
        assertEquals(136000, s.perDayCents)
    }

    @Test
    fun noIncomeYetMeansZeroAvailableNotNegativeProgress() {
        val s = summarize(input(salary = 0, expenses = 500))
        assertEquals(-500, s.remainingCents)
        assertEquals(1f, s.progress)
    }
}
