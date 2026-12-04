package app.finanzas.domain

import java.time.Instant

/** Sentido del dinero respecto a mis cuentas. */
enum class Direction { OUT, IN }

/** Qué es un movimiento a efectos del presupuesto. TRANSFER no cuenta ni como gasto ni como ingreso. */
enum class Kind { EXPENSE, INCOME, TRANSFER, REFUND }

enum class Method { CARD, BIZUM, CASH, TRANSFER }

enum class Account { REVOLUT, SABADELL, CASH }

/** De dónde salió el dato: una notificación concreta o el registro manual. */
enum class Source { WALLET, REVOLUT, SABADELL, MANUAL }

/** PENDING = capturado pero sin revisar; cuenta igualmente en "te quedan" porque el dinero ya salió. */
enum class Status { PENDING, CONFIRMED, DISCARDED }

/** Qué tipo de ingreso es. Los extras van al ahorro por defecto (EXTRA_SAVED) y no suman a "te quedan". */
enum class IncomeType { SALARY, EXTRA_SAVED, EXTRA_USED }

/** Resultado de interpretar una notificación de pago o de ingreso. */
data class ParsedEvent(
    val source: Source,
    val account: Account?,
    val direction: Direction,
    val amountCents: Long,
    val merchant: String?,
    val method: Method,
    val looksLikeTransfer: Boolean,
    val postedAt: Instant,
    val notificationKey: String,
)
