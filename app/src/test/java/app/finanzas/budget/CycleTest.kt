package app.finanzas.budget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CycleTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test
    fun salaryOn28StartsCycle() = assertEquals(
        CycleRange(d(2026, 11, 28), d(2026, 12, 26)),
        currentCycle(d(2026, 12, 4), listOf(d(2026, 11, 28))),
    )

    @Test
    fun salaryOn30() = assertEquals(
        d(2026, 11, 30),
        currentCycle(d(2026, 12, 4), listOf(d(2026, 11, 30))).start,
    )

    @Test
    fun noSalaryFallsBackTo27() = assertEquals(
        CycleRange(d(2026, 11, 27), d(2026, 12, 26)),
        currentCycle(d(2026, 12, 4), emptyList()),
    )

    @Test
    fun salaryNotYetArrivedOn27UsesFallbackUntilItDoes() = assertEquals(
        CycleRange(d(2026, 12, 27), d(2027, 1, 26)),
        currentCycle(d(2026, 12, 27), listOf(d(2026, 11, 28))),
    )

    @Test
    fun lateSalaryReplacesFallbackStart() = assertEquals(
        CycleRange(d(2026, 12, 29), d(2027, 1, 26)),
        currentCycle(d(2026, 12, 29), listOf(d(2026, 11, 28), d(2026, 12, 29))),
    )

    @Test
    fun secondIncomeMidCycleDoesNotRestart() = assertEquals(
        d(2026, 11, 28),
        currentCycle(d(2026, 12, 10), listOf(d(2026, 11, 28), d(2026, 12, 8))).start,
    )

    @Test
    fun oldSalaryIsIgnored() = assertEquals(
        d(2026, 11, 27),
        currentCycle(d(2026, 12, 4), listOf(d(2026, 9, 28))).start,
    )

    @Test
    fun earlyMonthDayBeforeAnchor() = assertEquals(
        CycleRange(d(2026, 11, 27), d(2026, 12, 26)),
        currentCycle(d(2026, 12, 26), listOf(d(2026, 11, 27))),
    )
}

class CycleBonusTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test
    fun christmasBonusMidMonthDoesNotRestartCycle() = assertEquals(
        CycleRange(d(2026, 11, 28), d(2026, 12, 26)),
        currentCycle(d(2026, 12, 20), listOf(d(2026, 11, 28), d(2026, 12, 19))),
    )

    @Test
    fun realSalaryAfterBonusStillOpensNextCycle() = assertEquals(
        d(2026, 12, 28),
        currentCycle(d(2026, 12, 29), listOf(d(2026, 11, 28), d(2026, 12, 19), d(2026, 12, 28))).start,
    )

    @Test
    fun salaryOnFirstOfMonthStillCounts() = assertEquals(
        d(2027, 1, 1),
        currentCycle(d(2027, 1, 5), listOf(d(2026, 11, 28), d(2027, 1, 1))).start,
    )
}

class CycleNavigationTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    private val salaries = listOf(d(2026, 10, 28), d(2026, 11, 28))

    @Test
    fun previousPeriodEndsTheDayBeforeAndStartsOnItsSalary() {
        val now = currentCycle(d(2026, 12, 8), salaries)
        assertEquals(CycleRange(d(2026, 10, 28), d(2026, 11, 27)), previousCycle(now, salaries))
        // Sin nómina ese mes: desde el 27.
        assertEquals(CycleRange(d(2026, 9, 27), d(2026, 10, 27)), previousCycle(previousCycle(now, salaries), salaries))
    }

    @Test
    fun nextPeriodGoesBackToWhereWeWere() {
        val now = currentCycle(d(2026, 12, 8), salaries)
        assertEquals(now, nextCycle(previousCycle(now, salaries), salaries))
    }
}
