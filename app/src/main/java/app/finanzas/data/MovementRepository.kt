package app.finanzas.data

import app.finanzas.budget.IncomeChoice
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import app.finanzas.domain.normalizeMerchant

/** Operaciones sobre movimientos que tienen reglas de negocio (aprender categorías, descartar…). */
class MovementRepository(private val db: AppDatabase) {

    /** Confirma el movimiento y recuerda la categoría para ese comercio (la última confirmada manda). */
    suspend fun confirm(id: Long, categoryId: Long?) {
        val m = db.movements().get(id) ?: return
        val cat = categoryId ?: m.categoryId
        db.movements().update(m.copy(status = Status.CONFIRMED, categoryId = cat))
        val key = m.merchant?.let(::normalizeMerchant)
        if (!key.isNullOrEmpty() && cat != null) db.merchantRules().upsert(MerchantRuleEntity(key, cat))
    }

    /** Respuesta del usuario a "Has recibido X € · ¿Qué es?". */
    suspend fun classifyIncome(id: Long, choice: IncomeChoice, categoryId: Long?) {
        val m = db.movements().get(id) ?: return
        db.movements().update(
            when (choice) {
                IncomeChoice.EXTRA_TO_SAVINGS -> m.copy(status = Status.CONFIRMED, kind = Kind.INCOME, incomeType = IncomeType.EXTRA_SAVED)
                IncomeChoice.EXTRA_USE_THIS_MONTH -> m.copy(status = Status.CONFIRMED, kind = Kind.INCOME, incomeType = IncomeType.EXTRA_USED)
                IncomeChoice.REFUND -> m.copy(status = Status.CONFIRMED, kind = Kind.REFUND, incomeType = null, categoryId = categoryId)
                IncomeChoice.IGNORE -> m.copy(status = Status.DISCARDED)
            },
        )
    }

    /** "No es un gasto": se conserva marcado como descartado para no volver a capturarlo. */
    suspend fun discard(id: Long) {
        val m = db.movements().get(id) ?: return
        db.movements().update(m.copy(status = Status.DISCARDED))
    }
}
