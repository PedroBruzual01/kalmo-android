package app.finanzas.domain

import kotlin.math.abs

private val AMOUNT = Regex("""\d{1,3}(?:\.\d{3})+(?:,\d{1,2})?|\d+(?:[.,]\d{1,2})?""")

/**
 * Convierte un importe escrito en español (o con punto decimal) a céntimos.
 * Si hay coma, es el decimal y los puntos son miles ("1.234,56").
 * Si solo hay un punto con exactamente 2 dígitos detrás, es decimal ("2.50"); con 3, son miles ("1.200").
 */
fun parseEuroAmount(s: String): Long? {
    val m = AMOUNT.find(s) ?: return null
    val raw = m.value
    val normalized = when {
        ',' in raw -> raw.replace(".", "").replace(',', '.')
        Regex("""^\d+\.\d{2}$""").matches(raw) -> raw
        else -> raw.replace(".", "")
    }
    val value = normalized.toBigDecimalOrNull() ?: return null
    return value.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
}

/** "1.234,56 €", con signo menos tipográfico para negativos. Sin decimales redondea al euro. */
fun formatEuros(cents: Long, decimals: Boolean = true): String {
    val sign = if (cents < 0) "−" else ""
    val a = abs(cents)
    if (!decimals) return sign + groupThousands((a + 50) / 100) + " €"
    return sign + groupThousands(a / 100) + "," + (a % 100).toString().padStart(2, '0') + " €"
}

private fun groupThousands(n: Long): String = n.toString().reversed().chunked(3).joinToString(".").reversed()

private val BALANCE = Regex("""saldo[^\d\n]{0,30}?(\d{1,3}(?:\.\d{3})+(?:,\d{1,2})?|\d+(?:,\d{1,2})?)\s*(?:€|EUR\b)""", RegexOption.IGNORE_CASE)

/** El saldo que menciona un aviso del banco ("Saldo de EUR: 1.525,96 €", "Saldo disponible: 12 €"), en céntimos. */
fun balanceInText(text: String): Long? = BALANCE.find(text)?.groupValues?.get(1)?.let(::parseEuroAmount)
