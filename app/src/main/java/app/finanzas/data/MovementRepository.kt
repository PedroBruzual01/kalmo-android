package app.finanzas.data

import androidx.room.withTransaction
import app.finanzas.budget.CHARGE_WINDOW_DAYS
import app.finanzas.budget.DUE_PREFIX
import app.finanzas.budget.DueCharge
import app.finanzas.budget.IncomeChoice
import app.finanzas.budget.OpenDebt
import app.finanzas.budget.matchDebt
import app.finanzas.budget.isSalaryDay
import app.finanzas.budget.linkedToCharge
import app.finanzas.budget.matchesCharge
import app.finanzas.budget.openDebts
import app.finanzas.budget.shareOf
import app.finanzas.capture.TRANSFER_WINDOW
import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.IncomeCategory
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import app.finanzas.domain.keywordCategory
import app.finanzas.domain.normalizeMerchant
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Operaciones sobre movimientos que tienen reglas de negocio (aprender categorías, descartar…). */
class MovementRepository(private val db: AppDatabase) {

    /** Hace el cambio y deja al día las nóminas que abren cada mes, si el movimiento lo era o pasa a serlo. */
    private suspend fun <T> inStep(id: Long, change: suspend () -> T): T = db.withTransaction {
        val before = db.movements().get(id)
        val result = change()
        syncSalaries(before, db.movements().get(id))
        result
    }

    private suspend fun syncSalaries(vararg touched: MovementEntity?) {
        fun day(m: MovementEntity) = m.occurredAt.atZone(ZoneId.systemDefault()).toLocalDate()
        val days = touched.filterNotNull().filter { it.incomeType == IncomeType.SALARY }.map(::day).distinct()
        if (days.isEmpty()) return
        val salaries = db.movements().all().filter { it.incomeType == IncomeType.SALARY && it.status != Status.DISCARDED }
        for (d in days) {
            val cents = salaries.filter { day(it) == d }.sumOf { it.amountCents }
            if (cents > 0 && isSalaryDay(d)) db.salaries().upsert(SalaryEntity(d, cents)) else db.salaries().delete(d)
        }
    }

    /** Confirma el movimiento y recuerda la categoría para ese comercio (la última confirmada manda). */
    suspend fun confirm(id: Long, categoryId: Long?) {
        val m = db.movements().get(id) ?: return
        val cat = categoryId ?: m.categoryId
        db.movements().update(m.copy(status = Status.CONFIRMED, categoryId = cat))
        val key = m.merchant?.let(::normalizeMerchant)
        if (!key.isNullOrEmpty() && cat != null) db.merchantRules().upsert(MerchantRuleEntity(key, cat))
    }

