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
    // "Se ha reembolsado en la tarjeta Revolut Visa ••4242 el siguiente importe: -1,30 €" (título = comercio)
    private val walletRefund = Regex("""Se ha reembolsado en la tarjeta\s+(.+?)\s+el siguiente importe:\s*[-−]?([\d.,]+)\s*€""")
    // "🍽️ Has gastado 6,80 €\nSaldo de EUR: …"; en otra moneda, "Has retirado 12,95 € (13,76 US$) en TIENDA 🛍\nSaldo en EUR: …"
    private val revolutSpent = Regex("""Has (?:gastado|retirado)\s+([\d.,]+)\s*€(?:\s*\(([^)\n]+)\))?""")
    // Título "Pago con tarjeta anulado"; texto "Has recibido un reembolso de 1,30 €"
    private val revolutRefund = Regex("""reembolso de\s+([\d.,]+)\s*€""")
    // Título = quien envía; texto "Te ha enviado 9,13 €"
    private val revolutReceived = Regex("""Te ha enviado\s+([\d.,]+)\s*€""")
    // "💳 Nueva compra de 8,00 EUR TIENDA SOL, ES, realizada el 06/DIC a las 04:31 h." (comercio, país de 2 letras)
    private val sabadellPurchase = Regex("""Nueva compra de ([\d.,]+)\s*(?:EUR|€)\s+(.+?)(?:,\s*[A-Z]{2})?,\s*realizada""")
    // "Se ha anulado la compra de 1,30 EUR realizada con la tarjeta 1111---2222 el 11/DIC a las 09:16 h"
    private val sabadellCancelled = Regex("""Se ha anulado la compra de ([\d.,]+)\s*(?:EUR|€)""")

    fun parse(pkg: String, title: String, text: String, postedAt: Instant, key: String): ParsedEvent? = when (pkg) {
        WALLET -> walletPayment.find(text.trim())?.let { m -> card(Source.WALLET, m.groupValues[2], m.groupValues[1], title, postedAt, key) }
            ?: walletRefund.find(text)?.let { m -> reversal(Source.WALLET, m.groupValues[1], m.groupValues[2], title, postedAt, key) }
        REVOLUT -> revolutSpent.find(text)?.let { m -> card(Source.REVOLUT, null, m.groupValues[1], title, postedAt, key)?.copy(balanceCents = balanceInText(text), originalAmount = m.groupValues[2].ifBlank { null }) }
            ?: revolutRefund.find(text)?.takeIf { "anulad" in title.lowercase() }?.let { m -> reversal(Source.REVOLUT, null, m.groupValues[1], "", postedAt, key)?.copy(balanceCents = balanceInText(text)) }
            ?: revolutReceived.find(text)?.let { m -> card(Source.REVOLUT, null, m.groupValues[1], title, postedAt, key)?.copy(direction = Direction.IN, method = Method.BIZUM, balanceCents = balanceInText(text)) }
        SABADELL -> sabadellPurchase.find(text)?.let { m -> card(Source.SABADELL, null, m.groupValues[1], m.groupValues[2], postedAt, key) }
            ?: sabadellCancelled.find(text)?.let { m -> reversal(Source.SABADELL, null, m.groupValues[1], "", postedAt, key) }
        else -> null
    }

    private fun reversal(source: Source, hint: String?, amount: String, merchant: String, at: Instant, key: String) =
        card(source, hint, amount, merchant, at, key)?.copy(direction = Direction.IN, reversal = true)

    private fun card(source: Source, hint: String?, amount: String, merchant: String, at: Instant, key: String): ParsedEvent? {
        val cents = parseEuroAmount(amount) ?: return null
        return ParsedEvent(source, null, Direction.OUT, cents, merchant.trim().ifEmpty { null }, Method.CARD, false, at, key, accountHint = hint?.trim()?.replace("BSCARD", "Sabadell")) // así llama Wallet a las tarjetas de Banco Sabadell
    }
}
