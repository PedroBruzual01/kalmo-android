package app.finanzas.capture

import app.finanzas.data.MovementEntity
import app.finanzas.data.Seed
import app.finanzas.data.testDb
import app.finanzas.domain.Account
import app.finanzas.domain.Kind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

private class Counter : Notifier {
    var payments = 0
    override suspend fun paymentCaptured(m: MovementEntity) { payments++ }
    override suspend fun incomeCaptured(m: MovementEntity) {}
    override fun cancel(movementId: Long) {}
}

/**
 * El día real del 5/12/2026, aviso a aviso y en el orden en que llegaron: 4 compras, cada una avisada por
 * Wallet y por Revolut, avisos repetidos, Wallet republicando y renombrando avisos antiguos, y publicidad.
 */
@RunWith(RobolectricTestRunner::class)
class RealDayCaptureTest {
    private data class N(val pkg: String, val tag: String, val title: String, val text: String, val ms: Long)

    private fun w(tag: String, title: String, text: String, ms: Long) = N(ParsersTest.WALLET, tag, title, text, ms)
    private fun r(title: String, text: String, ms: Long) = N(ParsersTest.REVOLUT, text.substringBefore('\n'), title, text, ms)

    // Igual que CaptureService: clave de Android + huella del contenido.
    private fun N.key(): String {
        val sbnKey = if (pkg == ParsersTest.WALLET) "0|$pkg|1001|$tag|10344" else "0|$pkg|0|$tag|10352"
        return "$sbnKey|${(title + text).hashCode()}"
    }

    private val perlaR = r("La Perla Bisuteria", "💳 Has gastado 10 €\nSaldo de EUR: 1.525,96 €", 1796469038526)
    private val perlaW = w("1001001", "LA PERLA-BISUTERIA", "10,00 € con Revolut Visa ••4242", 1796469043299)
    private val perlaWLater = perlaW.copy(ms = 1796472021403)
    private val textilR = r("Textil Marina", "🛍 Has gastado 10 €\nSaldo de EUR: 1.515,96 €", 1796472015685)
    private val textilW = w("1001002", "TEXTIL MARINA", "10,00 € con Revolut Visa ••4242", 1796472037345)
    private val textilWRenamed = textilW.copy(title = "Textil Marina Lencería y Hogar", ms = 1796474303603)
    private val hornoR = r("El Horno Pan y Café", "🍽️ Has gastado 6,80 €\nSaldo de EUR: 1.509,16 €", 1796474297857)
    private val hornoW = w("1001003", "EL HORNO CC CENTRO", "6,80 € con Revolut Visa ••4242", 1796474344607)
    private val ballR = r("Ballenoil", "🚌 Has gastado 30 €\nSaldo de EUR: 1.479,16 €", 1796496299746)
    private val ballW = w("1001004", "BALLENOIL CIUDAD CALLE MAYOR", "30,00 € con Revolut Visa ••4242", 1796496380918)
    private val ballWRenamed = ballW.copy(title = "Ballenoil", ms = 1796496562071)
    private val promo = r("Crea una cuenta Pro gratis", "Gestiona tus finanzas personales y profesionales de forma independiente en una misma app. Sujeto a TyC", 1796415095240)
    private val eth = r("ETH alcanza su mínimo en 52 semanas", "El precio de ETH ha caído hasta \$1,351.18", 1796479628543)

    private val day = listOf(
        promo, perlaR, perlaR, perlaW, perlaW, perlaW, perlaR, perlaW, perlaR,
        textilR, textilR, perlaWLater, perlaWLater, textilW, textilW, textilW, textilW, perlaWLater, perlaWLater,
        hornoR, hornoR, textilWRenamed, textilWRenamed, textilWRenamed, textilWRenamed, hornoW, hornoW, hornoW, hornoW,
        eth, eth, ballR, ballR, ballW, ballW, ballW, ballW, ballWRenamed, ballWRenamed, ballWRenamed, ballWRenamed,
    )

    @Test
    fun theFourPurchasesOfTheDayCountOnceEach() = runTest {
        val db = testDb(); Seed.populate(db)
        val notifier = Counter()
        val pipeline = CapturePipeline(db, notifier, Parsers::parse)
        day.forEach { pipeline.onNotification(it.pkg, it.title, it.text, Instant.ofEpochMilli(it.ms), it.key()) }

        val got = db.movements().all().sortedBy { it.occurredAt }.map { Triple(it.merchant, it.amountCents, it.kind) }
        assertEquals(
            listOf(
                Triple("La Perla Bisuteria", 1000L, Kind.EXPENSE),
                Triple("Textil Marina", 1000L, Kind.EXPENSE),
                Triple("El Horno Pan y Café", 680L, Kind.EXPENSE),
                Triple("Ballenoil", 3000L, Kind.EXPENSE),
            ),
            got,
        )
        assertEquals(setOf(Account.REVOLUT), db.movements().all().map { it.account }.toSet())
        assertEquals(4, notifier.payments)
        // Los saldos de los avisos cuadran con lo apuntado: ni descuadres ni falsos avisos, y el saldo es el del último aviso.
        assertEquals(147916L, app.finanzas.budget.accountBalances(db.accounts().all(), db.movements().all()).single().cents)
        db.close()
    }

    @Test
    fun walletFirstThenRevolutStillKeepsTheBankName() = runTest {
        val db = testDb(); Seed.populate(db)
        val pipeline = CapturePipeline(db, Counter(), Parsers::parse)
        listOf(hornoW, hornoR).forEach { pipeline.onNotification(it.pkg, it.title, it.text, Instant.ofEpochMilli(it.ms), it.key()) }
        assertEquals("El Horno Pan y Café", db.movements().all().single().merchant)
        db.close()
    }
}
