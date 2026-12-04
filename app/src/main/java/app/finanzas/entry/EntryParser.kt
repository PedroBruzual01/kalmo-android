package app.finanzas.entry

import app.finanzas.domain.Method
import app.finanzas.domain.parseEuroAmount

/** Un gasto entendido a partir del texto, antes de guardarlo. */
data class EntryDraft(val name: String, val amountCents: Long, val method: Method, val categoryName: String)

/** Coma no seguida de dígito (para no partir "1,20") o la palabra "y". */
private val SEPARATORS = Regex(""",(?!\d)|\s+y\s+""", RegexOption.IGNORE_CASE)
private val AMOUNT = Regex("""\d{1,3}(?:\.\d{3})+(?:,\d{1,2})?|\d+(?:[.,]\d{1,2})?""")
private val METHOD_WORDS = mapOf("bizum" to Method.BIZUM, "efectivo" to Method.CASH)

/**
 * "bizum 15 cena con Ana, pan 1,20" → dos gastos. Cada trozo necesita un importe; si no, se ignora.
 * `guess` sugiere la categoría a partir del concepto.
 */
fun parseEntry(text: String, guess: (String) -> String): List<EntryDraft> =
    text.split(SEPARATORS).mapNotNull { part ->
        val m = AMOUNT.find(part) ?: return@mapNotNull null
        val cents = parseEuroAmount(m.value) ?: return@mapNotNull null
        if (cents <= 0) return@mapNotNull null
        var rest = part.removeRange(m.range).replace("€", " ").replace(Regex("""\beuros?\b""", RegexOption.IGNORE_CASE), " ")
        var method = Method.CARD
        for ((word, meth) in METHOD_WORDS) {
            val re = Regex("""\b$word\b""", RegexOption.IGNORE_CASE)
            if (re.containsMatchIn(rest)) { method = meth; rest = rest.replace(re, " ") }
        }
        rest = rest.replace(Regex("""\s+"""), " ").trim().replace(Regex("""^(en|de|a|al)\s+""", RegexOption.IGNORE_CASE), "")
        val name = rest.replaceFirstChar { it.uppercase() }.ifEmpty { "Gasto" }
        EntryDraft(name, cents, method, guess(rest))
    }
