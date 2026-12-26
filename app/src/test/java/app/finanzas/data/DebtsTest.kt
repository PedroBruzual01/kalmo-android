package app.finanzas.data

import app.finanzas.backup.BackupManager
import app.finanzas.budget.OpenDebt
import app.finanzas.budget.accountBalances
import app.finanzas.budget.matchDebt
import app.finanzas.budget.openDebts
import app.finanzas.capture.CapturePipeline
import app.finanzas.capture.Notifier
import app.finanzas.capture.Parsers
import app.finanzas.domain.Account
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import app.finanzas.ui.movements.yourShare
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

/** Una cena de 30 €: Ana debe 10 € y Luis 10 €. */
@RunWith(RobolectricTestRunner::class)
class DebtsTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: MovementRepository
    private val t0 = Instant.parse("2026-12-20T10:00:00Z")
    private var dinner = 0L

    @Before fun setUp() = runTest {
        db = testDb(); Seed.populate(db); repo = MovementRepository(db)
        db.accounts().updateBalanceIfNewer(Account.REVOLUT, 100000, t0)
        dinner = db.movements().insertIgnore(movement(amountCents = 3000, at = t0.plusSeconds(60), merchant = "Cena", categoryId = 2).copy(account = Account.REVOLUT))
        repo.saveDebts(dinner, listOf(DebtEntity(person = "Ana", amountCents = 1000, expenseId = dinner), DebtEntity(person = "Luis", amountCents = 1000, expenseId = dinner)))
    }
    @After fun tearDown() { db.close() }

    private suspend fun open() = openDebts(db.debts().all(), db.movements().all())
    private suspend fun debt(person: String): OpenDebt = open().first { it.debt.person == person }
    private suspend fun left() = open().associate { it.debt.person to it.leftCents }
    private suspend fun revolut() = accountBalances(db.accounts().all(), db.movements().all()).first { it.key == Account.REVOLUT }.cents
    private suspend fun share() = db.movements().all().let { all -> yourShare(all.first { it.id == dinner }, all) }

    private suspend fun ana(cents: String, at: Instant = t0.plusSeconds(3600)) = CapturePipeline(db, object : Notifier {
        override suspend fun paymentCaptured(m: MovementEntity) {}
        override suspend fun incomeCaptured(m: MovementEntity) {}
        override fun cancel(movementId: Long) {}
    }, Parsers::parse).onNotification(Parsers.REVOLUT, "Ana G.L.", "Te ha enviado $cents €", at, "0|r|0|x|1|${at.epochSecond}")

    @Test
    fun beingOwedChangesNoTotalUntilTheyPay() = runTest {
        assertEquals(mapOf("Ana" to 1000L, "Luis" to 1000L), left())
        assertEquals(97000L, revolut())
        assertNull(share())
    }

    @Test
    fun whenTheyPayItIsTakenFromTheExpenseAndTheDebtIsGone() = runTest {
        repo.payDebt(debt("Ana"), 1000, Account.REVOLUT, t0.plusSeconds(3600))
        assertEquals(mapOf("Luis" to 1000L), left())
        assertEquals(98000L, revolut())
        assertEquals(2000L, share())
        val refund = db.movements().all().first { it.kind == Kind.REFUND }
        assertEquals(listOf<Any?>("Ana", 2L, dinner, Status.CONFIRMED), listOf(refund.merchant, refund.categoryId, refund.refundOfId, refund.status))
    }

    @Test
    fun aPartialPaymentLeavesTheRestAndDeletingItBringsTheDebtBack() = runTest {
        repo.payDebt(debt("Ana"), 400, Account.CASH, t0.plusSeconds(3600))
        assertEquals(600L, debt("Ana").leftCents)
        repo.discard(db.movements().all().first { it.kind == Kind.REFUND }.id)
        assertEquals(1000L, debt("Ana").leftCents)
    }

    @Test
    fun theirTransferIsRecognisedAndSettlesTheDebtFromTheReview() = runTest {
        ana("10")
        val income = db.movements().all().first { it.kind == Kind.INCOME }
        val match = matchDebt(open(), income.merchant, income.amountCents)!!
        assertEquals("Ana", match.debt.person)
        repo.settle(income.id, match)
        assertEquals(mapOf("Luis" to 1000L), left())
        assertEquals(2000L, share())
        assertEquals(98000L, revolut())
    }

    @Test
    fun payingByHandAndTheBankNoticeCountOnceInAnyOrder() = runTest {
        repo.payDebt(debt("Ana"), 1000, Account.REVOLUT, t0.plusSeconds(3600))
        ana("10", t0.plusSeconds(4000))
        assertEquals(98000L, revolut())
        assertEquals(1, db.movements().all().count { it.id != dinner })
        // Al revés: el aviso ya estaba en el repaso y se marca pagado desde «Me deben».
        ana("10", t0.plusSeconds(9000))
        repo.payDebt(debt("Luis"), 1000, Account.REVOLUT, t0.plusSeconds(9100))
        assertEquals(99000L, revolut())
        assertEquals(emptyMap<String, Long>(), left())
        assertEquals(0, db.movements().all().count { it.status == Status.PENDING })
    }

    @Test
    fun matchesByNameFirstThenByAmountAndNeverByChance() = runTest {
        assertEquals("Luis", matchDebt(open(), "LUIS M. P.", 500)?.debt?.person)
        assertEquals("Ana", matchDebt(open(), "Áná", 1000)?.debt?.person)
        assertNull(matchDebt(open(), "Marta", 700))
        assertNull(matchDebt(open(), "Marta", 1000)) // dos personas deben eso: no se adivina
        assertNull(matchDebt(open(), null, 700))
    }

    @Test
    fun linkingARefundByHandAlsoSettlesTheDebt() = runTest {
        ana("10")
        val income = db.movements().all().first { it.kind == Kind.INCOME }
        repo.saveEdit(income.copy(kind = Kind.REFUND, refundOfId = dinner, categoryId = 2))
        assertEquals(mapOf("Luis" to 1000L), left())
        // Y si luego se cambia a ingreso normal, vuelve a deber.
        repo.saveEdit(db.movements().get(income.id)!!.copy(kind = Kind.INCOME, refundOfId = null))
        assertEquals(1000L, debt("Ana").leftCents)
    }

    @Test
    fun moneyLentIsAnExpenseFullyOwed() = runTest {
        repo.lend("Marta", 5000, Account.REVOLUT, t0.plusSeconds(100))
        assertEquals(92000L, revolut())
        val d = debt("Marta")
        assertEquals("Préstamo a Marta", d.expense.merchant)
        repo.payDebt(d, 5000, Account.REVOLUT, t0.plusSeconds(200))
        assertEquals(97000L, revolut())
        assertEquals(false, "Marta" in left())
    }

    @Test
    fun aDiscardedPurchaseIsNotOwedAndSavingAgainKeepsWhatWasPaid() = runTest {
        repo.payDebt(debt("Ana"), 400, Account.CASH, t0.plusSeconds(3600))
        // Se quita a Luis y se corrige lo de Ana.
        repo.saveDebts(dinner, listOf(debt("Ana").debt.copy(amountCents = 1200)))
        assertEquals(mapOf("Ana" to 800L), left())
        repo.discard(dinner)
        assertEquals(emptyMap<String, Long>(), left())
    }

    @Test
    fun theBackupKeepsThem() = runTest {
        repo.payDebt(debt("Ana"), 400, Account.CASH, t0.plusSeconds(3600))
        val json = BackupManager(db).exportJson()
        db.debts().clear()
        BackupManager(db).importJson(json)
        assertEquals(mapOf("Ana" to 600L, "Luis" to 1000L), left())
    }
}
