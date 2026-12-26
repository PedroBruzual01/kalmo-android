package app.finanzas.budget

import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.InstallmentEntity
import app.finanzas.data.MovementEntity
import app.finanzas.data.PeriodicEntity
import app.finanzas.domain.Status
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** El banco puede cobrar unos días antes o después del día previsto. */
const val CHARGE_WINDOW_DAYS = 10L

/** Un mes: así se pregunta como mucho por el último cobro de cada cosa. */
private const val LOOKBACK_DAYS = 31L

enum class ChargeKind { FIXED, INSTALLMENT, PERIODIC }

/** Cobro cuyo día ya llegó y del que no hay ningún movimiento: se le pregunta al usuario si se ha cobrado. */
data class DueCharge(
    val kind: ChargeKind, val id: Long, val name: String, val amountCents: Long, val date: LocalDate, val categoryId: Long?,
    /** Cuenta de la que se cobró la última vez; null si aún no se sabe. */
    val account: String? = null,
) {
    /** Va en `notificationKey`: el mismo cobro no se puede apuntar dos veces. */
    val key: String get() = "$DUE_PREFIX${kind.name}|$id|$date"

    fun owns(m: MovementEntity): Boolean = id == when (kind) {
        ChargeKind.FIXED -> m.fixedId
        ChargeKind.INSTALLMENT -> m.installmentId
        ChargeKind.PERIODIC -> m.periodicId
    }

    fun link(m: MovementEntity): MovementEntity = m.copy(
        fixedId = id.takeIf { kind == ChargeKind.FIXED },
        installmentId = id.takeIf { kind == ChargeKind.INSTALLMENT },
        periodicId = id.takeIf { kind == ChargeKind.PERIODIC },
    )
}

const val DUE_PREFIX = "due|"

/**
 * Cobros del último mes sin registrar, el más antiguo primero. `linked` son los movimientos ya unidos a un fijo, aplazado o pago
 * periódico, incluidos los descartados: uno descartado es la respuesta «este mes no se ha cobrado».
 */
fun dueCharges(
    fixed: List<FixedExpenseEntity>, installments: List<InstallmentEntity>, periodics: List<PeriodicEntity>,
    linked: List<MovementEntity>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(),
): List<DueCharge> {
    fun recent(d: LocalDate) = !d.isAfter(today) && d.isAfter(today.minusDays(LOOKBACK_DAYS))
    val month = YearMonth.from(today)
    val all = fixed.flatMap { f ->
        listOf(month.minusMonths(1), month).map { it.atDay(minOf(f.dayOfMonth, it.lengthOfMonth())) }.filter(::recent)
            .map { DueCharge(ChargeKind.FIXED, f.id, f.name, f.amountCents, it, f.categoryId) }
    } + installments.flatMap { i ->
        (1..i.count).map { installmentDue(i, it) }.filter(::recent)
            .map { DueCharge(ChargeKind.INSTALLMENT, i.id, i.name, i.installmentCents, it, i.categoryId) }
    } + periodics.mapNotNull { p ->
        lastPeriodicCharge(p, today).takeIf(::recent)?.let { DueCharge(ChargeKind.PERIODIC, p.id, p.name, p.amountCents, it, null) }
    }
    return all.mapNotNull { c ->
        val mine = linked.filter(c::owns)
        val answered = mine.any { it.notificationKey == c.key || abs(ChronoUnit.DAYS.between(c.date, it.occurredAt.atZone(zone).toLocalDate())) <= CHARGE_WINDOW_DAYS }
        if (answered) null
        else c.copy(account = mine.filter { it.status != Status.DISCARDED && it.account != null }.maxByOrNull { it.occurredAt }?.account)
    }.sortedBy { it.date }
}
