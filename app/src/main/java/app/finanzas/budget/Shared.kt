package app.finanzas.budget

import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.InstallmentEntity
import app.finanzas.data.MovementEntity
import app.finanzas.data.PeriodicEntity
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import app.finanzas.domain.stripAccents
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Mi parte de un importe entre `people`, redondeada al céntimo; el resto es de los demás. */
fun shareOf(cents: Long, people: Int): Long = if (people <= 1) cents else (cents + people / 2) / people

val FixedExpenseEntity.mineCents: Long get() = shareOf(amountCents, people)
val InstallmentEntity.mineCents: Long get() = shareOf(installmentCents, people)
val PeriodicEntity.mineCents: Long get() = shareOf(amountCents, people)

/** Unido a un fijo, aplazado o pago periódico. En una devolución: es la parte de otro en un pago compartido, del que solo se apartó la mía. */
val MovementEntity.linkedToCharge: Boolean get() = fixedId != null || installmentId != null || periodicId != null

/**
 * El cobro compartido del que un dinero recibido parece el adelanto: uno cercano en fecha, aún sin cobrar ni adelantar, por un importe
 * parecido (±10 %) a la parte de los demás. Manda el nombre de quien paga; si no coincide, solo vale si encaja uno.
 */
fun matchPrepaid(
    fixed: List<FixedExpenseEntity>, installments: List<InstallmentEntity>, periodics: List<PeriodicEntity>,
    movements: List<MovementEntity>, date: LocalDate, sender: String?, cents: Long, zone: ZoneId = ZoneId.systemDefault(),
): DueCharge? {
    val linked = movements.filter { it.linkedToCharge && (it.kind == Kind.EXPENSE || it.kind == Kind.REFUND && it.status != Status.DISCARDED) }
    val fits = chargesBetween(fixed, installments, periodics, date.minusDays(CHARGE_WINDOW_DAYS), date.plusDays(CHARGE_WINDOW_DAYS))
        .filter { c -> c.people > 1 && abs(cents - c.othersCents) <= c.othersCents / 10 && linked.none { it.answers(c, zone) } }
        .sortedBy { abs(ChronoUnit.DAYS.between(it.date, date)) }
    fun first(s: String) = stripAccents(s.trim().lowercase()).substringBefore(' ')
    return fits.firstOrNull { !sender.isNullOrBlank() && it.payer != null && first(it.payer) == first(sender) } ?: fits.singleOrNull()
}
