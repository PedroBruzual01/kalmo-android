package app.finanzas.ui.movements

import app.finanzas.data.MovementEntity
import app.finanzas.domain.Direction
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind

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
): MovementEntity = m.copy(
    amountCents = cents,
    merchant = name.ifBlank { null },
    note = note?.ifBlank { null },
    kind = kind,
    categoryId = if (kind == Kind.INCOME || kind == Kind.TRANSFER) null else categoryId,
    incomeType = when {
        kind != Kind.INCOME -> null
        m.incomeType == IncomeType.SALARY -> IncomeType.SALARY
        useThisMonth -> IncomeType.EXTRA_USED
        else -> IncomeType.EXTRA_SAVED
    },
    transferPairId = if (kind == Kind.TRANSFER) m.transferPairId else null,
    refundOfId = if (kind == Kind.REFUND) refundOfId else null,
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
    Kind.REFUND -> m.refundOfId?.let { id -> all.firstOrNull { it.id == id }?.merchant }?.let { "de $it" }
    else -> null
}
