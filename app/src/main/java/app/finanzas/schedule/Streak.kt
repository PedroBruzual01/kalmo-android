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

fun reviewText(registered: Int, pending: Int): String {
    val reg = if (registered == 1) "1 gasto registrado" else "$registered gastos registrados"
    val pend = if (pending > 0) " y $pending por revisar" else ""
    return "$reg$pend. ¿Has enviado algún Bizum o pagado en efectivo?"
}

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
