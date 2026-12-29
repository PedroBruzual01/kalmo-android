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
import app.finanzas.domain.Source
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

private class Recorder : Notifier {
    val missing = mutableListOf<Pair<Long, String>>()
    var incomes = 0
    var payments = 0
    override suspend fun paymentCaptured(m: MovementEntity) { payments++ }
    override suspend fun incomeCaptured(m: MovementEntity) { incomes++ }
    override suspend fun unexplained(m: MovementEntity, accountName: String) { missing += m.amountCents to accountName }
    override fun cancel(movementId: Long) {}
}

/** El saldo que trae un aviso no cuadra con lo apuntado: algo se movió sin aviso (p. ej. un Bizum enviado). */
@RunWith(RobolectricTestRunner::class)
class BalanceMismatchTest {
    private val t0 = Instant.parse("2026-12-06T10:00:00Z")
    private fun revolutPay(merchant: String, spent: String, balance: String, at: Instant, id: Int) =
        Triple(merchant, "💳 Has gastado $spent €\nSaldo de EUR: $balance €", at) to "0|r|0|t$id|1|$id"

    @Test
    fun missingMoneyBecomesAPendingUnidentifiedExpenseAndAnAlert() = runTest {
        val db = testDb(); Seed.populate(db)
        val n = Recorder()
        val p = CapturePipeline(db, n, Parsers::parse)
        for ((t, key) in listOf(
            revolutPay("Bar Pepe", "2", "100,00", t0, 1),
            // Entre medias salió un Bizum de 20,46 € sin aviso: el saldo siguiente baja 22,46 €, no 2 €.
            revolutPay("Bar Pepe", "2", "77,54", t0.plusSeconds(3600), 2),
        )) p.onNotification(Parsers.REVOLUT, t.first, t.second, t.third, key)

        val unknown = db.movements().all().single { it.source == Source.BALANCE }
        assertEquals(2046L, unknown.amountCents)
        assertEquals(Kind.EXPENSE, unknown.kind)
        assertEquals(Status.PENDING, unknown.status)
        assertEquals(Account.REVOLUT, unknown.account)
        assertEquals(listOf(2046L to "Revolut"), n.missing)
        // El saldo mostrado es el del banco, sin restar dos veces.
        assertEquals(7754L, accountBalances(db.accounts().all(), db.movements().all()).single { it.key == Account.REVOLUT }.cents)
        db.close()
    }

    @Test
    fun extraMoneyBecomesAPendingIncomeToClassify() = runTest {
        val db = testDb(); Seed.populate(db)
        val n = Recorder()
        val p = CapturePipeline(db, n, Parsers::parse)
        p.onNotification(Parsers.REVOLUT, "Bar", "💳 Has gastado 2 €\nSaldo de EUR: 100,00 €", t0, "0|r|0|a|1|1")
        p.onNotification(Parsers.REVOLUT, "Bar", "💳 Has gastado 2 €\nSaldo de EUR: 113,00 €", t0.plusSeconds(60), "0|r|0|b|1|2")
        val extra = db.movements().all().single { it.source == Source.BALANCE }
        assertEquals(1500L, extra.amountCents)
        assertEquals(Kind.INCOME, extra.kind)
        assertEquals(1, n.incomes)
        db.close()
    }

    @Test
    fun aBalanceTheUserTypedIsCheckedByTheNextNotice() = runTest {
        val db = testDb(); Seed.populate(db)
        db.accounts().upsert(db.accounts().all().first { it.key == Account.REVOLUT }.copy(balanceCents = 10000, balanceAt = t0))
        val n = Recorder()
        val p = CapturePipeline(db, n, Parsers::parse)
        p.onNotification(Parsers.REVOLUT, "Bar", "💳 Has gastado 2 €\nSaldo de EUR: 98,00 €", t0.plusSeconds(60), "0|r|0|a|1|1")
        assertEquals(emptyList<Pair<Long, String>>(), n.missing)
        assertEquals(1, db.movements().all().size)
        db.close()
    }

