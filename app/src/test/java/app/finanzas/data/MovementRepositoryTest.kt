package app.finanzas.data

import app.finanzas.domain.Account
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class MovementRepositoryTest {
    private lateinit var db: AppDatabase
    @Before fun setUp() = runTest { db = testDb(); Seed.populate(db) }
    @After fun tearDown() { db.close() }

    private suspend fun cat(name: String) = db.categories().findByName(name)!!.id

    @Test
    fun manualExpenseIsSavedConfirmedWithItsCategory() = runTest {
        val at = Instant.parse("2026-12-04T21:00:00Z")
        val repo = MovementRepository(db)
        repo.addManual("Cena con Ana", 1500, Method.BIZUM, cat("Comer fuera"), Kind.EXPENSE, at)
        repo.addManual("Pan", 120, Method.CASH, cat("Supermercado"), Kind.EXPENSE, at)
        val ms = db.movements().all().sortedBy { it.amountCents }
        assertEquals(listOf(120L, 1500L), ms.map { it.amountCents })
        assertEquals(listOf("Pan", "Cena con Ana"), ms.map { it.merchant })
        assertEquals(listOf("Supermercado", "Comer fuera"), ms.map { db.categories().get(it.categoryId!!)!!.name })
        assertEquals(listOf(Account.CASH, null), ms.map { it.account })
        assert(ms.all { it.status == Status.CONFIRMED && it.source == Source.MANUAL && it.kind == Kind.EXPENSE })
    }

    @Test
    fun manualEntryGoesToTheChosenAccount() = runTest {
        MovementRepository(db).addManual("Bizum Ana", 2000, Method.BIZUM, cat("Otros"), Kind.EXPENSE, account = Account.SABADELL)
        assertEquals(Account.SABADELL, db.movements().all().single().account)
    }

    @Test
    fun anUnidentifiedAmountCanBeMarkedAsASentBizum() = runTest {
        val id = db.movements().insertIgnore(movement(amountCents = 2046, status = Status.PENDING, merchant = "Sin identificar").copy(source = Source.BALANCE, account = Account.REVOLUT))
        MovementRepository(db).markAsBizum(id)
        val m = db.movements().get(id)!!
        assertEquals(Method.BIZUM, m.method)
        assertEquals("Bizum enviado", m.merchant)
        assertEquals(Status.CONFIRMED, m.status)
        assertEquals(cat("Otros"), m.categoryId)
        assertEquals(Account.REVOLUT, m.account)
    }

    @Test
    fun manualIncomeGoesToSavingsWithoutCategory() = runTest {
        MovementRepository(db).addManual("Venta Wallapop", 4000, Method.BIZUM, cat("Compras"), Kind.INCOME)
        val m = db.movements().all().single()
        assertEquals(Kind.INCOME, m.kind)
        assertEquals(IncomeType.EXTRA_SAVED, m.incomeType)
        assertNull(m.categoryId)
    }

    @Test
    fun categorySuggestionUsesWhatTheUserTaughtThenKeywords() = runTest {
        assertEquals(cat("Combustible"), db.suggestCategory("Gasolina"))
        assertEquals(cat("Transporte"), db.suggestCategory("Metro"))
        assertEquals(cat("Otros"), db.suggestCategory("Textil Marina"))
        assertEquals(cat("Otros"), db.suggestCategory(""))
        // Al guardar a mano con una categoría, se aprende para ese concepto.
        MovementRepository(db).addManual("Textil Marina", 1000, Method.CARD, cat("Ropa"), Kind.EXPENSE)
        assertEquals(cat("Ropa"), db.suggestCategory("TEXTIL MARINA"))
    }
}
