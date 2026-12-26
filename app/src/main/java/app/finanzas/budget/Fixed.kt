package app.finanzas.budget

import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.MovementEntity
import app.finanzas.domain.Kind
import app.finanzas.domain.stripAccents
import java.time.LocalDate
import kotlin.math.abs

enum class FixedStatus { PAID, PENDING }

/** El comercio contiene la palabra clave del fijo y el importe varía como mucho un 10 %. */
fun matchesFixed(f: FixedExpenseEntity, merchant: String?, amountCents: Long): Boolean {
    if (merchant == null || f.matchKeyword.isBlank()) return false
    val keyOk = stripAccents(f.matchKeyword.lowercase()) in stripAccents(merchant.lowercase())
    return keyOk && abs(amountCents - f.amountCents) <= f.amountCents / 10
}

/** Fecha de cobro del fijo dentro del ciclo (el ciclo cruza dos meses). */
fun dueDate(f: FixedExpenseEntity, cycle: CycleRange): LocalDate {
    val inStartMonth = cycle.start.withDayOfMonth(minOf(f.dayOfMonth, cycle.start.lengthOfMonth()))
    if (!inStartMonth.isBefore(cycle.start)) return inStartMonth
    val next = cycle.start.plusMonths(1)
    return next.withDayOfMonth(minOf(f.dayOfMonth, next.lengthOfMonth()))
}

/** Pagado si se detectó el cargo; si el banco no avisa, se da por pagado al llegar su día. */
fun fixedStatus(f: FixedExpenseEntity, cycle: CycleRange, cycleMovements: List<MovementEntity>, today: LocalDate): FixedStatus =
    if (cycleMovements.any { it.fixedId == f.id && it.kind == Kind.EXPENSE } || !today.isBefore(dueDate(f, cycle))) FixedStatus.PAID else FixedStatus.PENDING
