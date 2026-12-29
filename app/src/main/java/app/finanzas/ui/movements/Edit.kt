package app.finanzas.ui.movements

import app.finanzas.budget.linkedToCharge
import app.finanzas.budget.shareOf
import app.finanzas.data.DebtEntity
import app.finanzas.data.MovementEntity
import app.finanzas.domain.Direction
import app.finanzas.domain.IncomeCategory
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.formatEuros
import app.finanzas.domain.parseEuroAmount
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Aplica lo editado en la hoja a un movimiento. Un traspaso guardado sin cambiar el tipo sigue siendo traspaso. */
fun editedMovement(
    m: MovementEntity,
    kind: Kind,
    cents: Long,
    name: String,
    note: String?,
    categoryId: Long?,
    useThisMonth: Boolean,
    refundOfId: Long? = m.refundOfId,
    split: Map<Long, Long> = m.split,
    incomeCategory: IncomeCategory? = m.shownIncome,
): MovementEntity = m.copy(
    amountCents = cents,
    merchant = name.ifBlank { null },
    note = note?.ifBlank { null },
    kind = kind,
    categoryId = if (kind == Kind.INCOME || kind == Kind.TRANSFER) null else categoryId,
    incomeType = when {
        kind != Kind.INCOME -> null
        incomeCategory == IncomeCategory.SALARY -> IncomeType.SALARY
        useThisMonth -> IncomeType.EXTRA_USED
        else -> IncomeType.EXTRA_SAVED
    },
    incomeCategory = if (kind == Kind.INCOME) incomeCategory else null,
    transferPairId = if (kind == Kind.TRANSFER) m.transferPairId else null,
    refundOfId = if (kind == Kind.REFUND) refundOfId else null,
    split = if (kind == Kind.EXPENSE) split else emptyMap(),
    direction = when (kind) {
        Kind.TRANSFER -> m.direction
        Kind.EXPENSE -> Direction.OUT
        else -> Direction.IN
    },
)

/** Lo que de verdad pagaste de un gasto: su importe menos las devoluciones enlazadas. Null si no tiene ninguna. */
fun yourShare(expense: MovementEntity, all: List<MovementEntity>): Long? {
    val back = all.filter { it.refundOfId == expense.id && it.kind == Kind.REFUND && it.status != app.finanzas.domain.Status.DISCARDED }
    return if (back.isEmpty()) null else expense.amountCents - back.sumOf { it.amountCents }
}

/** Texto extra de la fila: en un gasto con devoluciones, tu parte; en una devolución enlazada, de qué gasto es. */
fun refundDetail(m: MovementEntity, all: List<MovementEntity>): String? = when (m.kind) {
    Kind.EXPENSE -> yourShare(m, all)?.let { "tu parte ${app.finanzas.domain.formatEuros(it)}" }
    Kind.REFUND -> m.refundOfId?.let { id -> all.firstOrNull { it.id == id }?.merchant }?.let { "de $it" } ?: "por adelantado".takeIf { m.refundOfId == null && m.linkedToCharge }
    else -> null
}

/** El mismo momento en otro día: conserva la hora, para que no cambie el orden, y nunca queda en el futuro. */
fun movedTo(at: Instant, date: LocalDate, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Instant {
    val old = at.atZone(zone)
    return if (old.toLocalDate() == date) at else minOf(now, date.atTime(old.toLocalTime()).atZone(zone).toInstant())
}

/** Las partes escritas en la hoja (categoría → importe), o null si falta alguna o no dejan nada para la categoría principal. */
fun splitOf(totalCents: Long, parts: List<Pair<Long, String>>): Map<Long, Long>? {
    val split = parts.associate { (id, text) -> id to (parseEuroAmount(text) ?: 0L) }
    return split.takeIf { s -> s.values.all { it > 0 } && (s.isEmpty() || s.values.sum() < totalCents) }
}

/** Nombre de un movimiento en las listas: un ingreso sin concepto se llama como su tipo («Nómina»). */
fun movementTitle(m: MovementEntity): String = m.merchant ?: m.shownIncome?.label ?: "Sin concepto"

/** "Supermercado", o "Supermercado + Ropa" si la compra está repartida. */
fun categoryLabel(m: MovementEntity, names: Map<Long, String>): String? =
    (listOfNotNull(m.categoryId) + m.split.keys).mapNotNull { names[it] }.joinToString(" + ").ifEmpty { null }

/** Una fila de «Me deben» en la hoja, con el importe tal como se escribe. */
data class DebtDraft(val id: Long = 0, val person: String = "", val amount: String = "")

/** Las deudas escritas, o null si falta un nombre o un importe, o si entre todos deben más que el gasto. */
fun debtsOf(totalCents: Long, expenseId: Long, drafts: List<DebtDraft>): List<DebtEntity>? {
    val rows = drafts.map { DebtEntity(it.id, it.person.trim(), parseEuroAmount(it.amount) ?: 0, expenseId) }
    if (rows.any { it.amountCents <= 0 }) return null
    // Quien paga por varios aparece varias veces: es una sola deuda.
    val debts = rows.groupBy { it.person.lowercase() }.values.map { same -> (same.firstOrNull { it.id != 0L } ?: same.first()).copy(amountCents = same.sumOf { it.amountCents }) }
    return debts.takeIf { ds -> ds.all { it.person.isNotEmpty() && it.amountCents > 0 } && ds.sumOf { it.amountCents } <= totalCents }
}

/** Divide el gasto entre `people` a partes iguales: una fila por cada uno de los demás, conservando los nombres ya puestos. */
fun splitEvenly(totalCents: Long, people: Int, drafts: List<DebtDraft>): List<DebtDraft> {
    val others = people - 1
    val owed = totalCents - shareOf(totalCents, people)
    return List(others) { i ->
        (drafts.getOrNull(i) ?: DebtDraft()).copy(amount = formatEuros(owed / others + if (i < owed % others) 1 else 0).removeSuffix(" €"))
    }
}
