package app.finanzas.data

import app.finanzas.budget.IncomeChoice
import app.finanzas.domain.Account
import app.finanzas.domain.IncomeCategory
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.Status
import app.finanzas.ui.components.iconFor
import app.finanzas.ui.movements.editedMovement
import app.finanzas.ui.movements.groupByCategory
import app.finanzas.ui.movements.movementTitle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneId

/** Tipos de ingreso, y la nómina marcada a mano: abre el mes igual que la reconocida sola, y se deshace. */
@RunWith(RobolectricTestRunner::class)
class IncomeCategoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: MovementRepository
    private val payday = LocalDate.of(2026, 11, 27)
    private fun at(d: LocalDate) = d.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant()

    @Before fun setUp() = runTest { db = testDb(); Seed.populate(db); repo = MovementRepository(db) }
    @After fun tearDown() { db.close() }

    private suspend fun received(d: LocalDate = payday, cents: Long = 150000, status: Status = Status.PENDING) =
        db.movements().insertIgnore(movement(amountCents = cents, at = at(d), key = "k$d$cents", kind = Kind.INCOME, status = status, merchant = null).copy(account = Account.REVOLUT))
    private suspend fun get(id: Long) = db.movements().get(id)!!
    private suspend fun salaryRows() = db.salaries().all().map { it.date to it.amountCents }
    private suspend fun edit(id: Long, c: IncomeCategory?, use: Boolean = false) =
        get(id).let { repo.saveEdit(editedMovement(it, Kind.INCOME, it.amountCents, "", null, null, use, incomeCategory = c)) }

    @Test
    fun markingAnIncomeAsSalaryOpensTheMonthAndChangingItUndoesIt() = runTest {
        val id = received()
        edit(id, IncomeCategory.SALARY)
        assertEquals(IncomeType.SALARY, get(id).incomeType)
        assertEquals(listOf(payday to 150000L), salaryRows())
        edit(id, IncomeCategory.SALE, use = true)
        assertEquals(IncomeType.EXTRA_USED, get(id).incomeType)
        assertEquals(IncomeCategory.SALE, get(id).shownIncome)
        assertEquals(emptyList<Any>(), salaryRows())
    }

    @Test
    fun aSalaryOutsidePaydayCountsButDoesNotOpenAMonth() = runTest {
        val id = received(LocalDate.of(2026, 12, 15))
        edit(id, IncomeCategory.SALARY)
        assertEquals(IncomeType.SALARY, get(id).incomeType)
        assertEquals(emptyList<Any>(), salaryRows())
    }

    @Test
    fun movingTheDateMovesTheMonth() = runTest {
        val id = received()
        edit(id, IncomeCategory.SALARY)
        repo.saveEdit(get(id).copy(occurredAt = at(payday.plusDays(1))))
        assertEquals(listOf(payday.plusDays(1) to 150000L), salaryRows())
    }

    @Test
    fun discardingRestoringOrTurningASalaryIntoATransferKeepsTheMonthInStep() = runTest {
        val id = received()
        repo.classifyIncome(id, IncomeChoice.EXTRA_TO_SAVINGS, null, IncomeCategory.SALARY)
        assertEquals(1, salaryRows().size)
        repo.discard(id)
        assertEquals(0, salaryRows().size)
        repo.restore(id, Status.CONFIRMED)
        assertEquals(1, salaryRows().size)
        repo.saveTransfer(get(id), Account.SABADELL, Account.REVOLUT)
        assertEquals(0, salaryRows().size)
        assertNull(get(id).shownIncome)
    }

    @Test
    fun removingOneOfTwoSalariesOfTheSameDayKeepsTheOther() = runTest {
        val a = received(); val b = received(cents = 140000)
        edit(a, IncomeCategory.SALARY); edit(b, IncomeCategory.SALARY)
        edit(b, null)
        assertEquals(listOf(payday to 150000L), salaryRows())
    }

    @Test
    fun reviewAndManualEntryKeepTheKind() = runTest {
        val id = received()
        repo.classifyIncome(id, IncomeChoice.EXTRA_TO_SAVINGS, null, IncomeCategory.GIFT)
        assertEquals(IncomeCategory.GIFT to IncomeType.EXTRA_SAVED, get(id).shownIncome to get(id).incomeType)
        repo.addManual("", 150000, Method.CARD, null, Kind.INCOME, at(payday), Account.REVOLUT, IncomeCategory.SALARY)
        val m = db.movements().all().first { it.id != id }
        assertEquals("Nómina", m.merchant)
        assertEquals(IncomeType.SALARY, m.incomeType)
        assertEquals(listOf(payday to 150000L), salaryRows())
        repo.addManual("Venta bici", 5000, Method.CARD, null, Kind.EXPENSE, at(payday), Account.REVOLUT, IncomeCategory.SALE)
        assertNull(db.movements().all().first { it.merchant == "Venta bici" }.incomeType)
    }

    @Test
    fun aSalaryRecognisedByTheAppIsShownAsSuch() {
        val m = movement(kind = Kind.INCOME, merchant = null).copy(incomeType = IncomeType.SALARY)
        assertEquals("Nómina", movementTitle(m))
        assertEquals(IncomeCategory.SALARY, m.shownIncome)
        assertEquals("Sin concepto", movementTitle(movement(merchant = null)))
        // Editarla sin tocar el tipo la deja igual; pasarla a gasto le quita el tipo.
        assertEquals(IncomeType.SALARY, editedMovement(m, Kind.INCOME, 1, "", null, null, false).incomeType)
        assertNull(editedMovement(m.copy(incomeCategory = IncomeCategory.SALE), Kind.EXPENSE, 1, "", null, null, false).incomeCategory)
    }

    @Test
    fun incomesAreGroupedByKind() {
        fun inc(c: IncomeCategory?, cents: Long) = movement(amountCents = cents, kind = Kind.INCOME).copy(incomeCategory = c)
        val groups = groupByCategory(listOf(inc(null, 1), inc(IncomeCategory.SALE, 20), inc(IncomeCategory.SALE, 30), movement(amountCents = 5)), emptyMap())
        assertEquals(listOf("Sin categoría" to 5L, "Venta" to 50L, "Ingresos" to 1L), groups.map { it.title to it.totalCents })
    }

    @Test
    fun everyKindHasItsOwnIcon() {
        val icons = IncomeCategory.entries.filter { it != IncomeCategory.OTHER }.map { iconFor(it.iconKey) }
        icons.forEach { assertNotEquals(iconFor(null).name, it.name) }
        assertEquals(icons.size, icons.map { it.name }.toSet().size)
    }
}
