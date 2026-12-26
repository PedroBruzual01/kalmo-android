package app.finanzas.data

import app.finanzas.budget.accountBalances
import app.finanzas.budget.dueCharges
import app.finanzas.domain.Account
import app.finanzas.domain.Kind
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class RestoreTest {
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
    private suspend fun discarded() = db.movements().observeDiscarded().first()

    @Test
    fun aCapturedExpenseGoesBackToReview() = runTest {
        val id = db.movements().insertIgnore(movement(amountCents = 25000, key = "k").copy(source = Source.BANK))
        repo.discard(id)
        assertEquals(listOf(id), discarded().map { it.id })
        repo.restore(id)
        assertEquals(Status.PENDING, db.movements().get(id)!!.status)
        assertEquals(0, discarded().size)
    }

    @Test
    fun aManualOneAndUndoComeBackAsTheyWere() = runTest {
        val manual = db.movements().insertIgnore(movement(amountCents = 500))
        repo.discard(manual); repo.restore(manual)
        assertEquals(Status.CONFIRMED, db.movements().get(manual)!!.status)
        val captured = db.movements().insertIgnore(movement(key = "k").copy(source = Source.REVOLUT))
        repo.discard(captured); repo.restore(captured, Status.CONFIRMED)
        assertEquals(Status.CONFIRMED, db.movements().get(captured)!!.status)
    }

    @Test
    fun aTransferComesBackWithBothSides() = runTest {
        repo.addTransfer(25000, Account.REVOLUT, Account.SABADELL, t0.plusSeconds(60))
        val id = db.movements().all().first().id
        repo.discard(id)
        assertEquals(mapOf(Account.REVOLUT to 100000L, Account.SABADELL to 20000L), balances())
        repo.restore(id)
        assertEquals(mapOf(Account.REVOLUT to 75000L, Account.SABADELL to 45000L), balances())
    }

    @Test
    fun aSkippedChargeIsAskedAgain() = runTest {
        val today = LocalDate.of(2026, 12, 20)
        db.periodics().upsert(PeriodicEntity(1, "Cochera", 15000, 3, today))
        suspend fun asked() = dueCharges(emptyList(), emptyList(), db.periodics().all(), db.movements().linkedCharges(), today, ZoneOffset.UTC)
        repo.skipCharge(asked().single(), ZoneOffset.UTC)
        assertEquals(0, asked().size)
        repo.restore(discarded().single().id)
        assertEquals(1, asked().size)
        assertEquals(0, db.movements().all().size)
    }

    @Test
    fun theMadeUpSideOfAnUndoneTransferIsNotOffered() = runTest {
        repo.addTransfer(25000, Account.REVOLUT, Account.SABADELL, t0.plusSeconds(60))
        val out = db.movements().all().first { it.account == Account.REVOLUT }
        repo.saveEdit(out.copy(kind = Kind.EXPENSE, transferPairId = null))
        assertEquals(0, discarded().size)
    }

    @Test
    fun changingTheAccountMovesTheMoneyAndTheDateMovesBothSidesOfATransfer() = runTest {
        val id = db.movements().insertIgnore(movement(amountCents = 1000, at = t0.plusSeconds(60)).copy(account = Account.REVOLUT))
        repo.saveEdit(db.movements().get(id)!!.copy(account = Account.SABADELL))
        assertEquals(mapOf(Account.REVOLUT to 100000L, Account.SABADELL to 19000L), balances())
        repo.discard(id)

        repo.addTransfer(25000, Account.REVOLUT, Account.SABADELL, t0.plusSeconds(60))
        val out = db.movements().all().first { it.kind == Kind.TRANSFER && it.account == Account.REVOLUT }
        val before = t0.minusSeconds(86400)
        repo.saveTransfer(out.copy(occurredAt = before), Account.REVOLUT, Account.SABADELL)
        assertEquals(listOf(before, before), db.movements().all().filter { it.kind == Kind.TRANSFER }.map { it.occurredAt })
    }
}
