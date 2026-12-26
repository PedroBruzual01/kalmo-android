package app.finanzas.data

import androidx.room.withTransaction
import app.finanzas.budget.IncomeChoice
import app.finanzas.capture.TRANSFER_WINDOW
import app.finanzas.domain.Account
import app.finanzas.domain.Direction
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

    /** Traspaso escrito a mano: sale de una cuenta y entra en otra. Si un lado ya se capturó suelto, se usa ese. */
    suspend fun addTransfer(cents: Long, from: String, to: String, at: Instant = Instant.now()) = db.withTransaction {
        val out = looseSide(from, Direction.OUT, cents, at, except = 0)
            ?: db.movements().get(db.movements().insertIgnore(transferSide(cents, from, Direction.OUT, at)))!!
        saveTransfer(out, from, to)
    }

    /**
     * Convierte `m` (con lo ya editado) en un traspaso y deja apuntado el otro lado en la otra cuenta:
     * actualiza su pareja si la tiene, usa un movimiento suelto que encaje o la crea. Así cuadran los dos saldos.
     */
    suspend fun saveTransfer(m: MovementEntity, from: String, to: String) = db.withTransaction {
        require(from != to) { "Un traspaso necesita dos cuentas distintas" }
        val names = db.accounts().all().associate { it.key to it.name }
        val title = "${names[from] ?: from} → ${names[to] ?: to}"
        fun side(x: MovementEntity, direction: Direction) = x.copy(
            amountCents = m.amountCents, kind = Kind.TRANSFER, status = Status.CONFIRMED, categoryId = null, merchant = title,
            account = if (direction == Direction.OUT) from else to, direction = direction, incomeType = null,
            fixedId = null, refundOfId = null, installmentId = null, periodicId = null,
        )
        val opposite = if (m.direction == Direction.OUT) Direction.IN else Direction.OUT
        val otherAccount = if (opposite == Direction.OUT) from else to
        val other = m.transferPairId?.let { db.movements().get(it) }?.takeIf { it.status != Status.DISCARDED }
            ?: looseSide(otherAccount, opposite, m.amountCents, m.occurredAt, except = m.id)
        val otherId = other?.id ?: db.movements().insertIgnore(transferSide(m.amountCents, otherAccount, opposite, m.occurredAt))
        val saved = other ?: db.movements().get(otherId)!!
        db.movements().update(side(saved, opposite).copy(transferPairId = m.id))
        db.movements().update(side(m, m.direction).copy(transferPairId = otherId))
    }

    private suspend fun looseSide(account: String, direction: Direction, cents: Long, at: Instant, except: Long) =
        db.movements().looseTransferSide(account, direction, cents, at.minus(TRANSFER_WINDOW), at.plus(TRANSFER_WINDOW), except)

    private fun transferSide(cents: Long, account: String, direction: Direction, at: Instant) = MovementEntity(
        amountCents = cents, kind = Kind.TRANSFER, status = Status.CONFIRMED, categoryId = null, merchant = null, note = null,
        method = Method.TRANSFER, account = account, source = Source.MANUAL, occurredAt = at, notificationKey = null,
        transferPairId = null, direction = direction,
    )

    /** Al dejar de ser traspaso, el otro lado desaparece si lo puso la app; si lo dijo el banco, se queda suelto. */
    private suspend fun releasePair(id: Long) {
        val pair = db.movements().get(id)?.transferPairId?.let { db.movements().get(it) } ?: return
        db.movements().update(if (pair.notificationKey == null && pair.source == Source.MANUAL) pair.copy(status = Status.DISCARDED) else pair.copy(transferPairId = null))
    }

    /** Guarda una edición manual: queda confirmada y, si es un gasto con comercio, enseña su categoría. */
    suspend fun saveEdit(m: MovementEntity) {
        if (m.kind != Kind.TRANSFER) releasePair(m.id)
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
        // Un traspaso son dos lados: quitar solo uno descuadraría la otra cuenta.
        m.transferPairId?.let { db.movements().get(it) }?.let { db.movements().update(it.copy(status = Status.DISCARDED)) }
    }
}

/** Categoría sugerida para un comercio o concepto: lo que el usuario enseñó; si no, las pistas por palabras; si no, «Otros». */
suspend fun AppDatabase.suggestCategory(text: String?): Long? {
    val key = text?.let(::normalizeMerchant).orEmpty()
    if (key.isNotEmpty()) merchantRules().find(key)?.let { return it.categoryId }
    // Si el usuario renombró o archivó la categoría sugerida, mejor «Otros» que sin categoría.
    return (categories().findByName(keywordCategory(text.orEmpty())) ?: categories().findByName("Otros"))?.id
}
