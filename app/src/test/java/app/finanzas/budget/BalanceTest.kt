package app.finanzas.budget

import app.finanzas.data.AccountEntity
import app.finanzas.data.MovementEntity
import app.finanzas.data.Seed
import app.finanzas.data.movement
import app.finanzas.data.testDb
import app.finanzas.capture.CapturePipeline
import app.finanzas.capture.Notifier
import app.finanzas.capture.Parsers
import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

class BalanceTest {
    private val t0 = Instant.parse("2026-12-06T10:00:00Z")
    private val revolut = AccountEntity(Account.REVOLUT, "Revolut", balanceCents = 120000, balanceAt = t0)
    private val sabadell = AccountEntity(Account.SABADELL, "Sabadell", balanceCents = 50000, balanceAt = t0, sortOrder = 1)
    private val cash = AccountEntity(Account.CASH, "Efectivo", sortOrder = 2) // sin saldo: no se muestra

    private fun m(account: String?, cents: Long, kind: Kind, at: Instant, direction: Direction? = null, status: Status = Status.CONFIRMED) =
        movement(amountCents = cents, kind = kind, at = at, status = status).let { it.copy(account = account, direction = direction ?: it.direction) }

    @Test
    fun balanceIsTheAnchorPlusWhatMovedAfterIt() {
        val ms = listOf(
            m(Account.REVOLUT, 1000, Kind.EXPENSE, t0.minusSeconds(60)), // antes del saldo: ya incluido
            m(Account.REVOLUT, 680, Kind.EXPENSE, t0), // en el mismo instante: ya incluido
            m(Account.REVOLUT, 3000, Kind.EXPENSE, t0.plusSeconds(60)),
            m(Account.REVOLUT, 2000, Kind.INCOME, t0.plusSeconds(120)),
            m(Account.REVOLUT, 999, Kind.EXPENSE, t0.plusSeconds(180), status = Status.DISCARDED),
            m(Account.REVOLUT, 20000, Kind.TRANSFER, t0.plusSeconds(240), Direction.OUT),
            m(Account.SABADELL, 20000, Kind.TRANSFER, t0.plusSeconds(300), Direction.IN),
            m(null, 500, Kind.EXPENSE, t0.plusSeconds(300)), // sin cuenta: no cuenta
        )
        val b = accountBalances(listOf(revolut, sabadell, cash), ms)
        assertEquals(listOf("Revolut" to 120000L - 3000 + 2000 - 20000, "Sabadell" to 50000L + 20000), b.map { it.name to it.cents })
        assertEquals(120000L + 50000 - 3000 + 2000, b.sumOf { it.cents })
    }

    @Test
    fun noAccountWithBalanceShowsNothing() {
        assertEquals(emptyList<AccountBalance>(), accountBalances(listOf(cash), emptyList()))
    }
}

private class Silent : Notifier {
    override suspend fun paymentCaptured(m: MovementEntity) {}
    override suspend fun incomeCaptured(m: MovementEntity) {}
    override fun cancel(movementId: Long) {}
}

@RunWith(RobolectricTestRunner::class)
class BalanceFromNoticesTest {
    private val t0 = Instant.parse("2026-12-06T10:00:00Z")

    @Test
    fun aRevolutNoticeSetsTheRevolutBalanceButAnOlderOneDoesNot() = runTest {
        val db = testDb(); Seed.populate(db)
        val p = CapturePipeline(db, Silent(), Parsers::parse)
        p.onNotification(Parsers.REVOLUT, "Ballenoil", "🚌 Has gastado 30 €\nSaldo de EUR: 1.479,16 €", t0, "0|r|0|a|1|1")
        val rev = db.accounts().all().first { it.key == Account.REVOLUT }
        assertEquals(147916L, rev.balanceCents)
        assertEquals(t0, rev.balanceAt)
        // Wallet republica un aviso antiguo: su saldo (si lo tuviera) o el de Revolut más viejo no pisa el nuevo.
        p.onNotification(Parsers.REVOLUT, "Textil Marina", "🛍 Has gastado 10 €\nSaldo de EUR: 1.515,96 €", t0.minusSeconds(3600), "0|r|0|b|1|2")
        assertEquals(147916L, db.accounts().all().first { it.key == Account.REVOLUT }.balanceCents)
        // El pago del aviso ya está dentro del saldo: no se resta otra vez.
        val b = accountBalances(db.accounts().all(), db.movements().all())
        assertEquals(147916L, b.first { it.key == Account.REVOLUT }.cents)
        db.close()
    }

    @Test
    fun noticesWithoutBalanceLeaveItAlone() = runTest {
        val db = testDb(); Seed.populate(db)
        val p = CapturePipeline(db, Silent(), Parsers::parse)
        p.onNotification(Parsers.WALLET, "ZARA", "20,00 € con Sabadell Visa ••1234", t0, "0|w|1001|1|1|1")
        assertNull(db.accounts().all().first { it.key == Account.SABADELL }.balanceCents)
        db.close()
    }
}
