package app.finanzas.capture

import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.Method
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Source
import app.finanzas.domain.parseEuroAmount
import java.time.Instant

/**
 * Intérpretes de las notificaciones de pago, sacados de avisos reales del usuario.
 * Lo que no encaja (publicidad, alertas, otras divisas) devuelve null y queda solo en bruto.
 * shortcut: solo pagos con tarjeta; Sabadell, Bizum e ingresos se añadirán cuando haya ejemplos reales.
 */
object Parsers {
    const val WALLET = "com.google.android.apps.walletnfcrel"
    const val REVOLUT = "com.revolut.revolut"
    val packages: Set<String> = setOf(WALLET, REVOLUT)

    // "6,80 € con Revolut Visa ••4242"
    private val walletPayment = Regex("""^([\d.,]+)\s*€\s+con\s+(.+)$""")
    // "🍽️ Has gastado 6,80 €\nSaldo de EUR: …"
    private val revolutSpent = Regex("""Has gastado\s+([\d.,]+)\s*€""")

    fun parse(pkg: String, title: String, text: String, postedAt: Instant, key: String): ParsedEvent? = when (pkg) {
        WALLET -> walletPayment.find(text.trim())?.let { m ->
            card(Source.WALLET, accountOf(m.groupValues[2]), m.groupValues[1], title, postedAt, key)
        }
        REVOLUT -> revolutSpent.find(text)?.let { m -> card(Source.REVOLUT, Account.REVOLUT, m.groupValues[1], title, postedAt, key) }
        else -> null
    }

    private fun accountOf(card: String): Account? = when {
        "revolut" in card.lowercase() -> Account.REVOLUT
        "sabadell" in card.lowercase() -> Account.SABADELL
        else -> null
    }

    private fun card(source: Source, account: Account?, amount: String, merchant: String, at: Instant, key: String): ParsedEvent? {
        val cents = parseEuroAmount(amount) ?: return null
        return ParsedEvent(source, account, Direction.OUT, cents, merchant.trim().ifEmpty { null }, Method.CARD, false, at, key)
    }
}
