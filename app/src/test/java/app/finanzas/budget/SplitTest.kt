package app.finanzas.budget

import app.finanzas.data.AppDatabase
import app.finanzas.data.Seed
import app.finanzas.data.movement
import app.finanzas.data.testDb
import app.finanzas.domain.Kind
import app.finanzas.ui.movements.categoryLabel
import app.finanzas.ui.movements.editedMovement
import app.finanzas.ui.movements.groupByCategory
import app.finanzas.ui.movements.splitOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Una compra de 40 €: 28 de supermercado (1), 12 de ropa (2). */
@RunWith(RobolectricTestRunner::class)
class SplitTest {
    private val buy = movement(amountCents = 4000, categoryId = 1).copy(id = 9, split = mapOf(2L to 1200L))
    private val names = mapOf(1L to "Supermercado", 2L to "Ropa", 3L to "Salud")

    @Test
    fun eachCategoryGetsItsPartAndTheMainOneTheRest() {
        assertEquals(mapOf<Long?, Long>(1L to 2800L, 2L to 1200L), spentByCategory(listOf(buy)))
        assertEquals(listOf(1L to 2800L, 2L to 1200L), buy.byCategory().map { it.categoryId to it.amountCents })
    }

    @Test
    fun ifTheAmountBecomesSmallerThanThePartsTheWholeGoesToTheMainCategory() =
        assertEquals(mapOf<Long?, Long>(1L to 1000L), spentByCategory(listOf(buy.copy(amountCents = 1000))))

    @Test
    fun theListByCategoryShowsItInBothAndTheTotalsAddUp() {
        val groups = groupByCategory(listOf(buy, movement(amountCents = 500, categoryId = 2)), names)
        assertEquals(listOf("Supermercado" to 2800L, "Ropa" to 1700L), groups.map { it.title to it.totalCents })
        assertEquals(9L, groups[1].movements.first().id) // al tocarla se abre la compra entera
    }

    @Test
    fun theRowNamesItsCategories() {
        assertEquals("Supermercado + Ropa", categoryLabel(buy, names))
        assertEquals("Supermercado", categoryLabel(buy.copy(split = emptyMap()), names))
        assertNull(categoryLabel(movement(), names))
    }

    @Test
    fun thePartsMustBeValidAndLeaveSomethingForTheMainCategory() {
        assertEquals(mapOf(2L to 1200L, 3L to 350L), splitOf(4000, listOf(2L to "12", 3L to "3,50")))
        assertEquals(emptyMap<Long, Long>(), splitOf(4000, emptyList()))
        assertNull(splitOf(4000, listOf(2L to "")))
        assertNull(splitOf(4000, listOf(2L to "0")))
        assertNull(splitOf(4000, listOf(2L to "40")))
    }

    @Test
    fun onlyAnExpenseKeepsItsSplit() {
        fun edited(k: Kind) = editedMovement(buy, k, 4000, "Tienda", null, 1, false, split = mapOf(2L to 1200L)).split
        assertEquals(mapOf(2L to 1200L), edited(Kind.EXPENSE))
        assertEquals(emptyMap<Long, Long>(), edited(Kind.REFUND))
        assertEquals(emptyMap<Long, Long>(), edited(Kind.TRANSFER))
    }

    @Test
    fun itIsStoredWithTheMovement() = runTest {
        val db: AppDatabase = testDb(); Seed.populate(db)
        db.movements().insertIgnore(buy); db.movements().insertIgnore(movement(amountCents = 100))
        assertEquals(listOf(mapOf(2L to 1200L), emptyMap()), db.movements().all().sortedByDescending { it.amountCents }.map { it.split })
        db.close()
    }
}
