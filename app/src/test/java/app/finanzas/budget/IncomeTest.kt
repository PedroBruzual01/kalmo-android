package app.finanzas.budget

import app.finanzas.data.AppDatabase
import app.finanzas.data.MovementRepository
import app.finanzas.data.movement
import app.finanzas.data.testDb
import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class IncomeTest {
    private lateinit var db: AppDatabase
    @Before fun setUp() = kotlinx.coroutines.runBlocking { db = testDb(); db.accounts().insertAll(app.finanzas.data.Seed.accounts()) }
    @After fun tearDown() { db.close() }

    @Test
    fun salaryIsRevolutIncomeNearTheApproximateAmount() {
        assertTrue(looksLikeSalary(Account.REVOLUT, Direction.IN, 195000, 200000))
        assertFalse(looksLikeSalary(Account.SABADELL, Direction.IN, 195000, 200000))
        assertFalse(looksLikeSalary(Account.REVOLUT, Direction.IN, 1500, 200000))
        assertFalse(looksLikeSalary(Account.REVOLUT, Direction.OUT, 195000, 200000))
        assertFalse(looksLikeSalary(Account.REVOLUT, Direction.IN, 195000, 0))
    }

    @Test
    fun aggregateSeparatesSalaryExtrasExpensesAndRefunds() {
        val ms = listOf(
            movement(amountCents = 200000, kind = Kind.INCOME).copy(incomeType = IncomeType.SALARY),
            movement(amountCents = 5000, kind = Kind.INCOME).copy(incomeType = IncomeType.EXTRA_USED),
            movement(amountCents = 8000, kind = Kind.INCOME).copy(incomeType = IncomeType.EXTRA_SAVED),
            movement(amountCents = 6000, kind = Kind.EXPENSE),
            movement(amountCents = 2500, kind = Kind.EXPENSE, status = Status.PENDING),
            movement(amountCents = 1500, kind = Kind.REFUND),
            movement(amountCents = 30000, kind = Kind.TRANSFER),
            movement(amountCents = 9999, kind = Kind.EXPENSE, status = Status.DISCARDED),
        )
        val cycle = CycleRange(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 26))
        val input = aggregate(ms, fixedCents = 0, piggyCents = 0, savingsCents = 0, today = LocalDate.of(2026, 12, 4), cycle = cycle)
        assertEquals(200000, input.salaryCents)
        assertEquals(5000, input.extrasUsedCents)
        assertEquals(8500, input.expensesCents)
        assertEquals(1500, input.refundsCents)
    }

    @Test
    fun refundWithCategorySubtractsFromThatCategory() {
        val ms = listOf(
            movement(amountCents = 6000, kind = Kind.EXPENSE, categoryId = 2),
            movement(amountCents = 4500, kind = Kind.REFUND, categoryId = 2),
            movement(amountCents = 1000, kind = Kind.EXPENSE, categoryId = 3),
            movement(amountCents = 3000, kind = Kind.REFUND, categoryId = 3),
        )
        assertEquals(mapOf(2L to 1500L, 3L to 0L), spentByCategory(ms))
    }

    @Test
    fun classifyIncomeChoices() = runTest {
        val repo = MovementRepository(db)
        fun income() = movement(amountCents = 1500, kind = Kind.INCOME, status = Status.PENDING)
        val a = db.movements().insertIgnore(income())
        val b = db.movements().insertIgnore(income())
        val c = db.movements().insertIgnore(income())
        val d = db.movements().insertIgnore(income())
        repo.classifyIncome(a, IncomeChoice.EXTRA_TO_SAVINGS, null)
        repo.classifyIncome(b, IncomeChoice.EXTRA_USE_THIS_MONTH, null)
        repo.classifyIncome(c, IncomeChoice.REFUND, 7)
        repo.classifyIncome(d, IncomeChoice.IGNORE, null)
        assertEquals(IncomeType.EXTRA_SAVED, db.movements().get(a)!!.incomeType)
        assertEquals(IncomeType.EXTRA_USED, db.movements().get(b)!!.incomeType)
        assertEquals(Kind.REFUND, db.movements().get(c)!!.kind)
        assertEquals(7L, db.movements().get(c)!!.categoryId)
        assertEquals(Status.DISCARDED, db.movements().get(d)!!.status)
        assertTrue(listOf(a, b, c).all { db.movements().get(it)!!.status == Status.CONFIRMED })
    }

    @Test
    fun autoClassifyMarksSalaryAndRecordsCycleStart() = runTest {
        val id = db.movements().insertIgnore(
            movement(amountCents = 195000, kind = Kind.INCOME, status = Status.PENDING, at = java.time.Instant.parse("2026-11-28T09:00:00Z")).copy(account = Account.REVOLUT),
        )
        val handled = IncomeClassifier(db) { 200000 }.autoClassify(db.movements().get(id)!!)
        assertTrue(handled)
        assertEquals(IncomeType.SALARY, db.movements().get(id)!!.incomeType)
        assertEquals(1, db.salaries().all().size)
    }
}

@RunWith(RobolectricTestRunner::class)
class IncomeSecondSalaryTest {
    @Test
    fun salaryLikeIncomeOutsideTheSalaryWindowIsAsked() = runTest {
        val db = testDb(); db.accounts().insertAll(app.finanzas.data.Seed.accounts())
        val id = db.movements().insertIgnore(
            movement(amountCents = 195000, kind = Kind.INCOME, status = Status.PENDING, at = java.time.Instant.parse("2026-12-19T10:00:00Z")).copy(account = Account.REVOLUT),
        )
        assertFalse(IncomeClassifier(db) { 200000 }.autoClassify(db.movements().get(id)!!))
        db.close()
    }

    @Test
    fun secondSalaryLikeIncomeInSameCycleIsAsked() = runTest {
        val db = testDb(); db.accounts().insertAll(app.finanzas.data.Seed.accounts())
        db.salaries().upsert(app.finanzas.data.SalaryEntity(LocalDate.of(2026, 11, 28), 195000))
        val id = db.movements().insertIgnore(
            movement(amountCents = 195000, kind = Kind.INCOME, status = Status.PENDING, at = java.time.Instant.parse("2026-11-30T10:00:00Z")).copy(account = Account.REVOLUT),
        )
        assertFalse(IncomeClassifier(db) { 200000 }.autoClassify(db.movements().get(id)!!))
        db.close()
    }
}
