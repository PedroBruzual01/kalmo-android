package app.finanzas.entry

/** Lo que se acepta al teclear un importe: hasta 7 cifras y, como mucho, una coma o punto con 2 decimales. */
fun isAmountInput(s: String): Boolean = Regex("""^\d{0,7}([.,]\d{0,2})?$""").matches(s)

/** Céntimos de lo tecleado en el campo importe (punto o coma son el decimal); null si está vacío o es 0. */
fun amountInputCents(s: String): Long? =
    s.takeIf { isAmountInput(it) && it.any(Char::isDigit) }?.replace(',', '.')?.toBigDecimalOrNull()
        ?.movePointRight(2)?.toLong()?.takeIf { it > 0 }

/**
 * Momento con el que se guarda un movimiento apuntado para `date`: hoy es "ahora"; otro día conserva la hora actual
 * (así se ordena con sentido entre los de ese día). Una fecha futura no se admite: se queda en hoy.
 */
fun entryInstant(date: java.time.LocalDate, now: java.time.Instant, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): java.time.Instant {
    val today = now.atZone(zone).toLocalDate()
    if (!date.isBefore(today)) return now
    return date.atTime(now.atZone(zone).toLocalTime()).atZone(zone).toInstant()
}
