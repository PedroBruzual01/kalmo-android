package app.finanzas.capture

import app.finanzas.budget.matchesFixed
import app.finanzas.data.AppDatabase
import app.finanzas.data.MovementEntity
import app.finanzas.data.RawNotificationEntity
import app.finanzas.domain.Direction
import app.finanzas.domain.Kind
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Status
import app.finanzas.domain.keywordCategory
import app.finanzas.domain.normalizeMerchant
import app.finanzas.domain.stripAccents
import app.finanzas.domain.Source
import java.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** La clave de Android del aviso, sin la huella del texto que añade CaptureService (la clave de Android ya contiene '|'). */
fun noticeId(key: String): String = key.substringBeforeLast('|')

typealias NotificationParser = (pkg: String, title: String, text: String, postedAt: Instant, key: String) -> ParsedEvent?

/** Lo que el canal de captura necesita mostrar al usuario. La implementación real usa notificaciones de Android. */
interface Notifier {
    suspend fun paymentCaptured(m: MovementEntity)
    suspend fun incomeCaptured(m: MovementEntity)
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
            parse(pkg, title, text, postedAt, key) ?: bank?.let { GenericParser.parse(title, text, postedAt, key) }
        }.getOrNull() ?: return@withLock
        val ev = parsed.copy(account = parsed.account ?: bank?.key ?: accountFromHint(parsed.accountHint))
        // Wallet tiene un aviso por pago y lo republica o renombra más tarde: si ya se entendió, es el mismo pago.
        // Revolut no: reutiliza el mismo aviso de Android para pagos distintos.
        val seen = ev.source == Source.WALLET && db.rawNotifications().parsedCount(notice) > 0
        db.rawNotifications().markParsed(rawId)
        if (seen || db.movements().byKey(key) != null) return@withLock

        val recent = db.movements().recentCapturedSince(postedAt.minus(TRANSFER_WINDOW))
        when (ev.direction) {
            Direction.OUT -> onOutgoing(ev, recent)
            Direction.IN -> onIncoming(ev, recent)
        }
    }

    private suspend fun onOutgoing(ev: ParsedEvent, recent: List<MovementEntity>) {
        val dup = recent.firstOrNull { it.kind == Kind.EXPENSE && it.direction == Direction.OUT && isSamePayment(it.asEvent(), ev) }
        if (dup != null) {
            mergeDuplicate(dup, ev)
            return
        }
        if (ev.looksLikeTransfer) {
            // Esperamos la entrada en la otra cuenta; mientras, no es un gasto ni se avisa.
            db.movements().insertIgnore(ev.toEntity(Kind.TRANSFER, Status.CONFIRMED, categoryId = null))
            return
        }
        val fixed = db.fixedExpenses().all().firstOrNull { matchesFixed(it, ev.merchant, ev.amountCents) }
        if (fixed != null) {
            // Ya descontado como fijo: se registra para marcarlo pagado, sin molestar al usuario.
            db.movements().insertIgnore(ev.toEntity(Kind.EXPENSE, Status.CONFIRMED, fixed.categoryId).copy(fixedId = fixed.id))
            return
        }
        val categoryId = categoryFor(ev.merchant)
        val id = db.movements().insertIgnore(ev.toEntity(Kind.EXPENSE, Status.PENDING, categoryId))
        if (id > 0) notifier.paymentCaptured(db.movements().get(id)!!)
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

    /** Primero lo aprendido para ese comercio; si no, la pista por palabras clave. */
    private suspend fun categoryFor(merchant: String?): Long? {
        if (merchant == null) return db.categories().findByName("Otros")?.id
        db.merchantRules().find(normalizeMerchant(merchant))?.let { return it.categoryId }
        // Si el usuario renombró o archivó la categoría sugerida, mejor "Otros" que sin categoría.
        return (db.categories().findByName(keywordCategory(merchant)) ?: db.categories().findByName("Otros"))?.id
    }
}

private fun MovementEntity.asEvent() = ParsedEvent(
    source = source, account = account, direction = direction, amountCents = amountCents,
    merchant = merchant, method = method, looksLikeTransfer = kind == Kind.TRANSFER,
    postedAt = occurredAt, notificationKey = notificationKey ?: "", approximate = approximate,
)

private fun ParsedEvent.toEntity(kind: Kind, status: Status, categoryId: Long?) = MovementEntity(
    amountCents = amountCents, kind = kind, status = status, categoryId = categoryId,
    merchant = merchant, note = null,
    method = method, account = account, source = source, occurredAt = postedAt,
    notificationKey = notificationKey, transferPairId = null, direction = direction, approximate = approximate,
)
