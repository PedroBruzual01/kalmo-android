package app.finanzas.capture

import app.finanzas.budget.matchesFixed
import app.finanzas.data.AppDatabase
import app.finanzas.data.MovementEntity
import app.finanzas.data.RawNotificationEntity
import app.finanzas.data.shareCharge
import app.finanzas.data.suggestCategory
import app.finanzas.domain.Direction
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Status
import app.finanzas.domain.normalizeMerchant
import app.finanzas.domain.stripAccents
import app.finanzas.domain.Source
import java.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** La clave de Android del aviso, sin la huella del texto que añade CaptureService (la clave de Android ya contiene '|'). */
fun noticeId(key: String): String = key.substringBeforeLast('|')

/** Los bancos separan el importe del € con espacios que no se parten: aquí pasan a ser normales. */
private fun plainSpaces(s: String) = s.replace('\u00A0', ' ').replace('\u202F', ' ')

typealias NotificationParser = (pkg: String, title: String, text: String, postedAt: Instant, key: String) -> ParsedEvent?

/** Lo que el canal de captura necesita mostrar al usuario. La implementación real usa notificaciones de Android. */
interface Notifier {
    suspend fun paymentCaptured(m: MovementEntity)
    suspend fun incomeCaptured(m: MovementEntity)
    /** Falta dinero en una cuenta según su saldo y no hubo aviso del gasto (`m` es el gasto sin identificar). */
    suspend fun unexplained(m: MovementEntity, accountName: String) {}
    fun cancel(movementId: Long)
}

/**
 * Convierte cada notificación vigilada en, como mucho, un movimiento:
 * guarda siempre el texto en bruto → interpreta → fusiona duplicados → empareja traspasos → avisa.
 */
