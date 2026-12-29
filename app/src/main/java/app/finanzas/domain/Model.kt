package app.finanzas.domain

import java.time.Instant

/** Sentido del dinero respecto a mis cuentas. */
enum class Direction { OUT, IN }

/** Qué es un movimiento a efectos del presupuesto. TRANSFER no cuenta ni como gasto ni como ingreso. */
enum class Kind { EXPENSE, INCOME, TRANSFER, REFUND }

enum class Method { CARD, BIZUM, CASH, TRANSFER }

/** Claves de las cuentas que vienen de serie. Las cuentas son configurables (tabla accounts); un movimiento guarda la clave. */
object Account {
    const val REVOLUT = "REVOLUT"
    const val SABADELL = "SABADELL"
    const val CASH = "CASH"
}

/**
 * De dónde salió el dato: una notificación concreta o el registro manual. BANK = app de banco leída por el lector genérico.
 * BALANCE = dinero que falta o sobra según el saldo de un aviso, sin aviso propio (p. ej. un Bizum enviado).
 */
enum class Source { WALLET, REVOLUT, SABADELL, MANUAL, BANK, BALANCE }

/** PENDING = capturado pero sin revisar; cuenta igualmente en "te quedan" porque el dinero ya salió. */
enum class Status { PENDING, CONFIRMED, DISCARDED }

/** Qué tipo de ingreso es. Los extras van al ahorro por defecto (EXTRA_SAVED) y no suman a "te quedan". */
enum class IncomeType { SALARY, EXTRA_SAVED, EXTRA_USED }

/** De qué es un ingreso, para verlo y agruparlo. No cambia las cuentas, salvo la nómina (IncomeType.SALARY). */
enum class IncomeCategory(val label: String, val iconKey: String) {
    SALARY("Nómina", "Payments"),
    EXTRA_PAY("Paga extra", "Stars"),
    SIDE_JOB("Trabajo extra", "Work"),
    SALE("Venta", "Sell"),
    GIFT("Regalo", "CardGiftcard"),
    INTEREST("Intereses", "Savings"),
    BENEFIT("Ayudas", "VolunteerActivism"),
    OTHER("Otros ingresos", "MoreHoriz"),
}

/** Resultado de interpretar una notificación de pago o de ingreso. */
data class ParsedEvent(
    val source: Source,
    val account: String?,
    val direction: Direction,
    val amountCents: Long,
    val merchant: String?,
    val method: Method,
    val looksLikeTransfer: Boolean,
    val postedAt: Instant,
    val notificationKey: String,
    /** Texto que dice de qué cuenta es (p. ej. la tarjeta en Wallet); la captura lo convierte en una cuenta. */
    val accountHint: String? = null,
    /** Leído por el lector genérico: puede estar mal, se marca para revisarlo. */
    val approximate: Boolean = false,
    /** Saldo de la cuenta tras este movimiento, si el aviso lo dice ("Saldo de EUR: 1.525,96 €"). */
    val balanceCents: Long? = null,
    /** El banco dice que una compra se ha anulado: hay que quitar esa compra, no apuntar un ingreso. */
    val reversal: Boolean = false,
    /** Importe en la moneda original si no fue en euros ("13,76 US$"); se guarda como nota. */
    val originalAmount: String? = null,
)
