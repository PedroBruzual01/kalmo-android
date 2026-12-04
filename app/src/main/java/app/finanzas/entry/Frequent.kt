package app.finanzas.entry

import app.finanzas.data.MovementEntity
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import app.finanzas.domain.normalizeMerchant
import java.time.Duration
import java.time.Instant

/**
 * Botones de "Frecuentes" del registro rápido: los comercios más repetidos en 30 días
 * con su importe habitual, listos para añadir al texto ("Café 1,80").
 */
fun frequentEntries(movements: List<MovementEntity>, now: Instant, limit: Int = 5): List<String> {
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
            "$name ${shortAmount(usual)}"
        }
}

/** 4000 → "40", 180 → "1,80": como lo escribiría una persona. */
fun shortAmount(cents: Long): String =
    if (cents % 100 == 0L) (cents / 100).toString() else "${cents / 100},${(cents % 100).toString().padStart(2, '0')}"
