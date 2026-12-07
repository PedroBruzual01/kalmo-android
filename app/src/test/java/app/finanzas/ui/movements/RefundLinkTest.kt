package app.finanzas.ui.movements

import app.finanzas.data.movement
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Compra pagada entre tres: 27,41 € y dos Bizums de 9,13 € enlazados como devolución. */
class RefundLinkTest {
    private val lidl = movement(amountCents = 2741, categoryId = 1).copy(id = 16)

    @Test
    fun linkedRefundsLeaveYourShare() {
        val refunds = listOf(
            movement(amountCents = 913, kind = Kind.REFUND).copy(id = 17, refundOfId = 16),
            movement(amountCents = 913, kind = Kind.REFUND).copy(id = 18, refundOfId = 16),
            movement(amountCents = 500, kind = Kind.REFUND).copy(id = 19, refundOfId = 16, status = Status.DISCARDED),
            movement(amountCents = 700, kind = Kind.REFUND).copy(id = 20, refundOfId = 99),
        )
        assertEquals(915L, yourShare(lidl, listOf(lidl) + refunds))
    }

    @Test
    fun noLinkedRefundsMeansNoShare() = assertNull(yourShare(lidl, listOf(lidl)))

    @Test
    fun refundTakesTheLinkedExpenseAndOnlyRefundsKeepIt() {
        val bizum = movement(amountCents = 913, kind = Kind.INCOME)
        val saved = editedMovement(bizum, Kind.REFUND, 913, "Ana", null, 1, useThisMonth = false, refundOfId = 16)
        assertEquals(16L, saved.refundOfId)
        assertEquals(1L, saved.categoryId)
        assertNull(editedMovement(saved, Kind.INCOME, 913, "Ana", null, null, useThisMonth = false, refundOfId = 16).refundOfId)
    }
}
