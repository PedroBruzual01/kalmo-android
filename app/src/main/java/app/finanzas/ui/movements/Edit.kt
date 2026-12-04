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
    direction = when (kind) {
        Kind.TRANSFER -> m.direction
        Kind.EXPENSE -> Direction.OUT
        else -> Direction.IN
    },
)
