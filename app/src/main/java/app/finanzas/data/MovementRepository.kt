package app.finanzas.data

import app.finanzas.budget.IncomeChoice
import app.finanzas.domain.Account
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import app.finanzas.domain.keywordCategory
import app.finanzas.domain.normalizeMerchant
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

    /**
     * Guarda un gasto o ingreso escrito a mano. Un ingreso manual va al ahorro por defecto, como los extras.
     * La categoría elegida para un gasto se recuerda para ese concepto (la próxima vez se sugiere sola).
     */
    suspend fun addManual(
        name: String, amountCents: Long, method: Method, categoryId: Long?, kind: Kind, at: Instant = Instant.now(),
        account: String? = if (method == Method.CASH) Account.CASH else null,
    ) {
        val category = if (kind == Kind.EXPENSE) categoryId else null
        db.movements().insertIgnore(
            MovementEntity(
                amountCents = amountCents, kind = kind, status = Status.CONFIRMED, categoryId = category,
                merchant = name.trim().ifEmpty { if (kind == Kind.INCOME) "Ingreso" else "Gasto" }, note = null, method = method,
                account = account,
                source = Source.MANUAL, occurredAt = at, notificationKey = null, transferPairId = null,
                incomeType = if (kind == Kind.INCOME) IncomeType.EXTRA_SAVED else null,
            ),
        )
        val key = normalizeMerchant(name)
        if (key.isNotEmpty() && category != null) db.merchantRules().upsert(MerchantRuleEntity(key, category))
    }

    /** Guarda una edición manual: queda confirmada y, si es un gasto con comercio, enseña su categoría. */
    suspend fun saveEdit(m: MovementEntity) {
        db.movements().update(m.copy(status = if (m.status == Status.DISCARDED) m.status else Status.CONFIRMED))
        val key = m.merchant?.let(::normalizeMerchant)
        if (m.kind == Kind.EXPENSE && !key.isNullOrEmpty() && m.categoryId != null) {
            db.merchantRules().upsert(MerchantRuleEntity(key, m.categoryId))
        }
    }

    /** Un gasto sin identificar (descuadre de saldo) era un Bizum enviado: queda confirmado en «Otros»; se puede editar después. */
    suspend fun markAsBizum(id: Long) {
        val m = db.movements().get(id) ?: return
        db.movements().update(m.copy(method = Method.BIZUM, merchant = "Bizum enviado", status = Status.CONFIRMED, categoryId = m.categoryId ?: db.categories().findByName("Otros")?.id))
    }

    /** "No es un gasto": se conserva marcado como descartado para no volver a capturarlo. */
    suspend fun discard(id: Long) {
        val m = db.movements().get(id) ?: return
        db.movements().update(m.copy(status = Status.DISCARDED))
    }
}

/** Categoría sugerida para un comercio o concepto: lo que el usuario enseñó; si no, las pistas por palabras; si no, «Otros». */
suspend fun AppDatabase.suggestCategory(text: String?): Long? {
    val key = text?.let(::normalizeMerchant).orEmpty()
    if (key.isNotEmpty()) merchantRules().find(key)?.let { return it.categoryId }
    // Si el usuario renombró o archivó la categoría sugerida, mejor «Otros» que sin categoría.
    return (categories().findByName(keywordCategory(text.orEmpty())) ?: categories().findByName("Otros"))?.id
}
