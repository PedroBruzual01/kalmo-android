package app.finanzas.data

import app.finanzas.budget.DueCharge
import app.finanzas.budget.accountBalances
import app.finanzas.budget.dueCharges
import app.finanzas.capture.CapturePipeline
import app.finanzas.capture.Notifier
import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Source
import app.finanzas.domain.Status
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
class ConfirmChargeTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: MovementRepository
    private val now = Instant.parse("2026-12-22T18:00:00Z")
    private val day = LocalDate.of(2026, 12, 20)
    private val dueAt = Instant.parse("2026-12-20T12:00:00Z")

    @Before fun setUp() = runTest {
        db = testDb(); Seed.populate(db); repo = MovementRepository(db)
        db.accounts().updateBalanceIfNewer(Account.SABADELL, 50000, Instant.parse("2026-12-06T12:00:00Z"))
        db.periodics().upsert(PeriodicEntity(1, "Cochera", 15000, 3, day))
    }
    @After fun tearDown() { db.close() }

    private suspend fun charge(): DueCharge? =
        dueCharges(emptyList(), emptyList(), db.periodics().all(), db.movements().linkedCharges(), LocalDate.of(2026, 12, 22), ZoneOffset.UTC).firstOrNull()
    private suspend fun live() = db.movements().all().filter { it.status != Status.DISCARDED }
    private suspend fun sabadell() = accountBalances(db.accounts().all(), db.movements().all()).first { it.key == Account.SABADELL }.cents

    private suspend fun notice(merchant: String?, cents: Long, method: Method, at: Instant) {
        val silent = object : Notifier {
            override suspend fun paymentCaptured(m: MovementEntity) {}
            override suspend fun incomeCaptured(m: MovementEntity) {}
            override fun cancel(movementId: Long) {}
        }
        CapturePipeline(db, silent, { _, _, _, p, k -> ParsedEvent(Source.BANK, Account.SABADELL, Direction.OUT, cents, merchant, method, false, p, k) })
            .onNotification("x", "t", "t", at, "n$at|1")
    }

    @Test
    fun confirmingTakesTheMoneyFromTheAccountOnItsDayAndStopsAsking() = runTest {
        repo.confirmCharge(charge()!!, Account.SABADELL, now, ZoneOffset.UTC)
        val m = live().single()
        assertEquals(35000L, sabadell())
        assertEquals("Cochera", m.merchant)
        assertEquals(dueAt, m.occurredAt)
        assertEquals(1L, m.periodicId)
        assertEquals(Status.CONFIRMED, m.status)
        assertEquals(null, charge())
    }

    @Test
    fun skippingChangesNoBalanceAndStopsAsking() = runTest {
        repo.skipCharge(charge()!!, ZoneOffset.UTC)
        assertEquals(0, live().size)
        assertEquals(50000L, sabadell())
        assertEquals(null, charge())
    }

    @Test
    fun theUnidentifiedExpenseOfTheSameAmountIsThatCharge() = runTest {
        val id = db.movements().insertIgnore(movement(amountCents = 15000, at = dueAt.plusSeconds(86400), status = Status.PENDING, merchant = "Sin identificar").copy(source = Source.BALANCE, account = Account.SABADELL))
        repo.confirmCharge(charge()!!, Account.SABADELL, now, ZoneOffset.UTC)
        val m = live().single()
        assertEquals(id, m.id)
        assertEquals("Cochera", m.merchant)
        assertEquals(1L, m.periodicId)
    }

    @Test
    fun theBankNoticeThatArrivesLaterIsNotCountedTwice() = runTest {
        repo.confirmCharge(charge()!!, Account.SABADELL, now, ZoneOffset.UTC)
        notice("RECIBO COCHERA SL", 15200, Method.TRANSFER, now.plusSeconds(3600))
        assertEquals(15200L, live().single().amountCents) // manda el importe del banco
        assertEquals(34800L, sabadell())
        // Una compra con tarjeta del mismo importe en otro sitio es otra cosa.
        notice("Casa Lola", 15200, Method.CARD, now.plusSeconds(7200))
        assertEquals(2, live().size)
    }

    @Test
    fun aCardPurchaseOfTheSameAmountIsNotTheCharge() = runTest {
        repo.confirmCharge(charge()!!, Account.SABADELL, now, ZoneOffset.UTC)
        notice("Casa Lola", 15000, Method.CARD, now.plusSeconds(3600))
        assertEquals(2, live().size)
        assertEquals(20000L, sabadell())
        assertEquals(1, live().count { it.kind == Kind.EXPENSE && it.periodicId == null })
    }
}
