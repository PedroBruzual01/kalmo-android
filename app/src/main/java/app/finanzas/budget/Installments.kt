package app.finanzas.budget

import app.finanzas.data.InstallmentEntity
import app.finanzas.domain.stripAccents
import java.time.LocalDate
import kotlin.math.abs

data class InstallmentProgress(
    val paid: Int,
    val count: Int,
    val nextDue: LocalDate?,
    val remainingCents: Long,
    val interestCents: Long,
) {
    val fraction: Float get() = if (count > 0) paid.toFloat() / count else 1f
    val finished: Boolean get() = paid >= count
}

/** Día de cobro de la cuota `n` (1 = la primera). Se cuenta desde la primera para no perder el 31 tras febrero. */
fun installmentDue(i: InstallmentEntity, n: Int): LocalDate = i.firstDate.plusMonths((n - 1).toLong())

/** Cuotas pagadas (las que ya llegaron a su día), próximo cobro, lo que queda y los intereses. */
fun installmentProgress(i: InstallmentEntity, today: LocalDate): InstallmentProgress {
    val paid = (1..i.count).count { !installmentDue(i, it).isAfter(today) }
    return InstallmentProgress(
        paid = paid,
        count = i.count,
        nextDue = if (paid < i.count) installmentDue(i, paid + 1) else null,
        remainingCents = (i.count - paid) * i.installmentCents,
        interestCents = (i.count * i.installmentCents - i.totalCents).coerceAtLeast(0),
    )
}

/** Cuotas que se cobran dentro del ciclo: se apartan de «te quedan» como un gasto fijo. */
fun installmentsDueIn(installments: List<InstallmentEntity>, cycle: CycleRange): Long =
    installments.sumOf { i -> (1..i.count).count { installmentDue(i, it) in cycle } * i.installmentCents }

/** El comercio del cargo contiene la primera palabra del nombre y el importe es el de la cuota (±10 %). */
fun matchesInstallment(i: InstallmentEntity, merchant: String?, amountCents: Long): Boolean = matchesCharge(i.name, i.installmentCents, merchant, amountCents)

/** Cargo de algo apuntado por su nombre: el comercio contiene su primera palabra (3+ letras) y el importe cuadra (±10 %). */
fun matchesCharge(name: String, expectedCents: Long, merchant: String?, amountCents: Long): Boolean {
    val word = stripAccents(name.trim().substringBefore(' ').lowercase())
    if (merchant == null || word.length < 3) return false
    return word in stripAccents(merchant.lowercase()) && abs(amountCents - expectedCents) <= expectedCents / 10
}

/** "5/1/2027", "05-01-27" → fecha; null si no es una fecha válida. */
fun parseDayMonthYear(s: String): LocalDate? {
    val parts = s.trim().split('/', '-', '.')
    if (parts.size != 3) return null
    val (d, m, y) = parts.map { it.toIntOrNull() ?: return null }
    return runCatching { LocalDate.of(if (y < 100) 2000 + y else y, m, d) }.getOrNull()
}

fun formatDayMonthYear(d: LocalDate): String = "${d.dayOfMonth}/${d.monthValue}/${d.year}"
