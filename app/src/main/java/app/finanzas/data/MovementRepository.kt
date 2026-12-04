package app.finanzas.data

import app.finanzas.budget.IncomeChoice
import app.finanzas.domain.Account
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import app.finanzas.domain.normalizeMerchant
import app.finanzas.entry.EntryDraft
import java.time.Instant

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

    /** Guarda lo escrito en el registro rápido. Un ingreso manual va al ahorro por defecto, como los extras. */
    suspend fun addManual(drafts: List<EntryDraft>, kind: Kind, at: Instant = Instant.now()) {
        for (d in drafts) {
            val categoryId = if (kind == Kind.EXPENSE) db.categories().findByName(d.categoryName)?.id else null
            db.movements().insertIgnore(
                MovementEntity(
                    amountCents = d.amountCents, kind = kind, status = Status.CONFIRMED, categoryId = categoryId,
                    merchant = d.name, note = null, method = d.method,
                    account = if (d.method == Method.CASH) Account.CASH else null,
                    source = Source.MANUAL, occurredAt = at, notificationKey = null, transferPairId = null,
                    incomeType = if (kind == Kind.INCOME) IncomeType.EXTRA_SAVED else null,
                ),
            )
        }
    }

    /** Guarda una edición manual: queda confirmada y, si es un gasto con comercio, enseña su categoría. */
    suspend fun saveEdit(m: MovementEntity) {
        db.movements().update(m.copy(status = if (m.status == Status.DISCARDED) m.status else Status.CONFIRMED))
        val key = m.merchant?.let(::normalizeMerchant)
        if (m.kind == Kind.EXPENSE && !key.isNullOrEmpty() && m.categoryId != null) {
            db.merchantRules().upsert(MerchantRuleEntity(key, m.categoryId))
        }
    }

    /** "No es un gasto": se conserva marcado como descartado para no volver a capturarlo. */
    suspend fun discard(id: Long) {
        val m = db.movements().get(id) ?: return
        db.movements().update(m.copy(status = Status.DISCARDED))
    }
}
