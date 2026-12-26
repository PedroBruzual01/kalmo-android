package app.finanzas.data

import app.finanzas.budget.accountBalances
import app.finanzas.capture.CapturePipeline
import app.finanzas.capture.Notifier
import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import app.finanzas.ui.movements.withoutTransferArrivals
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

/** Traspasos entre cuentas propias cuando solo avisa un banco, o ninguno. */
@RunWith(RobolectricTestRunner::class)
class TransferTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: MovementRepository
    private val t0 = Instant.parse("2026-12-20T10:00:00Z")

    @Before fun setUp() = runTest {
        db = testDb(); Seed.populate(db); repo = MovementRepository(db)
        db.accounts().updateBalanceIfNewer(Account.REVOLUT, 100000, t0)
        db.accounts().updateBalanceIfNewer(Account.SABADELL, 20000, t0)
    }
    @After fun tearDown() { db.close() }

    private suspend fun balances() = accountBalances(db.accounts().all(), db.movements().all()).associate { it.key to it.cents }
    private suspend fun live() = db.movements().all().filter { it.status != Status.DISCARDED }

    private suspend fun captured(cents: Long, account: String, out: Boolean, at: Instant = t0.plusSeconds(60)) = db.movements().insertIgnore(
        movement(amountCents = cents, at = at, key = "k$account$at", kind = if (out) Kind.EXPENSE else Kind.INCOME, status = Status.PENDING, merchant = "Mi Nombre")
            .copy(source = Source.BANK, account = account),
    )

    private suspend fun notice(account: String, dir: Direction, cents: Long, at: Instant) {
        val silent = object : Notifier {
            override suspend fun paymentCaptured(m: MovementEntity) {}
            override suspend fun incomeCaptured(m: MovementEntity) {}
            override fun cancel(movementId: Long) {}
        }
        CapturePipeline(db, silent, { _, _, _, p, k -> ParsedEvent(Source.BANK, account, dir, cents, "Yo", Method.TRANSFER, false, p, k) })
            .onNotification("x", "t", "t", at, "n$account$at|1")
    }

    @Test
    fun manualTransferMovesMoneyWithoutChangingTheTotal() = runTest {
        repo.addTransfer(25000, Account.REVOLUT, Account.SABADELL, t0.plusSeconds(60))
        assertEquals(mapOf(Account.REVOLUT to 75000L, Account.SABADELL to 45000L), balances())
        val (out, inc) = live().sortedBy { it.direction }
        assertEquals(listOf(Kind.TRANSFER, Kind.TRANSFER), listOf(out.kind, inc.kind))
        assertEquals(inc.id, out.transferPairId)
        assertEquals(out.id, inc.transferPairId)
        assertEquals("Revolut → Sabadell", out.merchant)
        // En la lista sale una sola fila.
        assertEquals(listOf(out.id), live().withoutTransferArrivals().map { it.id })
    }

    @Test
    fun capturedExpenseBecomesATransferToTheOtherAccount() = runTest {
        val id = captured(25000, Account.REVOLUT, out = true)
        repo.saveTransfer(db.movements().get(id)!!, Account.REVOLUT, Account.SABADELL)
        assertEquals(mapOf(Account.REVOLUT to 75000L, Account.SABADELL to 45000L), balances())
        assertEquals(Status.CONFIRMED, db.movements().get(id)!!.status)
        assertNull(db.movements().get(id)!!.categoryId)
    }

    @Test
    fun capturedIncomeBecomesATransferFromTheOtherAccount() = runTest {
        val id = captured(3000, Account.REVOLUT, out = false)
        repo.saveTransfer(db.movements().get(id)!!, Account.SABADELL, Account.REVOLUT)
        assertEquals(mapOf(Account.REVOLUT to 103000L, Account.SABADELL to 17000L), balances())
    }

    @Test
    fun editingATransferUpdatesBothSidesInsteadOfAddingMore() = runTest {
        repo.addTransfer(25000, Account.REVOLUT, Account.SABADELL, t0.plusSeconds(60))
        val out = live().first { it.direction == Direction.OUT }
        repo.saveTransfer(out.copy(amountCents = 10000), Account.REVOLUT, Account.CASH)
        assertEquals(2, live().size)
        assertEquals(mapOf(Account.REVOLUT to 90000L, Account.SABADELL to 20000L), balances())
        assertEquals(setOf(Account.REVOLUT, Account.CASH), live().map { it.account }.toSet())
    }

    @Test
    fun deletingATransferRemovesBothSides() = runTest {
        repo.addTransfer(25000, Account.REVOLUT, Account.SABADELL, t0.plusSeconds(60))
        repo.discard(live().first().id)
        assertEquals(0, live().size)
    }

    @Test
    fun turningATransferBackIntoAnExpenseRemovesTheMadeUpArrival() = runTest {
        val id = captured(25000, Account.REVOLUT, out = true)
        repo.saveTransfer(db.movements().get(id)!!, Account.REVOLUT, Account.SABADELL)
        repo.saveEdit(db.movements().get(id)!!.copy(kind = Kind.EXPENSE, transferPairId = null))
        assertEquals(listOf(id), live().map { it.id })
        assertEquals(20000L, balances()[Account.SABADELL])
    }

    @Test
    fun manualTransferUsesTheExpenseAlreadyCaptured() = runTest {
        val id = captured(25000, Account.REVOLUT, out = true)
        repo.addTransfer(25000, Account.REVOLUT, Account.SABADELL, t0.plusSeconds(7200))
        assertEquals(2, live().size)
        assertEquals(Kind.TRANSFER, db.movements().get(id)!!.kind)
    }

    @Test
    fun aBankNoticeThatArrivesLaterIsNotCountedTwice() = runTest {
        repo.addTransfer(25000, Account.REVOLUT, Account.SABADELL, t0.plusSeconds(60))
        notice(Account.SABADELL, Direction.IN, 25000, t0.plusSeconds(3600))
        notice(Account.REVOLUT, Direction.OUT, 25000, t0.plusSeconds(3700))
        assertEquals(2, live().size)
        assertEquals(mapOf(Account.REVOLUT to 75000L, Account.SABADELL to 45000L), balances())
        // Otro pago igual después ya es otro movimiento.
        notice(Account.REVOLUT, Direction.OUT, 25000, t0.plusSeconds(9000))
        assertEquals(3, live().size)
    }
}
