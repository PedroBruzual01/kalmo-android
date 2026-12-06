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
