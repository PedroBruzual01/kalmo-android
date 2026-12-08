package app.finanzas.budget

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** El "mes" del usuario: empieza al cobrar la nómina (entre el 27 y el 30) y termina el 26 siguiente. */
data class CycleRange(val start: LocalDate, val endInclusive: LocalDate) {
    operator fun contains(d: LocalDate) = !d.isBefore(start) && !d.isAfter(endInclusive)

    /** [inicio, fin) en instantes, para consultar la base de datos. */
    fun instants(zone: ZoneId = ZoneId.systemDefault()): Pair<Instant, Instant> =
        start.atStartOfDay(zone).toInstant() to endInclusive.plusDays(1).atStartOfDay(zone).toInstant()
}

private const val FALLBACK_DAY = 27
private const val END_DAY = 26
/** Una nómina que se adelanta unos días (festivos) sigue abriendo el ciclo. */
private const val EARLY_TOLERANCE_DAYS = 5L
/** Un segundo ingreso grande poco después de la nómina no abre otro ciclo. */
private const val MIN_DAYS_BETWEEN_SALARIES = 20L
private const val MAX_SALARY_AGE_DAYS = 40L

/** La nómina llega en torno al 27 (del 22 al 2 del mes siguiente). Fuera de esa ventana es otro ingreso, p. ej. una paga extra. */
fun isSalaryDay(d: LocalDate): Boolean = d.dayOfMonth >= 22 || d.dayOfMonth <= 2

fun currentCycle(today: LocalDate, salaryDates: List<LocalDate>): CycleRange {
    val fallback = if (today.dayOfMonth >= FALLBACK_DAY) today.withDayOfMonth(FALLBACK_DAY)
    else today.minusMonths(1).withDayOfMonth(FALLBACK_DAY)

    val accepted = mutableListOf<LocalDate>()
    for (d in salaryDates.filter { !it.isAfter(today) && isSalaryDay(it) }.sorted()) {
        val last = accepted.lastOrNull()
        if (last == null || ChronoUnit.DAYS.between(last, d) >= MIN_DAYS_BETWEEN_SALARIES) accepted += d
    }
    val salary = accepted.lastOrNull()?.takeIf {
        ChronoUnit.DAYS.between(it, today) <= MAX_SALARY_AGE_DAYS &&
            !it.isBefore(fallback.minusDays(EARLY_TOLERANCE_DAYS))
    }
    val start = salary ?: fallback
    val anchor = if (start.dayOfMonth >= 20) start.withDayOfMonth(1) else start.minusMonths(1).withDayOfMonth(1)
    return CycleRange(start, anchor.plusMonths(1).withDayOfMonth(END_DAY))
}

/** Medio mes: desde un borde del periodo cae seguro dentro del periodo vecino. */
private const val HALF_MONTH = 15L

/** El periodo de antes: acaba el día anterior a este y empieza en su nómina (o el 27). */
fun previousCycle(c: CycleRange, salaryDates: List<LocalDate>): CycleRange =
    CycleRange(currentCycle(c.start.minusDays(HALF_MONTH), salaryDates).start, c.start.minusDays(1))

/** El periodo de después: empieza el día siguiente a este. */
fun nextCycle(c: CycleRange, salaryDates: List<LocalDate>): CycleRange =
    CycleRange(c.endInclusive.plusDays(1), currentCycle(c.endInclusive.plusDays(HALF_MONTH), salaryDates).endInclusive)
