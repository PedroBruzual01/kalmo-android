package app.finanzas.ui

import app.finanzas.data.movement
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import app.finanzas.ui.movements.daySpent
import org.junit.Assert.assertEquals
import org.junit.Test

class DaySpentTest {
    @Test
    fun onlyExpensesThatStillCount() {
        val ms = listOf(
            movement(amountCents = 680),
            movement(amountCents = 3000, status = Status.PENDING), // pendiente: el dinero ya salió
            movement(amountCents = 1000, status = Status.DISCARDED),
            movement(amountCents = 20000, kind = Kind.TRANSFER),
            movement(amountCents = 5000, kind = Kind.INCOME),
        )
        assertEquals(3680L, daySpent(ms))
        assertEquals(0L, daySpent(emptyList()))
    }
}

class DaySpentWithRefundsTest {
    @Test
    fun sharedPurchaseCountsOnlyYourShare() {
        val lidl = movement(amountCents = 2741).copy(id = 16)
        val coffee = movement(amountCents = 250).copy(id = 20)
        val refunds = listOf(
            movement(amountCents = 913, kind = Kind.REFUND).copy(id = 17, refundOfId = 16),
            movement(amountCents = 913, kind = Kind.REFUND).copy(id = 18, refundOfId = 16),
        )
        // Las devoluciones pueden llegar otro día: el total del día del gasto se calcula con todos los movimientos.
        assertEquals(915L + 250L, daySpent(listOf(lidl, coffee), all = listOf(lidl, coffee) + refunds))
        assertEquals(915L + 250L, daySpent(listOf(lidl, coffee) + refunds))
    }
}
