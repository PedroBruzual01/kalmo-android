package app.finanzas.ui.home

import app.finanzas.budget.BudgetSummary
import app.finanzas.budget.CycleRange
import app.finanzas.budget.DueCharge
import app.finanzas.budget.dueCharges
import app.finanzas.budget.aggregate
import app.finanzas.budget.currentCycle
import app.finanzas.budget.limitProgress
import app.finanzas.budget.mineCents
import app.finanzas.budget.spentByCategory
import app.finanzas.budget.summarize
import app.finanzas.budget.AccountBalance
import app.finanzas.budget.accountBalances
import app.finanzas.data.AccountEntity
import app.finanzas.data.CategoryEntity
import app.finanzas.data.CategoryLimitEntity
import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.MovementEntity
import app.finanzas.data.PiggyBankEntity
import app.finanzas.data.SalaryEntity
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import java.time.LocalDate
import java.time.ZoneId

data class HomeInputs(
    val movements: List<MovementEntity>,
    val salaries: List<SalaryEntity>,
    val fixed: List<FixedExpenseEntity>,
    val piggies: List<PiggyBankEntity>,
    val limits: List<CategoryLimitEntity>,
    val categories: List<CategoryEntity>,
    val savingsCents: Long,
    val salaryApproxCents: Long,
    val today: LocalDate,
    val zone: ZoneId = ZoneId.systemDefault(),
    val accounts: List<AccountEntity> = emptyList(),
    val installments: List<app.finanzas.data.InstallmentEntity> = emptyList(),
    val periodics: List<app.finanzas.data.PeriodicEntity> = emptyList(),
    /** Movimientos unidos a un fijo, aplazado o pago periódico, también los descartados. */
    val linkedCharges: List<MovementEntity> = emptyList(),
)

data class HomeState(
    val summary: BudgetSummary,
    val cycle: CycleRange,
    val pending: List<MovementEntity>,
    val today: List<MovementEntity>,
    val warnings: List<String>,
    /** Saldo de cada cuenta con saldo conocido; vacío si el usuario aún no ha puesto ninguno. */
    val balances: List<AccountBalance> = emptyList(),
    /** Lo fijo del mes por partes ("Fijos", "Aplazados"…), solo las que tienen importe. */
    val commitments: List<Pair<String, Long>> = emptyList(),
    /** Cobros cuyo día ya llegó y que no constan: se pregunta en el repaso. */
    val charges: List<DueCharge> = emptyList(),
) {
    val totalCents: Long get() = balances.sumOf { it.cents }
    val committedCents: Long get() = commitments.sumOf { it.second }
}

fun MovementEntity.localDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate = occurredAt.atZone(zone).toLocalDate()

/** Todo lo que muestra la portada, calculado sin tocar Android (se prueba en HomeStateTest). */
fun buildHomeState(i: HomeInputs): HomeState {
    val cycle = currentCycle(i.today, i.salaries.map { it.date })
    val inCycle = i.movements.filter { it.localDate(i.zone) in cycle }
    val commitments = listOf(
        "Fijos" to i.fixed.sumOf { it.mineCents },
        "Aplazados" to app.finanzas.budget.installmentsDueIn(i.installments, cycle),
        "Cada X meses" to i.periodics.sumOf { app.finanzas.budget.periodicProgress(it, i.today).monthlyCents },
        "Huchas" to i.piggies.sumOf { it.monthlyCents },
        "Ahorro" to i.savingsCents,
    ).filter { it.second > 0 }
    fun part(name: String) = commitments.firstOrNull { it.first == name }?.second ?: 0L
    var input = aggregate(
        inCycle,
        fixedCents = part("Fijos") + part("Aplazados"),
        piggyCents = part("Cada X meses") + part("Huchas"),
        savingsCents = i.savingsCents,
        today = i.today,
        cycle = cycle,
    )
    // Hasta que llega la nómina, se usa el sueldo aproximado para que "te quedan" no salga negativo.
    if (input.salaryCents == 0L) input = input.copy(salaryCents = i.salaryApproxCents)

    val byCat = spentByCategory(inCycle)
    val names = i.categories.associate { it.id to it.name }
    val warnings = i.limits.mapNotNull { l ->
        val spent = byCat[l.categoryId] ?: 0
        val pct = if (l.limitCents > 0) (spent * 100 / l.limitCents).toInt() else 0
        if (limitProgress(l.limitCents, spent) >= 0.8f) "${names[l.categoryId] ?: "Categoría"}: $pct % del límite del mes" else null
    }
    return HomeState(
        summary = summarize(input),
        cycle = cycle,
        pending = i.movements.filter { it.status == Status.PENDING }.sortedByDescending { it.occurredAt },
        today = i.movements.filter { it.localDate(i.zone) == i.today && it.status != Status.DISCARDED && it.kind != Kind.TRANSFER }
            .sortedByDescending { it.occurredAt },
        warnings = warnings,
        balances = accountBalances(i.accounts, i.movements),
        commitments = commitments,
        charges = dueCharges(i.fixed, i.installments, i.periodics, i.linkedCharges, i.today, i.zone),
    )
}