    /** Respuesta del usuario a "Has recibido X € · ¿Qué es?". */
    suspend fun classifyIncome(id: Long, choice: IncomeChoice, categoryId: Long?, incomeCategory: IncomeCategory? = null) = inStep(id) {
        val m = db.movements().get(id) ?: return@inStep
        db.movements().update(
            when (choice) {
                IncomeChoice.EXTRA_TO_SAVINGS -> m.copy(status = Status.CONFIRMED, kind = Kind.INCOME, incomeCategory = incomeCategory, incomeType = if (incomeCategory == IncomeCategory.SALARY) IncomeType.SALARY else IncomeType.EXTRA_SAVED)
                IncomeChoice.EXTRA_USE_THIS_MONTH -> m.copy(status = Status.CONFIRMED, kind = Kind.INCOME, incomeType = IncomeType.EXTRA_USED)
                IncomeChoice.REFUND -> m.copy(status = Status.CONFIRMED, kind = Kind.REFUND, incomeType = null, incomeCategory = null, categoryId = categoryId)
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
        account: String? = if (method == Method.CASH) Account.CASH else null, incomeCategory: IncomeCategory? = null,
    ) {
        val category = if (kind == Kind.EXPENSE) categoryId else null
        val id = db.movements().insertIgnore(
            MovementEntity(
                amountCents = amountCents, kind = kind, status = Status.CONFIRMED, categoryId = category,
                merchant = name.trim().ifEmpty { if (kind == Kind.INCOME) incomeCategory?.label ?: "Ingreso" else "Gasto" }, note = null, method = method,
                account = account,
                source = Source.MANUAL, occurredAt = at, notificationKey = null, transferPairId = null,
                incomeType = when {
                    kind != Kind.INCOME -> null
                    incomeCategory == IncomeCategory.SALARY -> IncomeType.SALARY
                    else -> IncomeType.EXTRA_SAVED
                },
                incomeCategory = incomeCategory.takeIf { kind == Kind.INCOME },
            ),
        )
        syncSalaries(db.movements().get(id))
        val key = normalizeMerchant(name)
        if (key.isNotEmpty() && category != null) db.merchantRules().upsert(MerchantRuleEntity(key, category))
    }

    /**
     * «Sí, se ha cobrado»: apunta el cobro en su día y en la cuenta elegida. Si el dinero ya constaba suelto (un gasto sin
     * identificar del mismo importe, o uno con ese nombre), se usa ese movimiento en vez de apuntar otro.
     */
    suspend fun confirmCharge(c: DueCharge, account: String, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()) = db.withTransaction {
        val category = c.categoryId ?: db.suggestCategory(c.name)
        val known = db.movements().all().filter {
            it.account == account && it.kind == Kind.EXPENSE && it.status != Status.DISCARDED &&
                it.fixedId == null && it.installmentId == null && it.periodicId == null &&
                abs(ChronoUnit.DAYS.between(c.date, it.occurredAt.atZone(zone).toLocalDate())) <= CHARGE_WINDOW_DAYS &&
                (it.status == Status.PENDING && it.amountCents == c.amountCents || matchesCharge(c.name, c.amountCents, it.merchant, it.amountCents))
        }.minByOrNull { abs(ChronoUnit.DAYS.between(c.date, it.occurredAt.atZone(zone).toLocalDate())) }
        if (known != null) db.movements().update(c.link(known).copy(status = Status.CONFIRMED, merchant = c.name, categoryId = known.categoryId ?: category))
        val id = known?.id ?: db.movements().insertIgnore(chargeMovement(c, account, category, Status.CONFIRMED, now, zone))
        if (id > 0) db.shareCharge(id)
    }

    /** Dinero que me mandan antes de que se cobre un pago compartido: espera al cobro, no es un ingreso. */
    suspend fun prepay(movementId: Long, c: DueCharge) {
        val m = db.movements().get(movementId) ?: return
        db.movements().update(c.link(m).copy(kind = Kind.REFUND, status = Status.CONFIRMED, incomeType = null, categoryId = c.categoryId, refundOfId = null, debtId = null))
    }

    /** «Este mes no»: queda descartado, así no toca el saldo y no se vuelve a preguntar. */
    suspend fun skipCharge(c: DueCharge, zone: ZoneId = ZoneId.systemDefault()) {
        db.movements().insertIgnore(chargeMovement(c, null, c.categoryId, Status.DISCARDED, Instant.now(), zone))
    }

    private fun chargeMovement(c: DueCharge, account: String?, categoryId: Long?, status: Status, now: Instant, zone: ZoneId): MovementEntity {
        // A mediodía de su día, nunca en el futuro.
        val at = minOf(now, c.date.atTime(12, 0).atZone(zone).toInstant())
        return c.link(
            MovementEntity(
                amountCents = c.amountCents, kind = Kind.EXPENSE, status = status, categoryId = categoryId, merchant = c.name, note = null,
                method = Method.TRANSFER, account = account, source = Source.MANUAL, occurredAt = at, notificationKey = c.key, transferPairId = null,
            ),
        )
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
    suspend fun saveTransfer(m: MovementEntity, from: String, to: String) = inStep(m.id) {
        require(from != to) { "Un traspaso necesita dos cuentas distintas" }
        val names = db.accounts().all().associate { it.key to it.name }
        val title = "${names[from] ?: from} → ${names[to] ?: to}"
        fun side(x: MovementEntity, direction: Direction) = x.copy(
            amountCents = m.amountCents, kind = Kind.TRANSFER, status = Status.CONFIRMED, categoryId = null, merchant = title,
            account = if (direction == Direction.OUT) from else to, direction = direction, incomeType = null, incomeCategory = null,
            fixedId = null, refundOfId = null, installmentId = null, periodicId = null, debtId = null,
        )
        val opposite = if (m.direction == Direction.OUT) Direction.IN else Direction.OUT
        val otherAccount = if (opposite == Direction.OUT) from else to
        val other = m.transferPairId?.let { db.movements().get(it) }?.takeIf { it.status != Status.DISCARDED }
            ?: looseSide(otherAccount, opposite, m.amountCents, m.occurredAt, except = m.id)
        val otherId = other?.id ?: db.movements().insertIgnore(transferSide(m.amountCents, otherAccount, opposite, m.occurredAt))
        // Si se cambió la fecha, se mueven los dos lados; si no, cada uno conserva la hora de su banco.
        val moved = db.movements().get(m.id)?.occurredAt != m.occurredAt
        val saved = other ?: db.movements().get(otherId)!!
        db.movements().update(side(saved, opposite).copy(transferPairId = m.id, occurredAt = if (moved) m.occurredAt else saved.occurredAt))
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
        if (pair.notificationKey == null && pair.source == Source.MANUAL) db.movements().delete(pair) else db.movements().update(pair.copy(transferPairId = null))
    }

    /** Guarda una edición manual: queda confirmada y, si es un gasto con comercio, enseña su categoría. */
    suspend fun saveEdit(m: MovementEntity) = inStep(m.id) {
        if (m.kind != Kind.TRANSFER) releasePair(m.id)
        val debtId = debtPaidBy(m)
        val wasLinked = db.movements().get(m.id)?.refundOfId != null
        val edited = when {
            m.kind == Kind.EXPENSE -> m
            m.kind == Kind.REFUND && debtId != null -> linkRefund(m, db.movements().get(m.refundOfId!!)!!)
            m.kind == Kind.REFUND && m.refundOfId == null && !wasLinked -> m // un adelanto sigue esperando su cobro
            else -> m.copy(fixedId = null, installmentId = null, periodicId = null)
        }
        db.movements().update(edited.copy(status = if (m.status == Status.DISCARDED) m.status else Status.CONFIRMED, debtId = debtId))
        val key = m.merchant?.let(::normalizeMerchant)
        if (m.kind == Kind.EXPENSE && !key.isNullOrEmpty() && m.categoryId != null) {
            db.merchantRules().upsert(MerchantRuleEntity(key, m.categoryId))
        }
    }

    /** Lo que pagan de un cobro compartido va unido a él, para no contarlo como dinero de más: solo se había apartado mi parte. */
    private suspend fun linkRefund(refund: MovementEntity, expense: MovementEntity): MovementEntity {
        val shared = db.sharedBy(expense) != null
        return refund.copy(fixedId = expense.fixedId.takeIf { shared }, installmentId = expense.installmentId.takeIf { shared }, periodicId = expense.periodicId.takeIf { shared })
    }

    /** Al enlazar a mano una devolución con un gasto, qué deuda de ese gasto paga (si hay alguna). */
    private suspend fun debtPaidBy(m: MovementEntity): Long? {
        if (m.kind != Kind.REFUND || m.refundOfId == null) return null
        val debts = db.debts().ofExpense(m.refundOfId)
        if (debts.any { it.id == m.debtId }) return m.debtId
        val open = openDebts(debts, db.movements().all().filter { it.id != m.id })
        return (matchDebt(open, m.merchant, m.amountCents) ?: open.singleOrNull())?.debt?.id
    }

    /** Deja las deudas de un gasto como en la hoja: las que faltan se borran; las demás conservan lo ya pagado. */
    suspend fun saveDebts(expenseId: Long, debts: List<DebtEntity>) = db.withTransaction {
        db.debts().ofExpense(expenseId).filter { old -> debts.none { it.id == old.id } }.forEach { db.debts().delete(it) }
        debts.forEach { db.debts().upsert(it) }
    }

    /** Dinero prestado: sale de la cuenta como un gasto que me deben entero. */
    suspend fun lend(person: String, cents: Long, account: String, at: Instant = Instant.now()) = db.withTransaction {
        val name = person.trim()
        val id = db.movements().insertIgnore(
            MovementEntity(
                amountCents = cents, kind = Kind.EXPENSE, status = Status.CONFIRMED, categoryId = db.categories().findByName("Otros")?.id,
                merchant = "Préstamo a $name", note = null, method = if (account == Account.CASH) Method.CASH else Method.BIZUM, account = account,
                source = Source.MANUAL, occurredAt = at, notificationKey = null, transferPairId = null,
            ),
        )
        db.debts().upsert(DebtEntity(person = name, amountCents = cents, expenseId = id))
    }

    /** Un dinero recibido era el pago de esta deuda: pasa a ser una devolución de su gasto. */
    suspend fun settle(movementId: Long, d: OpenDebt) = inStep(movementId) {
        val m = db.movements().get(movementId) ?: return@inStep
        db.movements().update(
            linkRefund(m, d.expense).copy(kind = Kind.REFUND, status = Status.CONFIRMED, incomeType = null, incomeCategory = null, categoryId = d.expense.categoryId, refundOfId = d.expense.id, debtId = d.debt.id),
        )
    }

    /** «Me ha pagado»: si el dinero ya consta sin revisar en esa cuenta se usa ese; si no, se apunta. */
    suspend fun payDebt(d: OpenDebt, cents: Long, account: String, at: Instant = Instant.now()) = db.withTransaction {
        val known = db.movements().all().filter {
            it.kind == Kind.INCOME && it.status == Status.PENDING && it.account == account && it.amountCents == cents && it.occurredAt >= d.expense.occurredAt
        }.maxByOrNull { it.occurredAt }
        val id = known?.id ?: db.movements().insertIgnore(
            MovementEntity(
                amountCents = cents, kind = Kind.REFUND, status = Status.CONFIRMED, categoryId = null, merchant = d.debt.person, note = null,
                method = if (account == Account.CASH) Method.CASH else Method.BIZUM, account = account,
                source = Source.MANUAL, occurredAt = at, notificationKey = null, transferPairId = null,
            ),
        )
        settle(id, d)
    }

    /** Un gasto sin identificar (descuadre de saldo) era un Bizum enviado: queda confirmado en «Otros»; se puede editar después. */
    suspend fun markAsBizum(id: Long) {
        val m = db.movements().get(id) ?: return
        db.movements().update(m.copy(method = Method.BIZUM, merchant = "Bizum enviado", status = Status.CONFIRMED, categoryId = m.categoryId ?: db.categories().findByName("Otros")?.id))
    }

    /** "No es un gasto": se conserva marcado como descartado para no volver a capturarlo. */
    suspend fun discard(id: Long) = inStep(id) {
        val m = db.movements().get(id) ?: return@inStep
        db.movements().update(m.copy(status = Status.DISCARDED))
        // Un traspaso son dos lados: quitar solo uno descuadraría la otra cuenta.
        m.transferPairId?.let { db.movements().get(it) }?.let { db.movements().update(it.copy(status = Status.DISCARDED)) }
    }

    /**
     * Recupera un movimiento descartado (los dos lados, si era un traspaso). Al deshacer vuelve al estado que tenía (`status`);
     * desde la lista, lo capturado vuelve al repaso, para decir qué fue, y lo escrito a mano queda confirmado.
     */
    suspend fun restore(id: Long, status: Status? = null) = inStep(id) {
        val m = db.movements().get(id)?.takeIf { it.status == Status.DISCARDED } ?: return@inStep
        // «Este mes no» (cobro sin cuenta) no era dinero movido: se borra la respuesta y se vuelve a preguntar.
        if (m.account == null && m.notificationKey?.startsWith(DUE_PREFIX) == true) return@inStep db.movements().delete(m)
        val to = status ?: if (m.source == Source.MANUAL || m.kind == Kind.TRANSFER) Status.CONFIRMED else Status.PENDING
        db.movements().update(m.copy(status = to))
        m.transferPairId?.let { db.movements().get(it) }?.let { db.movements().update(it.copy(status = to)) }
    }
}

/** Entre cuántos se paga este cobro y quién paga el resto; null si no es de un pago compartido. */
private suspend fun AppDatabase.sharedBy(charge: MovementEntity): Pair<Int, String>? = when {
    charge.fixedId != null -> fixedExpenses().all().firstOrNull { it.id == charge.fixedId }?.let { it.people to it.payer }
    charge.installmentId != null -> installments().all().firstOrNull { it.id == charge.installmentId }?.let { it.people to it.payer }
    charge.periodicId != null -> periodics().all().firstOrNull { it.id == charge.periodicId }?.let { it.people to it.payer }
    else -> null
}?.takeIf { it.first > 1 }?.let { (people, payer) -> people to (payer ?: "Los demás") }

/** Tras apuntar un cobro compartido: lo que no es mío pasa a «Me deben», y lo que ya me mandaron por adelantado lo paga. */
suspend fun AppDatabase.shareCharge(id: Long) {
    val m = movements().get(id) ?: return
    val (people, payer) = sharedBy(m) ?: return
    val old = debts().ofExpense(id).firstOrNull { it.person == payer }
    debts().upsert(DebtEntity(old?.id ?: 0, payer, m.amountCents - shareOf(m.amountCents, people), id))
    val debt = debts().ofExpense(id).first { it.person == payer }
    movements().all().filter {
        it.kind == Kind.REFUND && it.status != Status.DISCARDED && it.linkedToCharge && it.refundOfId == null &&
            it.fixedId == m.fixedId && it.installmentId == m.installmentId && it.periodicId == m.periodicId &&
            abs(ChronoUnit.DAYS.between(it.occurredAt, m.occurredAt)) <= 2 * CHARGE_WINDOW_DAYS
    }.forEach { movements().update(it.copy(refundOfId = id, debtId = debt.id, categoryId = m.categoryId)) }
}

/** Categoría sugerida para un comercio o concepto: lo que el usuario enseñó; si no, las pistas por palabras; si no, «Otros». */
suspend fun AppDatabase.suggestCategory(text: String?): Long? {
    val key = text?.let(::normalizeMerchant).orEmpty()
    if (key.isNotEmpty()) merchantRules().find(key)?.let { return it.categoryId }
    // Si el usuario renombró o archivó la categoría sugerida, mejor «Otros» que sin categoría.
    return (categories().findByName(keywordCategory(text.orEmpty())) ?: categories().findByName("Otros"))?.id
}
