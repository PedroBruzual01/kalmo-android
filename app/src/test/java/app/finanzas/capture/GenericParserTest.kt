package app.finanzas.capture

import app.finanzas.domain.Direction
import app.finanzas.domain.Method
import app.finanzas.domain.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Avisos típicos de bancos españoles. No son textos reales del usuario: el lector genérico es la red
 * de seguridad para bancos y avisos que aún no tienen lector propio, así que se prueba con formas habituales.
 */
class GenericParserTest {
    private val at = Instant.parse("2026-12-05T10:00:00Z")
    private fun parse(title: String, text: String) = GenericParser.parse(title, text, at, "k")

    @Test
    fun cardPurchaseWithMerchant() {
        val ev = parse("Compra con tarjeta", "Compra de 12,50 € en MERCADONA con tu tarjeta ****1234")!!
        assertEquals(Direction.OUT, ev.direction)
        assertEquals(1250L, ev.amountCents)
        assertEquals("MERCADONA", ev.merchant)
        assertEquals(Method.CARD, ev.method)
        assertEquals(Source.BANK, ev.source)
        assertTrue(ev.approximate)
        assertNull(ev.account)
    }

    @Test
    fun bizumSentAndReceived() {
        val sent = parse("Bizum enviado", "Has enviado un Bizum de 15,00 € a JUAN GARCIA")!!
        assertEquals(Direction.OUT, sent.direction)
        assertEquals(Method.BIZUM, sent.method)
        assertEquals(1500L, sent.amountCents)
        assertEquals("JUAN GARCIA", sent.merchant)

        val got = parse("Bizum recibido", "Has recibido un Bizum de 20 € de MARIA LOPEZ. Concepto: cena")!!
        assertEquals(Direction.IN, got.direction)
        assertEquals(Method.BIZUM, got.method)
        assertEquals(2000L, got.amountCents)
        assertEquals("MARIA LOPEZ", got.merchant)
    }

    @Test
    fun someoneSentYouMoney() {
        val ev = parse("Carlos", "Carlos te ha enviado 30 €")!!
        assertEquals(Direction.IN, ev.direction)
        assertEquals(3000L, ev.amountCents)
    }

    @Test
    fun incomingTransferAndSalary() {
        val t = parse("Transferencia recibida", "Has recibido una transferencia de 1.850,00 € de EMPRESA SL")!!
        assertEquals(Direction.IN, t.direction)
        assertEquals(Method.TRANSFER, t.method)
        assertEquals(185000L, t.amountCents)

        val n = parse("Ingreso de nómina", "Se ha abonado tu nómina: 1.850,00 EUR")!!
        assertEquals(Direction.IN, n.direction)
        assertEquals(185000L, n.amountCents)
    }

    @Test
    fun outgoingTransferAndDirectDebit() {
        val t = parse("Transferencia realizada", "Has enviado una transferencia de 200,00 € a Sabadell")!!
        assertEquals(Direction.OUT, t.direction)
        assertEquals(Method.TRANSFER, t.method)

        val r = parse("Recibo", "Se ha cargado un recibo de 45,90 € de GIMNASIO FIT")!!
        assertEquals(Direction.OUT, r.direction)
        assertEquals(4590L, r.amountCents)
    }

    @Test
    fun signedAmountsWithoutKeywords() {
        assertEquals(Direction.OUT, parse("Movimiento", "-8,40 € AMAZON")!!.direction)
        assertEquals(Direction.IN, parse("Movimiento", "+8,40 € AMAZON")!!.direction)
    }

    @Test
    fun balanceLineIsNotTheAmount() {
        val ev = parse("Pago", "Has pagado 6,80 € en EL HORNO\nSaldo disponible: 1.509,16 €")!!
        assertEquals(680L, ev.amountCents)
        assertNull(parse("Saldo", "Tu saldo es de 1.509,16 €"))
    }

    @Test
    fun promosAlertsAndOtherCurrenciesAreIgnored() {
        assertNull(parse("Recompensas en Compras", "Llévate hasta 20 puntos por cada 10 € que gastes en Compras"))
        assertNull(parse("Oferta", "Consigue un 5% de devolución en tus compras de más de 50 €"))
        assertNull(parse("BTC", "El precio de BTC ha caído hasta \$49,517"))
        assertNull(parse("Compra", "Has gastado 12 \$ en Amazon US"))
        assertNull(parse("Seguridad", "Hemos detectado un nuevo inicio de sesión"))
    }

    @Test
    fun paymentsThatHaveNotHappenedAreIgnored() {
        assertNull(parse("Verifica tu pago de Bizum 💵", "Pulsa para confirmar tu pago de Bizum de 12,50 € a TIENDA SOL"))
        assertNull(parse("Verifica el pago", "Estás realizando un pago online con tarjeta de 18,49 € a TIENDA SOL. Pulsa para verificarlo"))
        assertNull(parse("Recordatorio de pago", "Tu pago de 14,59 € a TIENDA SOL está programado para mañana"))
        assertNull(parse("Pago rechazado", "Hemos rechazado un pago de 20 € en TIENDA SOL"))
        // El que sí se ha hecho se apunta, aunque invite a tocarlo.
        assertEquals(1250L, parse("Pago por Bizum completado 💵", "Has pagado 12,50 € a TIENDA SOL")!!.amountCents)
        assertEquals(1250L, parse("Pago confirmado", "Has pagado 12,50 € a TIENDA SOL. Pulsa para ver los detalles")!!.amountCents)
    }

    @Test
    fun noDirectionWordsMeansNoGuess() {
        assertNull(parse("Aviso", "Movimiento de 12,50 € en tu cuenta"))
    }
}
