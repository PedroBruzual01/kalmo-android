package app.finanzas.capture

import app.finanzas.domain.Direction
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Source
import java.time.Duration

/** Margen entre el aviso de Wallet y el del banco para el mismo pago. */
val DUPLICATE_WINDOW: Duration = Duration.ofMinutes(5)

/** Un traspaso entre bancos puede tardar (fin de semana, no inmediata). */
val TRANSFER_WINDOW: Duration = Duration.ofHours(72)

/** Una anulación llega el mismo día. Más tarde es una devolución: la compra existió y se pregunta como ingreso. */
val CANCEL_WINDOW: Duration = Duration.ofHours(24)

/** Nota que llevan las compras que anuló el banco (están descartadas). */
const val CANCELLED_NOTE = "Compra anulada"

/** Wallet y el banco avisan del mismo pago: mismo importe, fuentes distintas, casi a la vez. */
fun isSamePayment(a: ParsedEvent, b: ParsedEvent): Boolean =
    a.direction == Direction.OUT && b.direction == Direction.OUT &&
        (a.account == null || b.account == null || a.account == b.account) &&
        a.amountCents == b.amountCents &&
        a.source != b.source &&
        Duration.between(a.postedAt, b.postedAt).abs() <= DUPLICATE_WINDOW

/** De dos avisos del mismo pago, el que trae comercio; si empatan, el del banco ("El Horno Pan y Café" frente a "EL HORNO CC CENTRO" de Wallet). */
fun preferred(a: ParsedEvent, b: ParsedEvent): ParsedEvent = when {
    a.merchant != null && b.merchant == null -> a
    b.merchant != null && a.merchant == null -> b
    a.approximate != b.approximate -> if (a.approximate) b else a
    a.source == Source.WALLET && b.source != Source.WALLET -> b
    else -> a
}

/** Salida de una cuenta mía y entrada del mismo importe en otra mía poco después = traspaso, no gasto. */
fun isTransferPair(out: ParsedEvent, inc: ParsedEvent): Boolean {
    if (out.direction != Direction.OUT || inc.direction != Direction.IN) return false
    if (out.account == null || inc.account == null || out.account == inc.account) return false
    if (out.amountCents != inc.amountCents) return false
    val gap = Duration.between(out.postedAt, inc.postedAt)
    return !gap.isNegative && gap <= TRANSFER_WINDOW
}
