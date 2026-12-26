package app.finanzas.schedule

import app.finanzas.domain.formatEuros
import java.time.LocalDate
import kotlin.math.abs

/** Días seguidos cerrando el día: +1 si ayer se cerró, 1 si hubo hueco, igual si hoy ya estaba cerrado. */
fun nextStreak(lastClosed: LocalDate?, today: LocalDate, current: Int): Int = when (lastClosed) {
    today -> current
    today.minusDays(1) -> current + 1
    else -> 1
}

fun reviewText(registered: Int, pending: Int, charges: Int = 0): String {
    val reg = if (registered == 1) "1 gasto registrado" else "$registered gastos registrados"
    val pend = if (pending > 0) " y $pending por revisar" else ""
    val due = when (charges) { 0 -> ""; 1 -> " Tienes 1 cobro por confirmar."; else -> " Tienes $charges cobros por confirmar." }
    return "$reg$pend.$due ¿Has enviado algún Bizum o pagado en efectivo?"
}

/** "2 movimientos por revisar", "1 cobro por confirmar" o los dos juntos. */
fun reviewTitle(pending: Int, charges: Int): String = listOfNotNull(
    if (charges > 0) (if (charges == 1) "1 cobro por confirmar" else "$charges cobros por confirmar") else null,
    if (pending > 0) (if (pending == 1) "1 movimiento por revisar" else "$pending movimientos por revisar") else null,
).joinToString(" y ")

/** Título y texto del resumen del domingo. */
fun weeklyText(thisWeekCents: Long, lastWeekCents: Long, topCategory: String?): Pair<String, String> {
    val diff = thisWeekCents - lastWeekCents
    val comparison = when {
        diff == 0L -> "Igual que la anterior."
        diff < 0 -> "${formatEuros(abs(diff), decimals = false)} menos que la anterior."
        else -> "${formatEuros(diff, decimals = false)} más que la anterior."
    }
    val top = topCategory?.let { " Lo que más: $it." } ?: ""
    return "Tu semana: ${formatEuros(thisWeekCents, decimals = false)}" to comparison + top
}
