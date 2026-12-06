package app.finanzas.entry

import app.finanzas.data.MovementEntity
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import app.finanzas.domain.normalizeMerchant
import java.time.Duration
import java.time.Instant

/** Un frecuente: concepto e importe habitual. `label` es lo que se ve en el botón. */
data class FrequentEntry(val name: String, val amountCents: Long) {
    val label: String get() = "$name ${shortAmount(amountCents)}"
}

/**
 * Botones de "Frecuentes" del registro rápido: los comercios más repetidos en 30 días
 * con su importe habitual: al tocarlos rellenan concepto e importe.
 */
fun frequentEntries(movements: List<MovementEntity>, now: Instant, limit: Int = 5): List<FrequentEntry> {
    val since = now.minus(Duration.ofDays(30))
    return movements
        .filter { it.kind == Kind.EXPENSE && it.status != Status.DISCARDED && it.merchant != null && it.occurredAt.isAfter(since) }
        .groupBy { normalizeMerchant(it.merchant!!) }
        .filterKeys { it.isNotBlank() }
        .values
        .sortedWith(compareByDescending<List<MovementEntity>> { it.size }.thenByDescending { g -> g.maxOf { it.occurredAt } })
        .take(limit)
        .map { group ->
            val usual = group.groupingBy { it.amountCents }.eachCount().maxBy { it.value }.key
            val name = group.first().merchant!!.trim().replaceFirstChar { it.uppercase() }
            FrequentEntry(name, usual)
        }
}

/** 4000 → "40", 180 → "1,80": como lo escribiría una persona. */
fun shortAmount(cents: Long): String =
    if (cents % 100 == 0L) (cents / 100).toString() else "${cents / 100},${(cents % 100).toString().padStart(2, '0')}"

/** Lo que se acepta al teclear un importe: hasta 7 cifras y, como mucho, una coma o punto con 2 decimales. */
fun isAmountInput(s: String): Boolean = Regex("""^\d{0,7}([.,]\d{0,2})?$""").matches(s)

/** Céntimos de lo tecleado en el campo importe (punto o coma son el decimal); null si está vacío o es 0. */
fun amountInputCents(s: String): Long? =
    s.takeIf { isAmountInput(it) && it.any(Char::isDigit) }?.replace(',', '.')?.toBigDecimalOrNull()
        ?.movePointRight(2)?.toLong()?.takeIf { it > 0 }
