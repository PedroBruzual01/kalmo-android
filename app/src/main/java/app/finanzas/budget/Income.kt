package app.finanzas.budget

import app.finanzas.data.AppDatabase
import app.finanzas.data.MovementEntity
import app.finanzas.data.SalaryEntity
import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Lo que el usuario contesta al recibir dinero que no es la nómina. */
enum class IncomeChoice { EXTRA_TO_SAVINGS, EXTRA_USE_THIS_MONTH, REFUND, IGNORE }

private const val SALARY_TOLERANCE = 0.15

/** La nómina llega a la cuenta marcada para ello (Revolut de serie) y se parece (±15 %) al sueldo aproximado configurado. */
fun looksLikeSalary(account: String?, direction: Direction, amountCents: Long, salaryApproxCents: Long, salaryAccount: String? = Account.REVOLUT): Boolean =
    direction == Direction.IN && account != null && account == salaryAccount && salaryApproxCents > 0 &&
        abs(amountCents - salaryApproxCents) <= salaryApproxCents * SALARY_TOLERANCE

/** Reduce los movimientos del ciclo a las cifras que necesita "te quedan". */
fun aggregate(
    movements: List<MovementEntity>,
    fixedCents: Long,
    piggyCents: Long,
    savingsCents: Long,
    today: LocalDate,
    cycle: CycleRange,
): BudgetInput {
    val live = movements.filter { it.status != Status.DISCARDED }
    fun sum(pred: (MovementEntity) -> Boolean) = live.filter(pred).sumOf { it.amountCents }
    return BudgetInput(
        salaryCents = sum { it.kind == Kind.INCOME && it.incomeType == IncomeType.SALARY },
        extrasUsedCents = sum { it.kind == Kind.INCOME && it.incomeType == IncomeType.EXTRA_USED },
        fixedCents = fixedCents,
        piggyMonthlyCents = piggyCents,
        savingsCents = savingsCents,
        expensesCents = sum { it.kind == Kind.EXPENSE && it.fixedId == null && it.installmentId == null && it.periodicId == null },
        refundsCents = sum { it.kind == Kind.REFUND && !it.linkedToCharge },
        today = today,
        cycle = cycle,
    )
}

/**
 * Una compra repartida, vista como una por categoría (el mismo movimiento con la parte de cada una); las demás, tal cual.
 * Si las partes ya no caben en el importe, cuenta entera en su categoría principal.
 */
fun MovementEntity.byCategory(): List<MovementEntity> {
    val rest = amountCents - split.values.sum()
    if (split.isEmpty() || rest <= 0) return listOf(this)
    return listOf(copy(amountCents = rest, split = emptyMap())) + split.map { (id, cents) -> copy(categoryId = id, amountCents = cents, split = emptyMap()) }
}

/** Cada devolución enlazada, en la categoría del gasto que devuelve (`all` lo incluye aunque sea de otro periodo). */
fun List<MovementEntity>.refundsLikeTheirExpense(all: List<MovementEntity> = this): List<MovementEntity> = map { m ->
    val expense = if (m.kind == Kind.REFUND && m.refundOfId != null) all.firstOrNull { it.id == m.refundOfId } else null
    if (expense?.categoryId != null && expense.split.isEmpty()) m.copy(categoryId = expense.categoryId) else m
}

/** Gasto variable neto por categoría, para los límites: sin fijos, aplazados ni periódicos, que ya se apartan solos. */
fun spentByCategory(movements: List<MovementEntity>): Map<Long?, Long> =
    netByCategory(movements.filter { it.fixedId == null && it.installmentId == null && it.periodicId == null })

/** Todo el gasto neto por categoría (gastos − devoluciones), nunca negativo. */
fun netByCategory(movements: List<MovementEntity>): Map<Long?, Long> =
    movements.filter { it.status != Status.DISCARDED && (it.kind == Kind.EXPENSE || it.kind == Kind.REFUND) }
        .flatMap { it.byCategory() }
        .groupBy { it.categoryId }
        .mapValues { (_, ms) ->
            ms.sumOf { if (it.kind == Kind.EXPENSE) it.amountCents else -it.amountCents }.coerceAtLeast(0)
        }

/** Reconoce la nómina sin preguntar; el resto de ingresos se le preguntan al usuario. */
class IncomeClassifier(private val db: AppDatabase, private val salaryApproxCents: suspend () -> Long) {
    suspend fun autoClassify(m: MovementEntity): Boolean {
        val salaryAccount = db.accounts().all().firstOrNull { it.salary }?.key
        if (!looksLikeSalary(m.account, m.direction, m.amountCents, salaryApproxCents(), salaryAccount)) return false
        val date = m.occurredAt.atZone(ZoneId.systemDefault()).toLocalDate()
        // Fuera de la ventana de cobro, o con una nómina ya en este ciclo, se pregunta: puede ser una paga extra.
        if (!isSalaryDay(date)) return false
        if (db.salaries().all().any { !it.date.isAfter(date) && ChronoUnit.DAYS.between(it.date, date) < 20 }) return false
        db.movements().update(m.copy(status = Status.CONFIRMED, incomeType = IncomeType.SALARY))
        db.salaries().upsert(SalaryEntity(m.occurredAt.atZone(ZoneId.systemDefault()).toLocalDate(), m.amountCents))
        return true
    }
}
