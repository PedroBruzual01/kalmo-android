package app.finanzas.capture

import app.finanzas.domain.Direction
import app.finanzas.domain.Method
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Source
import app.finanzas.domain.balanceInText
import app.finanzas.domain.parseEuroAmount
import app.finanzas.domain.stripAccents
import java.time.Instant

/**
 * Red de seguridad para avisos de apps de banco sin lector propio: busca un importe en euros y palabras
 * que digan si el dinero sale o entra. Si duda (publicidad, solo saldo, sin sentido claro), no apunta nada.
 * Lo que lee va marcado como aproximado y siempre pasa por el repaso.
 */
object GenericParser {
    private val amount = Regex("""([+\-−]?)\s*(\d{1,3}(?:\.\d{3})+(?:,\d{1,2})?|\d+(?:[.,]\d{1,2})?)\s*(?:€|EUR\b)""")
    private val promo = listOf("hasta", "puntos", "%", "consigue", "gana ", "oferta", "promocion", "descuento", "sorteo", "llevate", "invita", "precio", "cashback")
    // Aún no se ha pagado (hay que confirmarlo o es para otro día) o no se llegó a pagar.
    private val notYet = Regex("""\bverifica\b|\bpara (confirmar|verificar|autorizar)|\bprogramad[oa] para\b|\brechazad[oa]\b|\bdenegad[oa]\b""")
    private val balance = listOf("saldo", "disponible")
    private val incoming = Regex("""\b(has recibido|recibid[oa]|te ha (enviado|pagado|devuelto)|te han (enviado|pagado)|ingreso|abon[oa]|abonad[oa]|nomina|reembolso|devuelto)\b""")
    private val outgoing = Regex("""\b(has pagado|pag[oa]|pagad[oa]|compra|gastado|cargo|cargad[oa]|has enviado|enviad[oa]|retirada|reintegro|adeudo|recibo|domiciliacion|transferencia (realizada|emitida))\b""")
    // Lo que sigue al importe: "… € en MERCADONA con tu tarjeta" / "… € a JUAN" / "… € de MARIA. Concepto…"
    private val counterpart = Regex("""^\s*(en|a|de)\s+(.+?)(?=\s+con\s|\s+el\s+d[ií]a|\s+por\s|[.,;:\n]|$)""")

    fun parse(title: String, text: String, postedAt: Instant, key: String): ParsedEvent? {
        val full = "$title\n$text"
        val plain = stripAccents(full.lowercase())
        if (promo.any { it in plain } || notYet.containsMatchIn(plain)) return null
        // El saldo no es el importe del pago: se quitan las frases que hablan de saldo.
        val sentences = full.split(Regex("""\n|(?<=\.)\s+""")).filterNot { s -> balance.any { it in stripAccents(s.lowercase()) } }
        val (sentence, m) = sentences.firstNotNullOfOrNull { s -> amount.find(s)?.let { s to it } } ?: return null
        val cents = parseEuroAmount(m.groupValues[2]) ?: return null
        val direction = when {
            m.groupValues[1] == "+" -> Direction.IN
            m.groupValues[1].isNotEmpty() -> Direction.OUT
            incoming.containsMatchIn(plain) -> Direction.IN
            outgoing.containsMatchIn(plain) -> Direction.OUT
            else -> return null
        }
        val method = when {
            "bizum" in plain -> Method.BIZUM
            "transferencia" in plain -> Method.TRANSFER
            else -> Method.CARD
        }
        val who = counterpart.find(sentence.substring(m.range.last + 1))
            ?.takeIf { (it.groupValues[1] == "de") == (direction == Direction.IN) }
            ?.groupValues?.get(2)?.trim()?.take(40)?.ifBlank { null }
        return ParsedEvent(Source.BANK, null, direction, cents, who, method, false, postedAt, key, approximate = true, balanceCents = balanceInText(full))
    }
}