    @Test
    fun republishedOrRepeatedNoticesNeverRaiseAMismatch() = runTest {
        val db = testDb(); Seed.populate(db)
        val n = Recorder()
        val p = CapturePipeline(db, n, Parsers::parse)
        val a = revolutPay("Bar", "2", "100,00", t0, 1)
        val b = revolutPay("Bar", "3", "97,00", t0.plusSeconds(60), 2)
        for ((t, key) in listOf(a, b, a, b, a)) p.onNotification(Parsers.REVOLUT, t.first, t.second, t.third, key)
        assertEquals(emptyList<Pair<Long, String>>(), n.missing)
        assertEquals(2, db.movements().all().size)
        db.close()
    }
}

/** Saldo en un momento cualquiera: hacia delante o hacia atrás desde el último saldo conocido. */
class BalanceAtTest {
    private val t0 = Instant.parse("2026-12-06T10:00:00Z")
    private val rev = AccountEntity(Account.REVOLUT, "Revolut", balanceCents = 10000, balanceAt = t0)
    private val sab = AccountEntity(Account.SABADELL, "Sabadell", balanceCents = 5000, balanceAt = t0)
    private fun m(account: String, cents: Long, kind: Kind, at: Instant) = movement(amountCents = cents, kind = kind, at = at).copy(account = account)

    @Test
    fun walksForwardAndBackwardFromTheKnownBalance() {
        val ms = listOf(
            m(Account.REVOLUT, 1000, Kind.EXPENSE, t0.minusSeconds(3600)),
            m(Account.REVOLUT, 500, Kind.EXPENSE, t0.plusSeconds(3600)),
            m(Account.REVOLUT, 2000, Kind.INCOME, t0.plusSeconds(7200)),
        )
        assertEquals(11000L, balanceAt(rev, ms, t0.minusSeconds(7200)))
        assertEquals(10000L, balanceAt(rev, ms, t0.minusSeconds(1800)))
        assertEquals(10000L, balanceAt(rev, ms, t0))
        assertEquals(9500L, balanceAt(rev, ms, t0.plusSeconds(3600)))
        assertEquals(11500L, balanceAt(rev, ms, t0.plusSeconds(9000)))
        assertNull(balanceAt(AccountEntity(Account.CASH, "Efectivo"), ms, t0))
        assertEquals(9500L + 5000, totalBalanceAt(listOf(rev, sab, AccountEntity(Account.CASH, "Efectivo")), ms, t0.plusSeconds(3600)))
        assertNull(totalBalanceAt(listOf(AccountEntity(Account.CASH, "Efectivo")), ms, t0))
    }
}

/** El saldo que escribe el usuario en Ajustes. */
class TypedBalanceTest {
    private val now = Instant.parse("2026-12-20T09:00:00Z")
    private val savings = AccountEntity("A1", "Ahorros")
    private val before = movement(amountCents = 200000, kind = Kind.TRANSFER, at = now.minusSeconds(86400)).copy(account = "A1", direction = Direction.IN)

    @Test
    fun aNewAccountOpenedAtZeroCountsMoneyDatedBeforeItWasCreated() {
        val a = savings.withTypedBalance(0, isNew = true, now = now)
        assertEquals(200000L, accountBalances(listOf(a), listOf(before)).single().cents)
        assertEquals(0L, balanceAt(a, listOf(before), before.occurredAt.minusSeconds(1)))
        assertEquals(200000L, balanceAt(a, listOf(before), now))
    }

    @Test
    fun aRealBalanceAlreadyIncludesWhatCameBefore() {
        val a = savings.withTypedBalance(200000, isNew = true, now = now)
        assertEquals(200000L, accountBalances(listOf(a), listOf(before)).single().cents)
        // Dejar a 0 una cuenta que ya existía es su saldo de hoy.
        val emptied = savings.withTypedBalance(0, isNew = false, now = now)
        assertEquals(0L, accountBalances(listOf(emptied), listOf(before)).single().cents)
    }
}
