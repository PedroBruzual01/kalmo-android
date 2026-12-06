package app.finanzas.entry

/** Lo que se acepta al teclear un importe: hasta 7 cifras y, como mucho, una coma o punto con 2 decimales. */
fun isAmountInput(s: String): Boolean = Regex("""^\d{0,7}([.,]\d{0,2})?$""").matches(s)

/** Céntimos de lo tecleado en el campo importe (punto o coma son el decimal); null si está vacío o es 0. */
fun amountInputCents(s: String): Long? =
    s.takeIf { isAmountInput(it) && it.any(Char::isDigit) }?.replace(',', '.')?.toBigDecimalOrNull()
        ?.movePointRight(2)?.toLong()?.takeIf { it > 0 }