class CapturePipeline(
    private val db: AppDatabase,
    private val notifier: Notifier,
    private val parse: NotificationParser,
    /** Clasificación de ingresos (nómina, extra…) — la aporta la Tarea 7. Devuelve true si ya lo resolvió. */
    private val classifyIncome: suspend (MovementEntity) -> Boolean = { false },
) {
    // Wallet y el banco avisan casi a la vez: se procesan de uno en uno para que la fusión vea el anterior.
    private val lock = Mutex()

    suspend fun onNotification(pkg: String, title: String, text: String, postedAt: Instant, key: String): Unit = lock.withLock {
        val notice = noticeId(key)
        val rawId = db.rawNotifications().insert(RawNotificationEntity(pkg = pkg, title = title, text = text, postedAt = postedAt, parsed = false, noticeId = notice))
        val bank = db.accounts().byPkg(pkg)
        // Un texto que el intérprete no sabe leer no debe tumbar la captura: queda solo en bruto.
        val parsed = runCatching {
            parse(pkg, plainSpaces(title), plainSpaces(text), postedAt, key) ?: bank?.let { GenericParser.parse(plainSpaces(title), plainSpaces(text), postedAt, key) }
        }.getOrNull() ?: return@withLock
        val ev = withAccount(parsed, bank?.key)
        // Wallet tiene un aviso por pago y lo republica o renombra más tarde: si ya se entendió, es el mismo pago.
        // Revolut no: reutiliza el mismo aviso de Android para pagos distintos.
        val seen = ev.source == Source.WALLET && db.rawNotifications().parsedCount(notice) > 0
        db.rawNotifications().markParsed(rawId)
        if (ev.reversal) {
            if (!seen && db.movements().byKey(key) == null) onReversal(ev, pkg, rawId)
        } else if (!seen && db.movements().byKey(key) == null && !confirmsTransfer(ev) && !confirmsCharge(ev) && !confirmsRepayment(ev)) {
            val recent = db.movements().recentCapturedSince(postedAt.minus(TRANSFER_WINDOW))
            when (ev.direction) {
                Direction.OUT -> onOutgoing(ev, recent)
                Direction.IN -> onIncoming(ev, recent)
            }
        }
        // Después de apuntar el movimiento del propio aviso: así su importe ya cuenta al comparar con el saldo.
        reconcile(ev)
    }

    /**
     * Si el aviso trae el saldo, es la verdad más reciente de esa cuenta. Antes de guardarlo se compara con lo esperado
     * (último saldo + lo apuntado desde entonces): si falta o sobra dinero, algo se movió sin aviso (p. ej. un Bizum enviado)
     * y se deja pendiente para que el usuario diga qué fue. Los avisos antiguos republicados no comparan ni pisan nada.
     */
    private suspend fun reconcile(ev: ParsedEvent) {
        val key = ev.account ?: return
        val real = ev.balanceCents ?: return
        val acc = db.accounts().all().firstOrNull { it.key == key } ?: return
        val since = acc.balanceAt
        if (since != null && !ev.postedAt.isAfter(since)) return
        if (acc.balanceCents != null && since != null) {
            val moved = db.movements().all()
                .filter { it.account == key && it.status != Status.DISCARDED && it.occurredAt > since && it.occurredAt <= ev.postedAt }
                .sumOf { if (it.direction == Direction.IN) it.amountCents else -it.amountCents }
            val diff = real - (acc.balanceCents + moved)
            if (diff != 0L) recordUnexplained(acc.key, acc.name, diff, ev.postedAt)
        }
        db.accounts().updateBalanceIfNewer(key, real, ev.postedAt)
    }

    private suspend fun withAccount(ev: ParsedEvent, bankKey: String?) = ev.copy(account = ev.account ?: bankKey ?: accountFromHint(ev.accountHint))

    /**
     * Compra anulada: se descarta la compra (se puede recuperar) y el dinero vuelve al saldo. El banco y Wallet avisan los dos de la
     * misma anulación, a veces con minutos de diferencia y con otra compra igual en medio: por eso se cuentan los avisos de cada
     * uno. Si ya hay más compras anuladas que avisos previos de esta app, este aviso habla de una que ya se quitó.
     */
    private suspend fun onReversal(ev: ParsedEvent, pkg: String, rawId: Long) {
        val since = ev.postedAt.minus(CANCEL_WINDOW)
        val before = db.rawNotifications().earlier(pkg, since, ev.postedAt, rawId).mapNotNull { r ->
            runCatching { parse(r.pkg, plainSpaces(r.title), plainSpaces(r.text), r.postedAt, "") }.getOrNull()?.takeIf { it.reversal && it.amountCents == ev.amountCents }
        }.map { withAccount(it, ev.account.takeIf { _ -> it.accountHint == null }) }.filter { it.account == ev.account }.distinctBy { it.postedAt }
        if (before.any { it.postedAt == ev.postedAt }) return // Android ha vuelto a publicar el mismo aviso
        val same = db.movements().all().filter {
            it.kind == Kind.EXPENSE && it.source != Source.MANUAL && it.source != Source.BALANCE && it.account == ev.account &&
                it.amountCents == ev.amountCents && it.occurredAt >= since && it.occurredAt <= ev.postedAt
        }
        if (same.count(::isCancelled) > before.size) return
        // La más reciente sin anular; si no queda ninguna, la que el usuario ya descartó a mano.
        val purchase = same.filterNot(::isCancelled).maxWithOrNull(compareBy({ it.status != Status.DISCARDED }, { it.occurredAt }))
        if (purchase == null) {
            // No consta la compra: se pregunta qué es, pero solo con el aviso del banco (Wallet lo repetiría).
            if (ev.source != Source.WALLET) onIncoming(ev, emptyList())
            return
        }
        db.movements().update(cancelled(purchase))
        notifier.cancel(purchase.id)
        // Si el último saldo conocido ya tenía restada la compra, se le devuelve.
        val acc = db.accounts().all().firstOrNull { it.key == ev.account }
        val at = acc?.balanceAt
        if (at != null && purchase.occurredAt <= at && at <= ev.postedAt) db.accounts().addToBalance(acc.key, purchase.amountCents)
    }

    private fun isCancelled(m: MovementEntity) = m.status == Status.DISCARDED && m.note?.contains(CANCELLED_NOTE) == true

    /** Sin el enlace a un fijo o aplazado: un cobro anulado no está pagado y se volverá a preguntar por él. */
    private fun cancelled(m: MovementEntity) = m.copy(
        status = Status.DISCARDED, note = listOfNotNull(m.note, CANCELLED_NOTE).joinToString(" · "), fixedId = null, installmentId = null, periodicId = null,
    )

    private suspend fun recordUnexplained(account: String, accountName: String, diff: Long, at: Instant) {
        val out = diff < 0
        val id = db.movements().insertIgnore(
            MovementEntity(
                amountCents = kotlin.math.abs(diff), kind = if (out) Kind.EXPENSE else Kind.INCOME, status = Status.PENDING,
                categoryId = null, merchant = if (out) "Sin identificar" else "Dinero sin identificar", note = null,
                method = Method.TRANSFER, account = account, source = Source.BALANCE,
                // En el mismo instante que el saldo nuevo: ya está dentro de él, no se resta otra vez.
                occurredAt = at, notificationKey = null, transferPairId = null,
            ),
        )
        if (id <= 0) return
        val m = db.movements().get(id)!!
        if (out) notifier.unexplained(m, accountName) else if (!classifyIncome(m)) notifier.incomeCaptured(m)
    }

    /** El banco avisa de un traspaso que el usuario ya apuntó: se guarda el aviso en ese lado y no se cuenta otra vez. */
    private suspend fun confirmsTransfer(ev: ParsedEvent): Boolean {
        val account = ev.account ?: return false
        val side = db.movements().transferAwaitingNotice(account, ev.direction, ev.amountCents, ev.postedAt.minus(TRANSFER_WINDOW), ev.postedAt.plus(TRANSFER_WINDOW)) ?: return false
        db.movements().update(side.copy(source = ev.source, notificationKey = ev.notificationKey, occurredAt = ev.postedAt))
        return true
    }

    /** El banco avisa de un cobro que el usuario ya confirmó: se queda uno solo, con el importe y la hora del banco. */
    private suspend fun confirmsCharge(ev: ParsedEvent): Boolean {
        if (ev.direction != Direction.OUT) return false
        val window = java.time.Duration.ofDays(app.finanzas.budget.CHARGE_WINDOW_DAYS)
        val m = db.movements().linkedCharges().firstOrNull {
            it.status != Status.DISCARDED && it.notificationKey?.startsWith(app.finanzas.budget.DUE_PREFIX) == true &&
                (ev.account == null || it.account == ev.account) && java.time.Duration.between(it.occurredAt, ev.postedAt).abs() <= window &&
                // Con tarjeta hace falta que coincida el nombre: el mismo importe en otra tienda es otra compra.
                (app.finanzas.budget.matchesCharge(it.merchant.orEmpty(), it.amountCents, ev.merchant, ev.amountCents) || ev.method != Method.CARD && it.amountCents == ev.amountCents)
        } ?: return false
        db.movements().update(m.copy(amountCents = ev.amountCents, source = ev.source, notificationKey = ev.notificationKey, occurredAt = ev.postedAt))
        // Si el usuario quitó la deuda, no vuelve.
        if (ev.amountCents != m.amountCents && db.debts().ofExpense(m.id).isNotEmpty()) db.shareCharge(m.id)
        return true
    }

    /** El banco avisa de un dinero que el usuario ya marcó como pagado en «Me deben»: es el mismo. */
    private suspend fun confirmsRepayment(ev: ParsedEvent): Boolean {
        if (ev.direction != Direction.IN || ev.account == null) return false
        val m = db.movements().all().firstOrNull {
            it.debtId != null && it.kind == Kind.REFUND && it.status != Status.DISCARDED && it.source == Source.MANUAL && it.notificationKey == null &&
                it.account == ev.account && it.amountCents == ev.amountCents && java.time.Duration.between(it.occurredAt, ev.postedAt).abs() <= TRANSFER_WINDOW
        } ?: return false
        db.movements().update(m.copy(source = ev.source, notificationKey = ev.notificationKey, occurredAt = ev.postedAt))
        return true
    }

    private suspend fun onOutgoing(ev: ParsedEvent, recent: List<MovementEntity>) {
        val dup = recent.firstOrNull { it.kind == Kind.EXPENSE && it.direction == Direction.OUT && isSamePayment(it.asEvent(), ev) }
        if (dup != null) {
            mergeDuplicate(dup, ev)
            return
        }
        // Wallet puede contar la compra después de que el banco la anule: no es una compra nueva.
        if (ev.account != null && db.movements().all().any { isCancelled(it) && it.account == ev.account && isSamePayment(it.asEvent(), ev) }) return
        if (ev.looksLikeTransfer) {
            // Esperamos la entrada en la otra cuenta; mientras, no es un gasto ni se avisa.
            db.movements().insertIgnore(ev.toEntity(Kind.TRANSFER, Status.CONFIRMED, categoryId = null))
            return
        }
        val fixed = db.fixedExpenses().all().firstOrNull { matchesFixed(it, ev.merchant, ev.amountCents) }
        if (fixed != null) {
            // Ya descontado como fijo: se registra para marcarlo pagado, sin molestar al usuario.
            insertCharge(ev.toEntity(Kind.EXPENSE, Status.CONFIRMED, fixed.categoryId).copy(fixedId = fixed.id))
            return
        }
        val plan = db.installments().all().firstOrNull { app.finanzas.budget.matchesInstallment(it, ev.merchant, ev.amountCents) }
        if (plan != null) {
            // Cuota de un aplazado: ya apartada en «te quedan», igual que un fijo.
            insertCharge(ev.toEntity(Kind.EXPENSE, Status.CONFIRMED, plan.categoryId).copy(installmentId = plan.id))
            return
        }
        val periodic = db.periodics().all().firstOrNull { app.finanzas.budget.matchesCharge(it.name, it.amountCents, ev.merchant, ev.amountCents) }
        if (periodic != null) {
            // Pago cada X meses: ya se fue apartando cada mes.
            insertCharge(ev.toEntity(Kind.EXPENSE, Status.CONFIRMED, null).copy(periodicId = periodic.id))
            return
        }
        val categoryId = categoryFor(ev.merchant)
        val id = db.movements().insertIgnore(ev.toEntity(Kind.EXPENSE, Status.PENDING, categoryId))
        if (id > 0) notifier.paymentCaptured(db.movements().get(id)!!)
    }

    private suspend fun insertCharge(m: MovementEntity) {
        val id = db.movements().insertIgnore(m)
        if (id > 0) db.shareCharge(id)
    }

    private suspend fun onIncoming(ev: ParsedEvent, recent: List<MovementEntity>) {
        val out = recent.firstOrNull {
            it.transferPairId == null && it.direction == Direction.OUT &&
                (it.kind == Kind.TRANSFER || it.kind == Kind.EXPENSE) && isTransferPair(it.asEvent(), ev)
        }
        if (out != null) {
            val inId = db.movements().insertIgnore(ev.toEntity(Kind.TRANSFER, Status.CONFIRMED, null).copy(transferPairId = out.id))
            if (inId <= 0) return
            if (out.kind == Kind.EXPENSE) notifier.cancel(out.id)
            db.movements().update(out.copy(kind = Kind.TRANSFER, status = Status.CONFIRMED, categoryId = null, transferPairId = inId))
            return
        }
        val id = db.movements().insertIgnore(ev.toEntity(Kind.INCOME, Status.PENDING, null))
        if (id <= 0) return
        val saved = db.movements().get(id)!!
        if (!classifyIncome(saved)) notifier.incomeCaptured(saved)
    }

    private suspend fun mergeDuplicate(existing: MovementEntity, ev: ParsedEvent) {
        val takeEv = preferred(existing.asEvent(), ev) === ev || existing.merchant == null && ev.merchant != null
        val merchant = if (takeEv) ev.merchant ?: existing.merchant else existing.merchant
        val updated = existing.copy(
            merchant = merchant,
            categoryId = if (takeEv && existing.status == Status.PENDING) categoryFor(merchant) else existing.categoryId,
            account = existing.account ?: ev.account,
            // Si un lector exacto confirma el pago, deja de ser aproximado.
            approximate = existing.approximate && ev.approximate,
        )
        if (updated != existing) db.movements().update(updated)
    }

    /** "Revolut Visa ••4242" → la cuenta llamada "Revolut". La de nombre más largo gana ("Revolut Ahorro" antes que "Revolut"). */
    private suspend fun accountFromHint(hint: String?): String? {
        if (hint.isNullOrBlank()) return null
        val h = stripAccents(hint.lowercase())
        // Palabra completa: una cuenta "ING" no debe casar con "Banking".
        return db.accounts().all()
            .filter { Regex("""\b${Regex.escape(stripAccents(it.name.lowercase().trim()))}\b""").containsMatchIn(h) }
            .maxByOrNull { it.name.length }?.key
    }

    private suspend fun categoryFor(merchant: String?): Long? = db.suggestCategory(merchant)
}

private fun MovementEntity.asEvent() = ParsedEvent(
    source = source, account = account, direction = direction, amountCents = amountCents,
    merchant = merchant, method = method, looksLikeTransfer = kind == Kind.TRANSFER,
    postedAt = occurredAt, notificationKey = notificationKey ?: "", approximate = approximate,
)

private fun ParsedEvent.toEntity(kind: Kind, status: Status, categoryId: Long?) = MovementEntity(
    amountCents = amountCents, kind = kind, status = status, categoryId = categoryId,
    merchant = merchant, note = originalAmount,
    method = method, account = account, source = source, occurredAt = postedAt,
    notificationKey = notificationKey, transferPairId = null, direction = direction, approximate = approximate,
)
