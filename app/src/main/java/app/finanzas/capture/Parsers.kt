package app.finanzas.capture

import app.finanzas.domain.Direction
import app.finanzas.domain.Method
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Source
import app.finanzas.domain.balanceInText
import app.finanzas.domain.parseEuroAmount
import java.time.Instant

/**
 * Lectores exactos (Wallet, Revolut, Sabadell), sacados de avisos reales del usuario. Lo que no encaja devuelve null: si viene de una
 * app de banco lo intenta el lector genérico (GenericParser); si no, queda solo en bruto.
 * La cuenta la decide la captura: por la app del banco o, en Wallet, por el nombre de la tarjeta (accountHint).
 */
object Parsers {
    const val WALLET = "com.google.android.apps.walletnfcrel"
    const val REVOLUT = "com.revolut.revolut"
    const val SABADELL = "net.inverline.bancosabadell.officelocator.android"
    val packages: Set<String> = setOf(WALLET, REVOLUT, SABADELL)

    // "6,80 € con Revolut Visa ••4242"
    private val walletPayment = Regex("""^([\d.,]+)\s*€\s+con\s+(.+)$""")
    // "🍽️ Has gastado 6,80 €\nSaldo de EUR: …"
    private val revolutSpent = Regex("""Has gastado\s+([\d.,]+)\s*€""")
    // Título = quien envía; texto "Te ha enviado 9,13 €"
    private val revolutReceived = Regex("""Te ha enviado\s+([\d.,]+)\s*€""")
    // "💳 Nueva compra de 8,00 EUR TIENDA SOL, ES, realizada el 06/DIC a las 04:31 h." (comercio, país de 2 letras)
    private val sabadellPurchase = Regex("""Nueva compra de ([\d.,]+)\s*(?:EUR|€)\s+(.+?)(?:,\s*[A-Z]{2})?,\s*realizada""")

    fun parse(pkg: String, title: String, text: String, postedAt: Instant, key: String): ParsedEvent? = when (pkg) {
        WALLET -> walletPayment.find(text.trim())?.let { m -> card(Source.WALLET, m.groupValues[2], m.groupValues[1], title, postedAt, key) }
        REVOLUT -> revolutSpent.find(text)?.let { m -> card(Source.REVOLUT, null, m.groupValues[1], title, postedAt, key)?.copy(balanceCents = balanceInText(text)) }
            ?: revolutReceived.find(text)?.let { m -> card(Source.REVOLUT, null, m.groupValues[1], title, postedAt, key)?.copy(direction = Direction.IN, method = Method.BIZUM, balanceCents = balanceInText(text)) }
        SABADELL -> sabadellPurchase.find(text)?.let { m -> card(Source.SABADELL, null, m.groupValues[1], m.groupValues[2], postedAt, key) }
        else -> null
    }

    private fun card(source: Source, hint: String?, amount: String, merchant: String, at: Instant, key: String): ParsedEvent? {
        val cents = parseEuroAmount(amount) ?: return null
        return ParsedEvent(source, null, Direction.OUT, cents, merchant.trim().ifEmpty { null }, Method.CARD, false, at, key, accountHint = hint?.trim())
    }
}
