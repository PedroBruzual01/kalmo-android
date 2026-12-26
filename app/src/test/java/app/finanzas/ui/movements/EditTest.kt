package app.finanzas.ui.movements

import app.finanzas.data.movement
import app.finanzas.domain.Direction
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

class EditTest {
    @Test
    fun savingATransferUnchangedKeepsItATransfer() {
        val incoming = movement(amountCents = 30000, kind = Kind.TRANSFER).copy(direction = Direction.IN, transferPairId = 7)
        val saved = editedMovement(incoming, Kind.TRANSFER, 30000, "Traspaso", "nota", null, useThisMonth = false)
        assertEquals(Kind.TRANSFER, saved.kind)
        assertEquals(Direction.IN, saved.direction)
        assertEquals(7L, saved.transferPairId)
        assertEquals("nota", saved.note)
    }

    @Test
    fun turningATransferIntoAnExpenseUnpairsIt() {
        val t = movement(amountCents = 30000, kind = Kind.TRANSFER).copy(transferPairId = 7)
        val saved = editedMovement(t, Kind.EXPENSE, 30000, "Alquiler", null, 3, useThisMonth = false)
        assertEquals(Kind.EXPENSE, saved.kind)
        assertEquals(Direction.OUT, saved.direction)
        assertEquals(null, saved.transferPairId)
        assertEquals(3L, saved.categoryId)
    }

    @Test
    fun expenseToIncomeGoesToSavingsUnlessUsedThisMonth() {
        val e = movement(amountCents = 1500, kind = Kind.EXPENSE, categoryId = 2)
        val saved = editedMovement(e, Kind.INCOME, 1500, "Venta", null, 2, useThisMonth = false)
        assertEquals(Direction.IN, saved.direction)
        assertEquals(IncomeType.EXTRA_SAVED, saved.incomeType)
        assertEquals(null, saved.categoryId)
        assertEquals(IncomeType.EXTRA_USED, editedMovement(e, Kind.INCOME, 1500, "Venta", null, null, useThisMonth = true).incomeType)
    }

    @Test
    fun salaryStaysSalary() {
        val s = movement(amountCents = 195000, kind = Kind.INCOME).copy(incomeType = IncomeType.SALARY)
        assertEquals(IncomeType.SALARY, editedMovement(s, Kind.INCOME, 195000, "Nómina", null, null, useThisMonth = false).incomeType)
    }

    @Test
    fun anotherDateKeepsTheTimeAndIsNeverInTheFuture() {
        val utc = java.time.ZoneOffset.UTC
        val original = java.time.Instant.parse("2026-12-04T21:30:00Z")
        val now = java.time.Instant.parse("2026-12-10T09:00:00Z")
        fun moved(d: Int) = movedTo(original, java.time.LocalDate.of(2026, 12, d), now, utc)
        assertEquals(java.time.Instant.parse("2026-12-02T21:30:00Z"), moved(2))
        assertEquals(original, moved(4))
        assertEquals(now, moved(10))
    }

    @Test
    fun debtsNeedANameAnAmountAndCannotExceedTheExpense() {
        fun ok(vararg d: DebtDraft) = debtsOf(3000, 7, d.toList())
        assertEquals(listOf(app.finanzas.data.DebtEntity(4, "Ana", 1000, 7)), ok(DebtDraft(4, " Ana ", "10")))
        assertEquals(0, ok()!!.size)
        assertEquals(null, ok(DebtDraft(person = "Ana")))
        assertEquals(null, ok(DebtDraft(amount = "10")))
        assertEquals(null, ok(DebtDraft(person = "Ana", amount = "20"), DebtDraft(person = "Luis", amount = "10,01")))
    }

    @Test
    fun splittingEvenlyKeepsNamesAndAddsUp() {
        val three = splitEvenly(10000, 3, listOf(DebtDraft(4, "Ana", "1")))
        assertEquals(listOf(DebtDraft(4, "Ana", "33,34"), DebtDraft(0, "", "33,33")), three)
        assertEquals(1, splitEvenly(10000, 2, three).size)
        // El mismo nombre dos veces es una sola deuda.
        assertEquals(listOf(app.finanzas.data.DebtEntity(4, "Ana", 6667, 7)), debtsOf(10000, 7, three.map { it.copy(person = if (it.id == 0L) "ana " else "Ana") }))
    }
}
