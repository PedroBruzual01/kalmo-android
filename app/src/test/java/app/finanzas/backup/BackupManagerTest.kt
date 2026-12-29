package app.finanzas.backup

import app.finanzas.data.AppDatabase
import app.finanzas.data.CategoryLimitEntity
import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.MerchantRuleEntity
import app.finanzas.data.PiggyBankEntity
import app.finanzas.data.SalaryEntity
import app.finanzas.data.Seed
import app.finanzas.data.movement
import app.finanzas.data.testDb
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class BackupManagerTest {
    private lateinit var db: AppDatabase
    @Before fun setUp() { db = testDb() }
    @After fun tearDown() { db.close() }

    @Test
    fun exportThenImportRestoresEverything() = runTest {
        Seed.populate(db)
        db.movements().insertIgnore(movement(amountCents = 250, key = "k1", categoryId = 2).copy(split = mapOf(3L to 100L)))
        db.movements().insertIgnore(movement(amountCents = 195000, kind = Kind.INCOME).copy(incomeType = IncomeType.SALARY, note = "nómina \"con comillas\""))
        db.movements().insertIgnore(movement(kind = Kind.INCOME, key = "k2").copy(incomeCategory = app.finanzas.domain.IncomeCategory.SALE))
        db.merchantRules().upsert(MerchantRuleEntity("starbucks", 2))
        db.fixedExpenses().upsert(FixedExpenseEntity(name = "Gimnasio", amountCents = 3990, dayOfMonth = 5, matchKeyword = "gimnasio", categoryId = null))
        db.piggyBanks().upsert(PiggyBankEntity(name = "Seguro", targetCents = 30000, monthlyCents = 5000, savedCents = 15000, dueMonth = 3))
        db.limits().upsert(CategoryLimitEntity(2, 20000))
        db.salaries().upsert(SalaryEntity(LocalDate.of(2026, 11, 28), 195000))

        val manager = BackupManager(db)
        val before = snapshot()
        val json = manager.exportJson()
        db.movements().clear(); db.categories().clear(); db.merchantRules().clear(); db.fixedExpenses().clear()
        db.piggyBanks().clear(); db.limits().clear(); db.salaries().clear()
        manager.importJson(json)
        assertEquals(before, snapshot())
    }

    private suspend fun snapshot() = listOf(
        db.movements().all().sortedBy { it.id }, db.categories().all().sortedBy { it.id }, db.merchantRules().all(),
        db.fixedExpenses().all(), db.piggyBanks().all(), db.limits().all(), db.salaries().all(),
    )
}
