package app.finanzas.capture

import app.finanzas.data.AccountEntity
import app.finanzas.data.MovementEntity
import app.finanzas.data.Seed
import app.finanzas.data.testDb
import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

private class Quiet : Notifier {
    var incomes = 0
    override suspend fun paymentCaptured(m: MovementEntity) {}
    override suspend fun incomeCaptured(m: MovementEntity) { incomes++ }
    override fun cancel(movementId: Long) {}
}

/** Cuentas configurables: la app de cada banco, la tarjeta de Wallet y el lector genérico. */
@RunWith(RobolectricTestRunner::class)
class CaptureAccountsTest {
    private val t0 = Instant.parse("2026-12-05T10:00:00Z")
    private val ing = AccountEntity("A1", "ING", "es.ingdirect.android", sortOrder = 3)

    @Test
    fun aNewBankAppIsReadByTheGenericReaderIntoItsAccount() = runTest {
        val db = testDb(); Seed.populate(db); db.accounts().upsert(ing)
        val notifier = Quiet()
        val pipeline = CapturePipeline(db, notifier, Parsers::parse)
        pipeline.onNotification(ing.pkg!!, "Bizum recibido", "Has recibido un Bizum de 20 € de MARIA LOPEZ. Concepto: cena", t0, "0|ing|1|x|1|1")
        val m = db.movements().all().single()
        assertEquals(Kind.INCOME, m.kind)
        assertEquals(Direction.IN, m.direction)
        assertEquals(2000L, m.amountCents)
        assertEquals(Method.BIZUM, m.method)
        assertEquals("A1", m.account)
        assertEquals("MARIA LOPEZ", m.merchant)
        assertTrue(m.approximate)
        assertEquals(1, notifier.incomes)
        db.close()
    }

    @Test
    fun appsThatAreNotBanksAreNeverReadGenerically() = runTest {
        val db = testDb(); Seed.populate(db)
        val pipeline = CapturePipeline(db, Quiet(), Parsers::parse)
        pipeline.onNotification("com.whatsapp", "Juan", "Te he pagado 20 € de la cena", t0, "0|wa|1|x|1|1")
        assertEquals(0, db.movements().all().size)
        db.close()
    }

    @Test
    fun walletCardNameChoosesTheAccount() = runTest {
        val db = testDb(); Seed.populate(db); db.accounts().upsert(ing)
        val pipeline = CapturePipeline(db, Quiet(), Parsers::parse)
        pipeline.onNotification(Parsers.WALLET, "MEDIA MARKT", "45,00 € con Sabadell Visa ••1234", t0, "0|w|1001|1|1|1")
        pipeline.onNotification(Parsers.WALLET, "ZARA", "20,00 € con ING Mastercard ••9999", t0.plusSeconds(3600), "0|w|1001|2|1|2")
        pipeline.onNotification(Parsers.WALLET, "FNAC", "9,99 € con Visa ••0000", t0.plusSeconds(7200), "0|w|1001|3|1|3")
        assertEquals(listOf(Account.SABADELL, "A1", null), db.movements().all().sortedBy { it.occurredAt }.map { it.account })
        db.close()
    }

    @Test
    fun walletConfirmsAGenericReadingSoItIsNoLongerApproximate() = runTest {
        val db = testDb(); Seed.populate(db)
        val pipeline = CapturePipeline(db, Quiet(), Parsers::parse)
        val sabadellApp = "net.inverline.bancosabadell.officelocator.android"
        pipeline.onNotification(sabadellApp, "Compra con tarjeta", "Compra de 12,50 € en MERCADONA con tu tarjeta ****1234", t0, "0|sab|1|x|1|1")
        pipeline.onNotification(Parsers.WALLET, "MERCADONA VALENCIA", "12,50 € con Sabadell Visa ••1234", t0.plusSeconds(20), "0|w|1001|9|1|9")
        val m = db.movements().all().single()
        assertFalse(m.approximate)
        assertEquals(Account.SABADELL, m.account)
        assertEquals("MERCADONA VALENCIA", m.merchant)
        db.close()
    }

    @Test
    fun onlyOneAccountReceivesTheSalary() = runTest {
        val db = testDb(); Seed.populate(db); db.accounts().upsert(ing)
        db.accounts().setSalary("A1")
        assertEquals(listOf("A1"), db.accounts().all().filter { it.salary }.map { it.key })
        assertNull(db.accounts().byPkg("com.whatsapp"))
        db.close()
    }
}

@RunWith(RobolectricTestRunner::class)
class SabadellCaptureTest {
    @Test
    fun aRealSabadellPurchaseIsOneExactExpenseOnSabadell() = runTest {
        val db = testDb(); Seed.populate(db)
        val pipeline = CapturePipeline(db, Quiet(), Parsers::parse)
        val text = "💳 Nueva compra de 8,00 EUR TIENDA SOL, ES, realizada el 06/DIC a las 04:31 h."
        // Llegó repetido varias veces (el panel se relee al reconectar): cuenta una.
        repeat(3) { pipeline.onNotification(Parsers.SABADELL, "Banco Sabadell", text, Instant.parse("2026-12-06T03:31:38Z"), "0|sab|0|2002001|10353|1") }
        val m = db.movements().all().single()
        assertEquals("TIENDA SOL", m.merchant)
        assertEquals(800L, m.amountCents)
        assertEquals(Account.SABADELL, m.account)
        assertFalse(m.approximate)
        db.close()
    }
}
