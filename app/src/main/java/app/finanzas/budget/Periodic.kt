package app.finanzas.budget

import app.finanzas.data.PeriodicEntity
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class PeriodicProgress(val nextDue: LocalDate, val monthlyCents: Long, val setAsideCents: Long) {
    fun fraction(amountCents: Long): Float = if (amountCents > 0) setAsideCents.toFloat() / amountCents else 1f
}

/** Cobro número `k` contando desde la fecha guardada (negativo = antes). Desde ella para no perder el 31 tras febrero. */
private fun charge(p: PeriodicEntity, k: Int): LocalDate = p.chargeDate.plusMonths(k.toLong() * p.everyMonths)

private fun lastCharge(p: PeriodicEntity, today: LocalDate): Int {
    var k = 0
    while (charge(p, k).isAfter(today)) k--
    while (!charge(p, k + 1).isAfter(today)) k++
    return k
}

/** El último día de cobro que ya ha llegado. */
fun lastPeriodicCharge(p: PeriodicEntity, today: LocalDate): LocalDate = charge(p, lastCharge(p, today))

/**
 * Próximo cobro (el día del cobro ya cuenta como cobrado), parte que se aparta cada mes (redondeada hacia arriba para que llegue)
 * y lo apartado desde el último cobro: un mes por cada ciclo empezado, sin pasar del importe.
 */
fun periodicProgress(p: PeriodicEntity, today: LocalDate): PeriodicProgress {
    val k = lastCharge(p, today)
    val last = charge(p, k)
    val monthly = (p.amountCents + p.everyMonths - 1) / p.everyMonths
    val months = ChronoUnit.MONTHS.between(last, today) + 1
    return PeriodicProgress(charge(p, k + 1), monthly, (months * monthly).coerceAtMost(p.amountCents))
}
