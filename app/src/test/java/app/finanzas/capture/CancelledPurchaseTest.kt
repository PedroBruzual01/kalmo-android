package app.finanzas.capture

import app.finanzas.budget.accountBalances
import app.finanzas.data.AppDatabase
import app.finanzas.data.MovementEntity
import app.finanzas.data.Seed
import app.finanzas.data.testDb
import app.finanzas.domain.Account
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

/** Compras anuladas, con los textos y el orden en que avisan de verdad Sabadell, Revolut y Wallet. */
@RunWith(RobolectricTestRunner::class)
class CancelledPurchaseTest {
    private lateinit var db: AppDatabase
    private lateinit var pipeline: CapturePipeline
    private val cancelledNotices = mutableListOf<Long>()
    private var incomeAsked = 0
    private val t0 = Instant.parse("2026-12-11T09:00:00Z")

    @Before fun setUp() = runTest {
        db = testDb(); Seed.populate(db)
        db.accounts().updateBalanceIfNewer(Account.SABADELL, 20000, t0.minusSeconds(60))
        pipeline = CapturePipeline(db, object : Notifier {
            override suspend fun paymentCaptured(m: MovementEntity) {}
            override suspend fun incomeCaptured(m: MovementEntity) { incomeAsked++ }
            override fun cancel(movementId: Long) { cancelledNotices += movementId }
        }, Parsers::parse)
    }
    @After fun tearDown() { db.close() }

    private var tag = 0
    // Revolut y Wallet escriben el importe con un espacio que no se parte (U+00A0), como en los avisos reales.
    private suspend fun send(pkg: String, title: String, text: String, s: Long, id: Int = ++tag) =
        pipeline.onNotification(pkg, title, text.replace(" €", "\u00A0€").replace(" US", "\u00A0US"), t0.plusSeconds(s), "0|$pkg|$id|x|1|${(title + text).hashCode()}")

    private suspend fun sabBuy(s: Long) = send(Parsers.SABADELL, "Banco Sabadell", "💳 Nueva compra de 1,30 EUR CAFETERIA SOL, ES, realizada el 11/DIC a las 09:16 h.", s)
    private suspend fun sabCancel(s: Long) = send(Parsers.SABADELL, "Banco Sabadell", "Se ha anulado la compra de 1,30 EUR realizada con la tarjeta 1111---2222 el 11/DIC a las 09:16 h", s)
    private suspend fun walBuy(s: Long, card: String = SAB) = send(Parsers.WALLET, "Cafeteria Sol", "1,30 € con $card", s)
    private suspend fun walCancel(s: Long, card: String = SAB, id: Int = ++tag) =
        send(Parsers.WALLET, "Cafeteria Sol", "Se ha reembolsado en la tarjeta $card el siguiente importe: -1,30 €", s, id)
    private suspend fun revBuy(s: Long, balance: String) = send(Parsers.REVOLUT, "Cafeteria Sol", "🍽️ Has gastado 1,30 €\nSaldo de EUR: $balance €", s, 0)
    private suspend fun revCancel(s: Long) = send(Parsers.REVOLUT, "Pago con tarjeta anulado", "Has recibido un reembolso de 1,30 €", s, 0)

    private suspend fun live() = db.movements().all().filter { it.status != Status.DISCARDED }
    private suspend fun balance(key: String) = accountBalances(db.accounts().all(), db.movements().all()).first { it.key == key }.cents

    @Test
    fun aCancelledPurchaseDisappearsAndIsKeptInDiscarded() = runTest {
        walBuy(50); sabBuy(52); walCancel(89); sabCancel(103)
        assertEquals(0, live().size)
        val m = db.movements().all().single()
        assertEquals("Compra anulada", m.note)
        assertEquals(listOf(m.id), cancelledNotices)
        assertEquals(20000L, balance(Account.SABADELL))
        assertEquals(0, incomeAsked)
    }

