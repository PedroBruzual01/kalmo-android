package app.finanzas.ui.movements

import app.finanzas.data.movement
import app.finanzas.domain.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryGroupsTest {
    private val names = mapOf(1L to "Supermercado", 2L to "Ocio")

    @Test
    fun groupsByCategoryBiggestFirstWithIncomeAndTransfersLast() {
        val ms = listOf(
            movement(amountCents = 2741, categoryId = 1, merchant = "Lidl"),
            movement(amountCents = 913, kind = Kind.REFUND, categoryId = 1, merchant = "Bizum Ana"),
            movement(amountCents = 1200, categoryId = 2, merchant = "Cine"),
            movement(amountCents = 300, categoryId = 2, merchant = "Bar"),
            movement(amountCents = 500, categoryId = null, merchant = "Algo"),
            movement(amountCents = 5000, kind = Kind.INCOME, merchant = "Venta"),
            movement(amountCents = 20000, kind = Kind.TRANSFER, merchant = "Traspaso"),
        )
        val groups = groupByCategory(ms, names)
        assertEquals(listOf("Supermercado", "Ocio", "Sin categoría", "Ingresos", "Traspasos"), groups.map { it.title })
        // Supermercado: 27,41 − 9,13 devueltos = 18,28 €
        assertEquals(listOf(1828L, 1500L, 500L, 5000L, 20000L), groups.map { it.totalCents })
        assertEquals(listOf("Lidl", "Bizum Ana"), groups[0].movements.map { it.merchant })
    }
}
