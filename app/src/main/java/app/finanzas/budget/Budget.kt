package app.finanzas.budget

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class BudgetInput(
    val salaryCents: Long,
    /** Ingresos extra que el usuario decidió "usar este mes" (por defecto van al ahorro y no suman). */
    val extrasUsedCents: Long,
    val fixedCents: Long,
    val piggyMonthlyCents: Long,
    val savingsCents: Long,
    /** Gastos confirmados + pendientes: el dinero ya salió aunque falte revisar la categoría. */
    val expensesCents: Long,
    val refundsCents: Long,
    val today: LocalDate,
    val cycle: CycleRange,
)

data class BudgetSummary(
    val availableCents: Long,
    val spentCents: Long,
    val remainingCents: Long,
    val perDayCents: Long,
    val daysLeft: Int,
    val progress: Float,
)

/** "Te quedan" = (nómina + extras usados − fijos − huchas − ahorro) − gastado. */
fun summarize(input: BudgetInput): BudgetSummary = with(input) {
    val available = salaryCents + extrasUsedCents - fixedCents - piggyMonthlyCents - savingsCents
    val spent = (expensesCents - refundsCents).coerceAtLeast(0)
    val remaining = available - spent
    val daysLeft = (ChronoUnit.DAYS.between(today, cycle.endInclusive) + 1).coerceAtLeast(1).toInt()
    val perDay = if (remaining > 0) remaining / daysLeft else 0
    val progress = when {
        available <= 0 -> if (spent > 0) 1f else 0f
        else -> (spent.toFloat() / available).coerceIn(0f, 1f)
    }
    BudgetSummary(available, spent, remaining, perDay, daysLeft, progress)
}
