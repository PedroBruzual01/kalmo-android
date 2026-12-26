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
    val people: Int = 1,
    val payer: String? = null,
) {
    val othersCents: Long get() = amountCents - shareOf(amountCents, people)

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

/** Este movimiento es el de ese cobro: lleva su clave o cae cerca de su día. */
fun MovementEntity.answers(c: DueCharge, zone: ZoneId): Boolean =
    c.owns(this) && (notificationKey == c.key || abs(ChronoUnit.DAYS.between(c.date, occurredAt.atZone(zone).toLocalDate())) <= CHARGE_WINDOW_DAYS)

/** Los cobros previstos entre dos días, ambos incluidos (de cada pago periódico, solo el último). */
fun chargesBetween(
    fixed: List<FixedExpenseEntity>, installments: List<InstallmentEntity>, periodics: List<PeriodicEntity>, from: LocalDate, to: LocalDate,
): List<DueCharge> {
    val months = generateSequence(YearMonth.from(from)) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(to) }.toList()
    return fixed.flatMap { f ->
        months.map { DueCharge(ChargeKind.FIXED, f.id, f.name, f.amountCents, it.atDay(minOf(f.dayOfMonth, it.lengthOfMonth())), f.categoryId, people = f.people, payer = f.payer) }
    }.plus(installments.flatMap { i ->
        (1..i.count).map { DueCharge(ChargeKind.INSTALLMENT, i.id, i.name, i.installmentCents, installmentDue(i, it), i.categoryId, people = i.people, payer = i.payer) }
    }).plus(periodics.map { p ->
        DueCharge(ChargeKind.PERIODIC, p.id, p.name, p.amountCents, lastPeriodicCharge(p, to), null, people = p.people, payer = p.payer)
    }).filter { it.date in from..to }
}

/**
 * Cobros del último mes sin registrar, el más antiguo primero. `linked` son los movimientos ya unidos a un fijo, aplazado o pago
 * periódico, incluidos los descartados: uno descartado es la respuesta «este mes no se ha cobrado».
 */
fun dueCharges(
    fixed: List<FixedExpenseEntity>, installments: List<InstallmentEntity>, periodics: List<PeriodicEntity>,
    linked: List<MovementEntity>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(),
): List<DueCharge> =
    chargesBetween(fixed, installments, periodics, today.minusDays(LOOKBACK_DAYS - 1), today).mapNotNull { c ->
        val mine = linked.filter(c::owns)
        if (mine.any { it.answers(c, zone) }) null
        else c.copy(account = mine.filter { it.status != Status.DISCARDED && it.account != null }.maxByOrNull { it.occurredAt }?.account)
    }.sortedBy { it.date }