    @Test
    fun walletAloneIsEnoughAndRepeatedNoticesDoNothing() = runTest {
        sabBuy(10); walBuy(11)
        walCancel(24, id = 900); walCancel(24, id = 900)
        assertEquals(0, live().size)
        assertEquals(1, db.movements().all().size)
    }

    @Test
    fun walletTellingThePurchaseAfterItsCancellationDoesNotBringItBack() = runTest {
        sabBuy(35); sabCancel(35); walCancel(36); walBuy(37)
        assertEquals(0, live().size)
    }

    @Test
    fun buyingAgainAfterACancellationKeepsTheSecondPurchase() = runTest {
        sabBuy(0); walBuy(1); walCancel(30)
        sabBuy(90); walBuy(91)
        sabCancel(240) // Sabadell avisa tarde de la primera
        assertEquals(1, live().size)
        assertEquals(19870L, balance(Account.SABADELL))
        // Y si también se anula la segunda, desaparece.
        walCancel(300); sabCancel(320)
        assertEquals(0, live().size)
    }

    @Test
    fun revolutBalanceStaysRightAndNothingIsLeftUnidentified() = runTest {
        revBuy(10, "998,70"); revCancel(33)
        walCancel(40, card = "Revolut Visa ••3333")
        assertEquals(0, live().size)
        assertEquals(100000L, balance(Account.REVOLUT))
        revCancel(33) // Android lo vuelve a publicar
        send(Parsers.REVOLUT, "Libreria Luna", "🛍 Has gastado 10 €\nSaldo de EUR: 990 €", 5000, 0)
        assertEquals(listOf("Libreria Luna"), live().map { it.merchant })
        assertEquals(99000L, balance(Account.REVOLUT))
        assertEquals(0, incomeAsked)
    }

    @Test
    fun cancelledInOneBankAndPaidWithTheOtherKeepsTheGoodOne() = runTest {
        revBuy(0, "998,70"); revCancel(18); walCancel(25, card = "Revolut Visa ••3333")
        walBuy(93); sabBuy(295)
        assertEquals(listOf(Account.SABADELL), live().map { it.account })
        assertEquals(Kind.EXPENSE, live().single().kind)
    }

    @Test
    fun aCancellationWithoutItsPurchaseIsAskedOnceAndNeverCountedAsSpending() = runTest {
        sabCancel(10); walCancel(11)
        assertEquals(listOf(Kind.INCOME to Status.PENDING), live().map { it.kind to it.status })
    }

    @Test
    fun aPurchaseTheUserAlreadyDiscardedIsNotAskedAgain() = runTest {
        sabBuy(10)
        val m = db.movements().all().single()
        db.movements().update(m.copy(status = Status.DISCARDED))
        sabCancel(60)
        assertEquals(1, db.movements().all().size)
        assertEquals(0, incomeAsked)
        // En Revolut el saldo del aviso ya tenía restada la compra: al anularse, vuelve.
        revBuy(100, "998,70")
        db.movements().all().first { it.account == Account.REVOLUT }.let { db.movements().update(it.copy(status = Status.DISCARDED)) }
        revCancel(130)
        assertEquals(100000L, balance(Account.REVOLUT))
    }

    @Test
    fun aPaymentInAnotherCurrencyCountsInEurosAndKeepsTheOriginalAmount() = runTest {
        db.accounts().updateBalanceIfNewer(Account.REVOLUT, 100000, t0)
        send(Parsers.REVOLUT, "Nube Azul", "Has retirado 12,95 € (13,76 US\$) en Nube Azul 🛍\nSaldo en EUR: 987,05 €", 60, 0)
        val m = live().single()
        assertEquals(listOf<Any?>("Nube Azul", 1295L, Kind.EXPENSE, "13,76 US\$", false), listOf(m.merchant, m.amountCents, m.kind, m.note, m.approximate))
        assertEquals(98705L, balance(Account.REVOLUT))
    }

    private companion object { const val SAB = "MASTERCARD BSCARD ••2222" }
}
