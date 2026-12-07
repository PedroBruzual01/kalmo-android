package app.finanzas.capture

import app.finanzas.domain.Direction
import app.finanzas.domain.Method
import app.finanzas.domain.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

/** Textos reales de los avisos del usuario (5/12/2026). */
class ParsersTest {
    private val at = Instant.parse("2026-12-05T10:00:00Z")
    private fun parse(pkg: String, title: String, text: String) = Parsers.parse(pkg, title, text, at, "k")

    @Test
    fun walletCardPayment() {
        val ev = parse(WALLET, "EL HORNO CC CENTRO", "6,80 € con Revolut Visa ••4242")!!
        assertEquals(Source.WALLET, ev.source)
        assertEquals("Revolut Visa ••4242", ev.accountHint)
        assertNull(ev.account)
        assertEquals(Direction.OUT, ev.direction)
        assertEquals(680L, ev.amountCents)
        assertEquals("EL HORNO CC CENTRO", ev.merchant)
        assertEquals(Method.CARD, ev.method)
        assertEquals(false, ev.looksLikeTransfer)
        assertEquals("k", ev.notificationKey)
    }

    @Test
    fun walletThousandsAndSabadellCard() {
        val ev = parse(WALLET, "MEDIA MARKT", "1.234,50 € con Sabadell Visa ••1234")!!
        assertEquals(123450L, ev.amountCents)
        assertEquals("Sabadell Visa ••1234", ev.accountHint)
    }

    @Test
    fun revolutCardPaymentIgnoresBalanceLine() {
        val ev = parse(REVOLUT, "El Horno Pan y Café", "🍽️ Has gastado 6,80 €\nSaldo de EUR: 1.509,16 €")!!
        assertEquals(Source.REVOLUT, ev.source)
        assertNull(ev.account) // la pone la captura por la app del banco
        assertEquals(Direction.OUT, ev.direction)
        assertEquals(680L, ev.amountCents)
        assertEquals("El Horno Pan y Café", ev.merchant)
        assertEquals(Method.CARD, ev.method)
    }

    @Test
    fun revolutWholeEuros() {
        assertEquals(3000L, parse(REVOLUT, "Ballenoil", "🚌 Has gastado 30 €\nSaldo de EUR: 1.479,16 €")!!.amountCents)
    }

    @Test
    fun revolutPromosAndAlertsAreNotPayments() {
        assertNull(parse(REVOLUT, "BTC alcanza su mínimo en 52 semanas", "El precio de BTC ha caído hasta \$49,517"))
        assertNull(parse(REVOLUT, "Recompensas en Compras", "Llévate hasta 20 puntos por cada 10 € que gastes en Compras y canjéalos por millas aéreas"))
        assertNull(parse(REVOLUT, "Crea una cuenta Pro gratis", "Gestiona tus finanzas personales y profesionales de forma independiente en una misma app. Sujeto a TyC"))
    }

    @Test
    fun foreignCurrencyAndUnknownAppsAreLeftRaw() {
        assertNull(parse(REVOLUT, "Amazon US", "🛍 Has gastado 12 \$\nSaldo de USD: 40 \$"))
        assertNull(parse("com.otra.app", "EL HORNO", "6,80 € con Revolut Visa ••4242"))
    }

    companion object {
        const val WALLET = "com.google.android.apps.walletnfcrel"
        const val REVOLUT = "com.revolut.revolut"
    }
}

class BalanceInNoticesTest {
    private val at = Instant.parse("2026-12-05T10:00:00Z")

    @Test
    fun revolutNoticeCarriesTheBalance() {
        val ev = Parsers.parse(ParsersTest.REVOLUT, "Textil Marina", "🛍 Has gastado 10 €\nSaldo de EUR: 1.515,96 €", at, "k")!!
        assertEquals(1000L, ev.amountCents)
        assertEquals(151596L, ev.balanceCents)
        assertNull(Parsers.parse(ParsersTest.WALLET, "TEXTIL MARINA", "10,00 € con Revolut Visa ••4242", at, "k")!!.balanceCents)
    }

    @Test
    fun genericBankNoticeCarriesTheBalance() {
        val ev = GenericParser.parse("Pago", "Has pagado 6,80 € en EL HORNO\nSaldo disponible: 1.509,16 €", at, "k")!!
        assertEquals(680L, ev.amountCents)
        assertEquals(150916L, ev.balanceCents)
        assertNull(GenericParser.parse("Compra", "Compra de 12,50 € en MERCADONA", at, "k")!!.balanceCents)
    }
}

/** Aviso real de Sabadell (6/12/2026) y variantes con la misma forma. */
class SabadellParserTest {
    private val at = Instant.parse("2026-12-06T03:31:38Z")
    private fun parse(text: String) = Parsers.parse(Parsers.SABADELL, "Banco Sabadell", text, at, "k")

    @Test
    fun cardPurchase() {
        val ev = parse("💳 Nueva compra de 8,00 EUR TIENDA SOL, ES, realizada el 06/DIC a las 04:31 h.")!!
        assertEquals(Source.SABADELL, ev.source)
        assertEquals(Direction.OUT, ev.direction)
        assertEquals(800L, ev.amountCents)
        assertEquals("TIENDA SOL", ev.merchant)
        assertEquals(Method.CARD, ev.method)
        assertEquals(false, ev.approximate)
        assertNull(ev.account) // la pone la captura por la app del banco
    }

    @Test
    fun thousandsAndMerchantWithCommas() {
        val ev = parse("💳 Nueva compra de 1.234,56 EUR MERCADONA, S.A., ES, realizada el 07/DIC a las 18:02 h.")!!
        assertEquals(123456L, ev.amountCents)
        assertEquals("MERCADONA, S.A.", ev.merchant)
    }

    @Test
    fun otherCurrenciesAndOtherNoticesAreNotThisReader() {
        assertNull(parse("💳 Nueva compra de 12,00 USD AMAZON, US, realizada el 07/DIC a las 18:02 h."))
        assertNull(parse("Has recibido un Bizum de 20,00 EUR"))
    }
}

class RevolutReceivedTest {
    private val at = Instant.parse("2026-12-07T18:11:00Z")

    @Test
    fun moneyReceivedTakesTheSenderFromTheTitle() {
        val ev = Parsers.parse(ParsersTest.REVOLUT, "Ana G.L.", "Te ha enviado 9,13 €", at, "k")!!
        assertEquals(Direction.IN, ev.direction)
        assertEquals(913L, ev.amountCents)
        assertEquals("Ana G.L.", ev.merchant)
        assertEquals(Method.BIZUM, ev.method)
        assertEquals(Source.REVOLUT, ev.source)
    }
}
