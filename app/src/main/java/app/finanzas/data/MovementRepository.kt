package app.finanzas.data

import app.finanzas.domain.normalizeMerchant
import app.finanzas.domain.Status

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

    /** "No es un gasto": se conserva marcado como descartado para no volver a capturarlo. */
    suspend fun discard(id: Long) {
        val m = db.movements().get(id) ?: return
        db.movements().update(m.copy(status = Status.DISCARDED))
    }
}
