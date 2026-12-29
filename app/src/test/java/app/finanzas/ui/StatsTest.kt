package app.finanzas.ui

import app.finanzas.budget.CycleRange
import app.finanzas.budget.refundsLikeTheirExpense
import app.finanzas.data.CategoryEntity
import app.finanzas.data.PiggyBankEntity
import app.finanzas.data.movement
import app.finanzas.domain.Kind
import app.finanzas.ui.stats.biggestGrowth
import app.finanzas.ui.stats.byCategory
import app.finanzas.ui.stats.pastCycles
import app.finanzas.ui.stats.rolloverPiggies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class StatsTest {
    private val cats = listOf(CategoryEntity(1, "Supermercado", "ShoppingCart", 0), CategoryEntity(2, "Comer fuera", "Restaurant", 1))

    @Test
    fun byCategorySortsDescendingAndExcludesTransfers() {
        val ms = listOf(
            movement(amountCents = 16400, categoryId = 2),
            movement(amountCents = 21000, categoryId = 1),
            movement(amountCents = 30000, kind = Kind.TRANSFER),
            movement(amountCents = 500, categoryId = null),
            movement(amountCents = 1000, kind = Kind.REFUND, categoryId = 2),
        )
        assertEquals(
            listOf("Supermercado" to 21000L, "Comer fuera" to 15400L, "Sin categoría" to 500L),
            byCategory(ms, cats),
        )
    }

    @Test
    fun byCategoryIncludesFixedInstallmentsAndPeriodicCharges() {
        val ms = listOf(
            movement(amountCents = 1000, categoryId = 1),
            movement(amountCents = 3000, categoryId = 1).copy(fixedId = 1),
            movement(amountCents = 4000, categoryId = 2).copy(installmentId = 1),
            movement(amountCents = 25000, categoryId = 2).copy(periodicId = 1),
        )
        assertEquals(listOf("Comer fuera" to 29000L, "Supermercado" to 4000L), byCategory(ms, cats))
    }

    @Test
    fun aLinkedRefundLowersTheCategoryOfItsExpense() {
        val trip = movement(amountCents = 22500, categoryId = 1).copy(id = 5, installmentId = 1)
        val paid = movement(amountCents = 15000, kind = Kind.REFUND, categoryId = 2).copy(id = 6, refundOfId = 5, installmentId = 1)
        assertEquals(listOf("Supermercado" to 7500L), byCategory(listOf(trip, paid).refundsLikeTheirExpense(), cats))
        // Aunque el gasto sea de otro periodo; y si está repartido o ya no existe, la devolución se queda en su categoría.
        assertEquals(1L, listOf(paid).refundsLikeTheirExpense(listOf(trip)).single().categoryId)
        assertEquals(2L, listOf(paid).refundsLikeTheirExpense(emptyList()).single().categoryId)
        assertEquals(2L, listOf(paid).refundsLikeTheirExpense(listOf(trip.copy(split = mapOf(2L to 100L)))).single().categoryId)
    }

    @Test
    fun biggestGrowthOverItsAverage() {
        val current = mapOf("Comer fuera" to 16520L, "Supermercado" to 21000L)
        val history = listOf(mapOf("Comer fuera" to 14000L, "Supermercado" to 21000L), mapOf("Comer fuera" to 14000L, "Supermercado" to 21500L))
        assertEquals("Comer fuera" to 18, biggestGrowth(current, history))
        assertNull(biggestGrowth(mapOf("Supermercado" to 21000L), history))
        assertNull(biggestGrowth(current, emptyList()))
    }

    @Test
    fun pastCyclesAreContiguousAndGoBackwards() {
        val cycles = pastCycles(LocalDate.of(2026, 12, 4), listOf(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 10, 29)), 3)
        assertEquals(
            listOf(
                CycleRange(LocalDate.of(2026, 9, 27), LocalDate.of(2026, 10, 28)),
                CycleRange(LocalDate.of(2026, 10, 29), LocalDate.of(2026, 11, 27)),
                CycleRange(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 26)),
            ),
            cycles,
        )
    }

    @Test
    fun piggyBanksAddTheirMonthlyAmountPerNewCycleUpToTarget() {
        val seguro = PiggyBankEntity(1, "Seguro", targetCents = 30000, monthlyCents = 5000, savedCents = 15000, dueMonth = 3)
        assertEquals(20000L, rolloverPiggies(listOf(seguro), 1).single().savedCents)
        assertEquals(30000L, rolloverPiggies(listOf(seguro), 5).single().savedCents)
        assertEquals(15000L, rolloverPiggies(listOf(seguro), 0).single().savedCents)
    }
}

class CyclesElapsedTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    @Test fun firstRunCreditsNothing() = assertEquals(0, app.finanzas.ui.stats.cyclesElapsed(null, d(2026, 12, 26)))
    @Test fun sameCycleWhenSalaryMovesStartFrom27To29() = assertEquals(0, app.finanzas.ui.stats.cyclesElapsed(d(2026, 12, 26), d(2026, 12, 26)))
    @Test fun nextCycle() = assertEquals(1, app.finanzas.ui.stats.cyclesElapsed(d(2026, 12, 26), d(2027, 1, 26)))
    @Test fun phoneOffForThreeMonths() = assertEquals(3, app.finanzas.ui.stats.cyclesElapsed(d(2026, 12, 26), d(2027, 3, 26)))
    @Test fun neverNegative() = assertEquals(0, app.finanzas.ui.stats.cyclesElapsed(d(2027, 1, 26), d(2026, 12, 26)))
}
